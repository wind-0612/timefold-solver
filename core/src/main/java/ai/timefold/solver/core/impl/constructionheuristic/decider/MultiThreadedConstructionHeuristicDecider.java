/*
 * Copyright 2026 the original author or authors.
 *
 * Adapted from OptaPlanner (Apache License 2.0), originally licensed under the same terms,
 * modified for ai.timefold.solver package structure.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ai.timefold.solver.core.impl.constructionheuristic.decider;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;

import ai.timefold.solver.core.api.domain.solution.PlanningSolution;
import ai.timefold.solver.core.api.score.Score;
import ai.timefold.solver.core.impl.constructionheuristic.decider.forager.ConstructionHeuristicForager;
import ai.timefold.solver.core.impl.constructionheuristic.scope.ConstructionHeuristicMoveScope;
import ai.timefold.solver.core.impl.constructionheuristic.scope.ConstructionHeuristicPhaseScope;
import ai.timefold.solver.core.impl.constructionheuristic.scope.ConstructionHeuristicStepScope;
import ai.timefold.solver.core.impl.heuristic.move.MoveAdapters;
import ai.timefold.solver.core.impl.heuristic.move.SelectorBasedNoChangeMove;
import ai.timefold.solver.core.impl.heuristic.selector.move.generic.SelectorBasedChangeMove;
import ai.timefold.solver.core.impl.phase.scope.SolverLifecyclePoint;
import ai.timefold.solver.core.impl.score.director.InnerScore;
import ai.timefold.solver.core.impl.score.director.InnerScoreDirector;
import ai.timefold.solver.core.impl.solver.scope.SolverScope;
import ai.timefold.solver.core.impl.solver.termination.PhaseTermination;
import ai.timefold.solver.core.impl.solver.thread.ChildThreadType;
import ai.timefold.solver.core.impl.solver.thread.ThreadUtils;
import ai.timefold.solver.core.preview.api.move.Move;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Multi-threaded implementation of {@link ConstructionHeuristicDecider}, enabling parallel evaluation of moves
 * (the {@code moveThreadCount} capability).
 * <p>
 * The solver thread generates and filters moves, dispatches them to move threads holding their own
 * {@link InnerScoreDirector} (a planning clone of the working solution), and consumes evaluation results
 * strictly in the original move generation index order. This keeps the forager's behavior (and therefore
 * the final solution) identical to single-threaded solving when using the same seed.
 *
 * @param <Solution_> the solution type, the class with the {@link PlanningSolution} annotation
 */
public class MultiThreadedConstructionHeuristicDecider<Solution_> extends ConstructionHeuristicDecider<Solution_> {

    protected final ThreadFactory threadFactory;
    protected final int moveThreadCount;
    protected final int selectedMoveBufferSize;

    protected boolean assertStepScoreFromScratch = false;
    protected boolean assertExpectedStepScore = false;
    protected boolean assertShadowVariablesAreNotStaleAfterStep = false;

    protected BlockingQueue<MoveThreadOperation<Solution_>> operationQueue;
    protected OrderedMoveResultQueue<Solution_> resultQueue;
    protected CyclicBarrier moveThreadBarrier;
    protected ExecutorService executor;
    protected List<MoveThreadRunner<Solution_, ?>> moveThreadRunnerList;
    protected int phaseIndex = -1;

    public MultiThreadedConstructionHeuristicDecider(String logIndentation, PhaseTermination<Solution_> termination,
            ConstructionHeuristicForager<Solution_> forager, ThreadFactory threadFactory, int moveThreadCount,
            int selectedMoveBufferSize) {
        super(logIndentation, termination, forager);
        this.threadFactory = threadFactory;
        this.moveThreadCount = moveThreadCount;
        this.selectedMoveBufferSize = selectedMoveBufferSize;
    }

    public void setAssertStepScoreFromScratch(boolean assertStepScoreFromScratch) {
        this.assertStepScoreFromScratch = assertStepScoreFromScratch;
    }

    public void setAssertExpectedStepScore(boolean assertExpectedStepScore) {
        this.assertExpectedStepScore = assertExpectedStepScore;
    }

    public void setAssertShadowVariablesAreNotStaleAfterStep(boolean assertShadowVariablesAreNotStaleAfterStep) {
        this.assertShadowVariablesAreNotStaleAfterStep = assertShadowVariablesAreNotStaleAfterStep;
    }

    @Override
    public void phaseStarted(ConstructionHeuristicPhaseScope<Solution_> phaseScope) {
        super.phaseStarted(phaseScope);
        phaseIndex = phaseScope.getPhaseIndex();
        // Capacity: number of moves in circulation + number of setup xor step operations + number of destroy operations
        operationQueue = new ArrayBlockingQueue<>(selectedMoveBufferSize + moveThreadCount + moveThreadCount);
        // Capacity: number of moves in circulation + number of exception handling results
        resultQueue = new OrderedMoveResultQueue<>(selectedMoveBufferSize + moveThreadCount);
        moveThreadBarrier = new CyclicBarrier(moveThreadCount);
        InnerScoreDirector<Solution_, ?> scoreDirector = phaseScope.getScoreDirector();
        executor = createThreadPoolExecutor();
        moveThreadRunnerList = new ArrayList<>(moveThreadCount);
        for (int moveThreadIndex = 0; moveThreadIndex < moveThreadCount; moveThreadIndex++) {
            MoveThreadRunner<Solution_, ?> moveThreadRunner = new MoveThreadRunner<>(
                    logIndentation, moveThreadIndex, phaseIndex,
                    operationQueue, resultQueue, moveThreadBarrier,
                    assertMoveScoreFromScratch, assertExpectedUndoMoveScore,
                    assertStepScoreFromScratch, assertExpectedStepScore, assertShadowVariablesAreNotStaleAfterStep);
            moveThreadRunnerList.add(moveThreadRunner);
            executor.submit(moveThreadRunner);
            operationQueue.add(new SetupOperation<>(scoreDirector));
        }
    }

    @Override
    public void phaseEnded(ConstructionHeuristicPhaseScope<Solution_> phaseScope) {
        super.phaseEnded(phaseScope);
        // Tell the move thread runners to stop
        // Don't clear the operationsQueue to avoid moveThreadBarrier deadlock:
        // The MoveEvaluationOperations are already cleared and the new ApplyStepOperation isn't added yet.
        DestroyOperation<Solution_> destroyOperation = new DestroyOperation<>();
        for (int i = 0; i < moveThreadCount; i++) {
            operationQueue.add(destroyOperation);
        }
        shutdownMoveThreads();
        long childThreadsScoreCalculationCount = 0;
        for (MoveThreadRunner<Solution_, ?> moveThreadRunner : moveThreadRunnerList) {
            childThreadsScoreCalculationCount += moveThreadRunner.getCalculationCount();
        }
        phaseScope.addChildThreadsScoreCalculationCount(childThreadsScoreCalculationCount);
        operationQueue = null;
        resultQueue = null;
        moveThreadRunnerList = null;
    }

    @Override
    public void solvingError(SolverScope<Solution_> solverScope, Exception exception) {
        super.solvingError(solverScope, exception);
        shutdownMoveThreads();
    }

    protected ExecutorService createThreadPoolExecutor() {
        ThreadPoolExecutor threadPoolExecutor = (ThreadPoolExecutor) Executors.newFixedThreadPool(moveThreadCount,
                threadFactory);
        if (threadPoolExecutor.getMaximumPoolSize() < moveThreadCount) {
            throw new IllegalStateException(
                    "The threadPoolExecutor's maximumPoolSize (" + threadPoolExecutor.getMaximumPoolSize()
                            + ") is less than the moveThreadCount (" + moveThreadCount + "), this is unsupported.");
        }
        return threadPoolExecutor;
    }

    @Override
    public void decideNextStep(ConstructionHeuristicStepScope<Solution_> stepScope,
            Iterator<Move<Solution_>> moveIterator) {
        int stepIndex = stepScope.getStepIndex();
        resultQueue.startNextStep(stepIndex);

        int selectMoveIndex = 0;
        int movesInPlay = 0;
        boolean terminatedPrematurely = false;
        // Stream every move of the step through a bounded in-flight window.
        // ConstructionHeuristicDecider (single-threaded) evaluates the entire step's move set before
        // pickMove(); capping the total number of moves at selectedMoveBufferSize would silently drop
        // moves and degrade the initial solution. selectedMoveBufferSize only bounds in-flight moves.
        while (true) {
            boolean hasNextMove = moveIterator.hasNext();
            if (!hasNextMove && movesInPlay == 0) {
                break;
            }
            if (hasNextMove && movesInPlay < selectedMoveBufferSize) {
                Move<Solution_> move = moveIterator.next();
                // Mirror ConstructionHeuristicDecider: skip non-doable moves that CH is not allowed to execute
                // before assigning a move index, so the result queue stays aligned with single-threaded indexing.
                if (!isAllowedNonDoableMove(move)
                        && !MoveAdapters.isDoable(stepScope.getMoveDirector(), move)) {
                    continue;
                }
                operationQueue.add(new MoveEvaluationOperation<>(stepIndex, selectMoveIndex, move));
                selectMoveIndex++;
                movesInPlay++;
            } else {
                ForageOutcome outcome = forageResult(stepScope, stepIndex);
                if (outcome != ForageOutcome.CONTINUE) {
                    terminatedPrematurely = outcome == ForageOutcome.PHASE_TERMINATED;
                    break;
                }
                movesInPlay--;
            }
        }

        // Do not evaluate the remaining selected moves for this step that haven't started evaluation yet
        operationQueue.clear();
        if (!terminatedPrematurely) {
            pickMove(stepScope);
        }
        // Start doing the step on every move thread. Don't wait for the stepEnded() event.
        if (stepScope.getStep() != null) {
            InnerScoreDirector<Solution_, ?> scoreDirector = stepScope.getScoreDirector();
            if (scoreDirector.requiresFlushing() && stepIndex % 100 == 99) {
                // Calculate score to process changes; otherwise they become a memory leak.
                // We only do it occasionally, as score calculation is a performance cost we do not need to incur here.
                scoreDirector.calculateScore();
            }
            // Increase stepIndex by 1, because it's a preliminary action
            ApplyStepOperation<Solution_> stepOperation =
                    new ApplyStepOperation<>(stepIndex + 1, stepScope.getStep(), stepScope.getScore());
            for (int i = 0; i < moveThreadCount; i++) {
                operationQueue.add(stepOperation);
            }
        }
    }

    private static <Solution_> boolean isAllowedNonDoableMove(Move<Solution_> move) {
        return MoveAdapters.testWhenLegacyMove(move, legacyMove -> legacyMove instanceof SelectorBasedNoChangeMove<Solution_>
                || legacyMove instanceof SelectorBasedChangeMove<Solution_>);
    }

    private ForageOutcome forageResult(ConstructionHeuristicStepScope<Solution_> stepScope, int stepIndex) {
        OrderedMoveResultQueue.MoveResult<Solution_> result;
        try {
            result = resultQueue.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ForageOutcome.PHASE_TERMINATED;
        }
        if (stepIndex != result.getStepIndex()) {
            throw new IllegalStateException("Impossible situation: the solverThread's stepIndex (" + stepIndex
                    + ") differs from the result's stepIndex (" + result.getStepIndex() + ").");
        }
        Move<Solution_> foragingMove = result.getMove().rebase(stepScope.getMoveDirector());
        int foragingMoveIndex = result.getMoveIndex();
        ConstructionHeuristicMoveScope<Solution_> moveScope =
                new ConstructionHeuristicMoveScope<>(stepScope, foragingMoveIndex, foragingMove);
        moveScope.setScore(result.getScore());
        // Every doable move result represents a single score calculation on a move thread.
        moveScope.getScoreDirector().incrementCalculationCount();
        logger.trace("{}        Move index ({}), score ({}), move ({}).",
                logIndentation,
                foragingMoveIndex, moveScope.getScore().raw(), foragingMove);
        forager.addMove(moveScope);
        if (forager.isQuitEarly()) {
            return ForageOutcome.QUIT_EARLY;
        }
        stepScope.getPhaseScope().getSolverScope().checkYielding();
        if (termination.isPhaseTerminated(stepScope.getPhaseScope())) {
            return ForageOutcome.PHASE_TERMINATED;
        }
        return ForageOutcome.CONTINUE;
    }

    private enum ForageOutcome {
        CONTINUE,
        QUIT_EARLY,
        PHASE_TERMINATED
    }

    private void shutdownMoveThreads() {
        if (executor != null && !executor.isShutdown()) {
            ThreadUtils.shutdownAwaitOrKill(executor, logIndentation, "Multi-threaded Construction Heuristic");
        }
    }

    // ************************************************************************
    // Move thread operations
    // ************************************************************************

    private sealed interface MoveThreadOperation<Solution_>
            permits SetupOperation, DestroyOperation, ApplyStepOperation, MoveEvaluationOperation {

        @Override
        String toString();

    }

    private record SetupOperation<Solution_>(InnerScoreDirector<Solution_, ?> scoreDirector)
            implements
                MoveThreadOperation<Solution_> {
    }

    private record DestroyOperation<Solution_>() implements MoveThreadOperation<Solution_> {
    }

    private record ApplyStepOperation<Solution_>(int stepIndex, Move<Solution_> step, InnerScore<?> score)
            implements
                MoveThreadOperation<Solution_> {
    }

    private record MoveEvaluationOperation<Solution_>(int stepIndex, int moveIndex, Move<Solution_> move)
            implements
                MoveThreadOperation<Solution_> {
    }

    // ************************************************************************
    // Move thread runner
    // ************************************************************************

    /**
     * Runs on a move thread. Consumes {@link MoveThreadOperation}s from the operation queue,
     * evaluating moves against its own child thread score director (a planning clone of the working
     * solution) and handing the results to the {@link OrderedMoveResultQueue} in the original move index order.
     * <p>
     * Any exception (or error) thrown on this thread is relayed to the solver thread through the result queue;
     * the solver thread then rethrows it, which eventually triggers {@code solvingError()} and a shutdown of
     * the whole executor, so no thread is left hanging.
     */
    static final class MoveThreadRunner<Solution_, Score_ extends Score<Score_>> implements Runnable {

        private static final Logger LOGGER = LoggerFactory.getLogger(MoveThreadRunner.class);

        private final String logIndentation;
        private final int moveThreadIndex;
        private final int phaseIndex;

        private final BlockingQueue<MoveThreadOperation<Solution_>> operationQueue;
        private final OrderedMoveResultQueue<Solution_> resultQueue;
        private final CyclicBarrier moveThreadBarrier;

        private final boolean assertMoveScoreFromScratch;
        private final boolean assertExpectedUndoMoveScore;
        private final boolean assertStepScoreFromScratch;
        private final boolean assertExpectedStepScore;
        private final boolean assertShadowVariablesAreNotStaleAfterStep;

        private InnerScoreDirector<Solution_, Score_> scoreDirector = null;
        private final AtomicLong calculationCount = new AtomicLong(-1);

        MoveThreadRunner(String logIndentation, int moveThreadIndex, int phaseIndex,
                BlockingQueue<MoveThreadOperation<Solution_>> operationQueue,
                OrderedMoveResultQueue<Solution_> resultQueue,
                CyclicBarrier moveThreadBarrier,
                boolean assertMoveScoreFromScratch, boolean assertExpectedUndoMoveScore,
                boolean assertStepScoreFromScratch, boolean assertExpectedStepScore,
                boolean assertShadowVariablesAreNotStaleAfterStep) {
            this.logIndentation = logIndentation;
            this.moveThreadIndex = moveThreadIndex;
            this.phaseIndex = phaseIndex;
            this.operationQueue = operationQueue;
            this.resultQueue = resultQueue;
            this.moveThreadBarrier = moveThreadBarrier;
            this.assertMoveScoreFromScratch = assertMoveScoreFromScratch;
            this.assertExpectedUndoMoveScore = assertExpectedUndoMoveScore;
            this.assertStepScoreFromScratch = assertStepScoreFromScratch;
            this.assertExpectedStepScore = assertExpectedStepScore;
            this.assertShadowVariablesAreNotStaleAfterStep = assertShadowVariablesAreNotStaleAfterStep;
        }

        @Override
        @SuppressWarnings("unchecked")
        public void run() {
            try {
                int stepIndex = -1;
                InnerScore<Score_> lastStepScore = null;
                while (true) {
                    MoveThreadOperation<Solution_> operation;
                    try {
                        operation = operationQueue.take();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }

                    if (operation instanceof SetupOperation<Solution_> setupOperation) {
                        scoreDirector = (InnerScoreDirector<Solution_, Score_>) setupOperation.scoreDirector()
                                .createChildThreadScoreDirector(ChildThreadType.MOVE_THREAD);
                        stepIndex = 0;
                        lastStepScore = scoreDirector.calculateScore();
                        LOGGER.trace("{}            Move thread ({}) setup: step index ({}), score ({}).",
                                logIndentation, moveThreadIndex, stepIndex, lastStepScore);
                        try {
                            // Don't consume another operation until every moveThread took this SetupOperation
                            moveThreadBarrier.await();
                        } catch (InterruptedException | BrokenBarrierException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    } else if (operation instanceof DestroyOperation<Solution_>) {
                        LOGGER.trace("{}            Move thread ({}) destroy: step index ({}).",
                                logIndentation, moveThreadIndex, stepIndex);
                        calculationCount.set(scoreDirector == null ? 0L : scoreDirector.getCalculationCount());
                        break;
                    } else if (operation instanceof ApplyStepOperation<Solution_> applyStepOperation) {
                        if (stepIndex + 1 != applyStepOperation.stepIndex()) {
                            throw new IllegalStateException("Impossible situation: the moveThread's stepIndex ("
                                    + stepIndex + ") is not followed by the operation's stepIndex ("
                                    + applyStepOperation.stepIndex() + ").");
                        }
                        stepIndex = applyStepOperation.stepIndex();
                        Move<Solution_> step = applyStepOperation.step().rebase(scoreDirector.getMoveDirector());
                        InnerScore<Score_> score = (InnerScore<Score_>) applyStepOperation.score();
                        scoreDirector.executeMove(step);
                        // There is no need to recalculate the score, but we still need to set it
                        scoreDirector.getSolutionDescriptor().setScore(scoreDirector.getWorkingSolution(), score.raw());
                        if (assertStepScoreFromScratch) {
                            scoreDirector.assertPredictedScoreFromScratch(score, step);
                        }
                        if (assertExpectedStepScore) {
                            scoreDirector.assertExpectedWorkingScore(score, step);
                        }
                        if (assertShadowVariablesAreNotStaleAfterStep) {
                            scoreDirector.assertShadowVariablesAreNotStale(score, step);
                        }
                        lastStepScore = score;
                        LOGGER.trace("{}            Move thread ({}) step: step index ({}), score ({}).",
                                logIndentation, moveThreadIndex, stepIndex, lastStepScore);
                        try {
                            // Don't consume a MoveEvaluationOperation until every moveThread took this ApplyStepOperation
                            moveThreadBarrier.await();
                        } catch (InterruptedException | BrokenBarrierException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    } else if (operation instanceof MoveEvaluationOperation<Solution_> moveEvaluationOperation) {
                        int moveIndex = moveEvaluationOperation.moveIndex();
                        if (stepIndex != moveEvaluationOperation.stepIndex()) {
                            throw new IllegalStateException("Impossible situation: the moveThread's stepIndex ("
                                    + stepIndex + ") differs from the operation's stepIndex ("
                                    + moveEvaluationOperation.stepIndex() + ") with moveIndex ("
                                    + moveIndex + ").");
                        }
                        Move<Solution_> move = moveEvaluationOperation.move().rebase(scoreDirector.getMoveDirector());
                        if (!MoveAdapters.isDoable(scoreDirector.getMoveDirector(), move)) {
                            throw new IllegalStateException(
                                    "Impossible situation: Construction Heuristics move is not doable.");
                        }
                        InnerScore<Score_> score = scoreDirector.executeTemporaryMove(move, assertMoveScoreFromScratch);
                        if (assertExpectedUndoMoveScore) {
                            scoreDirector.assertExpectedUndoMoveScore(move, lastStepScore,
                                    SolverLifecyclePoint.of(moveThreadIndex, phaseIndex, stepIndex, moveIndex));
                        }
                        LOGGER.trace(
                                "{}            Move thread ({}) evaluation: step index ({}), move index ({}), score ({}).",
                                logIndentation, moveThreadIndex, stepIndex, moveIndex, score);
                        // Deliberately add to fail fast if there is not enough capacity (which is impossible)
                        resultQueue.addMove(moveThreadIndex, stepIndex, moveIndex, move, score);
                    } else {
                        throw new IllegalStateException("Unknown operation (%s).".formatted(operation));
                    }
                }
                LOGGER.trace("{}            Move thread ({}) finished.", logIndentation, moveThreadIndex);
            } catch (RuntimeException | Error throwable) {
                // Any Exception or even Error that happens here (on a move thread) must be stored
                // in the resultQueue in order to be propagated to the solver thread.
                LOGGER.trace("{}            Move thread ({}) exception that will be propagated to the solver thread.",
                        logIndentation, moveThreadIndex, throwable);
                resultQueue.addExceptionThrown(moveThreadIndex, throwable);
            } finally {
                if (scoreDirector != null) {
                    scoreDirector.close();
                }
            }
        }

        /**
         * This method is thread-safe.
         *
         * @return at least 0
         */
        public long getCalculationCount() {
            long calculationCount = this.calculationCount.get();
            if (calculationCount == -1L) {
                LOGGER.info("{}Score calculation speed will be too low"
                        + " because move thread ({})'s destroy wasn't processed soon enough.",
                        logIndentation, moveThreadIndex);
                return 0L;
            }
            return calculationCount;
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "-" + moveThreadIndex;
        }

    }

    // ************************************************************************
    // Result queue
    // ************************************************************************

    /**
     * Collects move evaluation results from the move threads and hands them to the solver thread
     * strictly in the order of the original move generation index, regardless of the order in which
     * the move threads finished evaluating them. This is the mechanism that guarantees reproducibility
     * of multi-threaded solving.
     */
    static final class OrderedMoveResultQueue<Solution_> {

        private final BlockingQueue<MoveResult<Solution_>> innerQueue;
        private final Map<Integer, MoveResult<Solution_>> backlog;

        private int filterStepIndex = Integer.MIN_VALUE;
        private int nextMoveIndex = Integer.MIN_VALUE;

        OrderedMoveResultQueue(int capacity) {
            innerQueue = new ArrayBlockingQueue<>(capacity);
            backlog = new HashMap<>(capacity);
        }

        /**
         * Not thread-safe. Can only be called from the solver thread.
         *
         * @param stepIndex at least 0
         */
        public void startNextStep(int stepIndex) {
            synchronized (this) {
                if (filterStepIndex >= stepIndex) {
                    throw new IllegalStateException("The old filterStepIndex (" + filterStepIndex
                            + ") must be less than the stepIndex (" + stepIndex + ")");
                }
                filterStepIndex = stepIndex;
                MoveResult<Solution_> exceptionResult = innerQueue.stream().filter(MoveResult::hasThrownException)
                        .findFirst().orElse(null);
                if (exceptionResult != null) {
                    throw new IllegalStateException("The move thread with moveThreadIndex ("
                            + exceptionResult.getMoveThreadIndex() + ") has thrown an exception."
                            + " Relayed here in the parent thread.",
                            exceptionResult.getThrowable());
                }
                innerQueue.clear();
            }
            nextMoveIndex = 0;
            backlog.clear();
        }

        /**
         * This method is thread-safe. It can be called from any move thread.
         *
         * @param moveThreadIndex {@code 0 <= moveThreadIndex < moveThreadCount}
         * @param stepIndex at least 0
         * @param moveIndex at least 0
         * @param move never null
         * @param score never null
         * @see BlockingQueue#add(Object)
         */
        public void addMove(int moveThreadIndex, int stepIndex, int moveIndex, Move<Solution_> move, InnerScore<?> score) {
            MoveResult<Solution_> result = new MoveResult<>(moveThreadIndex, stepIndex, moveIndex, move, score);
            synchronized (this) {
                if (result.getStepIndex() != filterStepIndex) {
                    // Discard element from previous step
                    return;
                }
                innerQueue.add(result);
            }
        }

        /**
         * This method is thread-safe. It can be called from any move thread.
         * Previous results (that haven't been consumed yet), will still be returned during iteration
         * before the iteration throws an exception,
         * unless there's a lower moveIndex that isn't in the queue yet.
         *
         * @param moveThreadIndex {@code 0 <= moveThreadIndex < moveThreadCount}
         * @param throwable never null
         */
        public void addExceptionThrown(int moveThreadIndex, Throwable throwable) {
            MoveResult<Solution_> result = new MoveResult<>(moveThreadIndex, throwable);
            synchronized (this) {
                innerQueue.add(result);
            }
        }

        /**
         * Not thread-safe. Can only be called from the solver thread.
         *
         * @return never null
         * @throws InterruptedException if interrupted
         * @see BlockingQueue#take()
         */
        public MoveResult<Solution_> take() throws InterruptedException {
            int moveIndex = nextMoveIndex;
            nextMoveIndex++;
            if (!backlog.isEmpty()) {
                MoveResult<Solution_> result = backlog.remove(moveIndex);
                if (result != null) {
                    return result;
                }
            }
            while (true) {
                MoveResult<Solution_> result = innerQueue.take();
                // If 2 exceptions are added from different threads concurrently, either one could end up first.
                // This is a known deviation from 100% reproducibility, that never occurs in a success scenario.
                if (result.hasThrownException()) {
                    throw new IllegalStateException("The move thread with moveThreadIndex ("
                            + result.getMoveThreadIndex() + ") has thrown an exception."
                            + " Relayed here in the parent thread.",
                            result.getThrowable());
                }
                if (result.getMoveIndex() == moveIndex) {
                    return result;
                } else {
                    backlog.put(result.getMoveIndex(), result);
                }
            }
        }

        static final class MoveResult<Solution_> {

            private final int moveThreadIndex;
            private final int stepIndex;
            private final int moveIndex;
            private final @Nullable Move<Solution_> move;
            private final @Nullable InnerScore<?> score;
            private final @Nullable Throwable throwable;

            MoveResult(int moveThreadIndex, int stepIndex, int moveIndex, Move<Solution_> move, InnerScore<?> score) {
                this.moveThreadIndex = moveThreadIndex;
                this.stepIndex = stepIndex;
                this.moveIndex = moveIndex;
                this.move = move;
                this.score = score;
                this.throwable = null;
            }

            MoveResult(int moveThreadIndex, Throwable throwable) {
                this.moveThreadIndex = moveThreadIndex;
                this.stepIndex = -1;
                this.moveIndex = -1;
                this.move = null;
                this.score = null;
                this.throwable = throwable;
            }

            boolean hasThrownException() {
                return throwable != null;
            }

            int getMoveThreadIndex() {
                return moveThreadIndex;
            }

            int getStepIndex() {
                return stepIndex;
            }

            int getMoveIndex() {
                return moveIndex;
            }

            Move<Solution_> getMove() {
                return move;
            }

            InnerScore<?> getScore() {
                return score;
            }

            Throwable getThrowable() {
                return throwable;
            }

        }

    }

}
