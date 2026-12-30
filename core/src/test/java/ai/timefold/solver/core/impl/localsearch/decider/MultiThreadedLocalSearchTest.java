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
package ai.timefold.solver.core.impl.localsearch.decider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import ai.timefold.solver.core.api.domain.common.Lookup;
import ai.timefold.solver.core.api.score.SimpleScore;
import ai.timefold.solver.core.api.score.calculator.EasyScoreCalculator;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.constructionheuristic.ConstructionHeuristicPhaseConfig;
import ai.timefold.solver.core.config.heuristic.selector.move.factory.MoveListFactoryConfig;
import ai.timefold.solver.core.config.localsearch.LocalSearchPhaseConfig;
import ai.timefold.solver.core.config.solver.EnvironmentMode;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import ai.timefold.solver.core.impl.heuristic.selector.move.factory.MoveListFactory;
import ai.timefold.solver.core.preview.api.move.Move;
import ai.timefold.solver.core.preview.api.move.MutableSolutionView;
import ai.timefold.solver.core.testdomain.TestdataEntity;
import ai.timefold.solver.core.testdomain.TestdataSolution;
import ai.timefold.solver.core.testdomain.TestdataValue;

import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

/**
 * Tests the community edition re-implementation of multi-threaded move evaluation
 * ({@code moveThreadCount}), covering single-threaded regression, reproducibility,
 * exception propagation and executor shutdown.
 */
@Execution(ExecutionMode.SAME_THREAD)
class MultiThreadedLocalSearchTest {

    private static final long SEED = 0L;
    private static final int STEP_COUNT_LIMIT = 100;
    private static final int VALUE_COUNT = 5;
    private static final int ENTITY_COUNT = 6;

    // ************************************************************************
    // Tests
    // ************************************************************************

    /**
     * When moveThreadCount is not configured, or resolves to a single thread ("NONE" / "1"),
     * the behavior must be identical to the original single-threaded LocalSearchDecider.
     */
    @Test
    @Timeout(60)
    void unconfiguredNoneAndExplicitOneAreIdentical() {
        var unconfigured = solve(buildSolverConfig(null));
        var none = solve(buildSolverConfig("NONE"));
        var one = solve(buildSolverConfig("1"));

        assertThat(unconfigured.scoreTrace()).isEqualTo(none.scoreTrace());
        assertThat(unconfigured.scoreTrace()).isEqualTo(one.scoreTrace());
        assertThat(describe(unconfigured.solution())).isEqualTo(describe(none.solution()));
        assertThat(describe(unconfigured.solution())).isEqualTo(describe(one.solution()));
        assertThat(unconfigured.solution().getScore()).isEqualTo(none.solution().getScore());
        assertThat(unconfigured.solution().getScore()).isEqualTo(one.solution().getScore());
    }

    /**
     * With 2 move threads, the same configuration and random seed must always produce
     * the exact same solution and score trace under REPRODUCIBLE mode.
     */
    @Test
    @Timeout(60)
    void twoThreadsIsReproducible() {
        var first = solve(buildSolverConfig("2"));
        var second = solve(buildSolverConfig("2"));

        assertThat(first.scoreTrace()).isEqualTo(second.scoreTrace());
        assertThat(describe(first.solution())).isEqualTo(describe(second.solution()));
        assertThat(first.solution().getScore()).isEqualTo(second.solution().getScore());
    }

    /**
     * Regression test: multi-threaded move evaluation must produce the exact same result
     * (final solution and score trace) as the unchanged single-threaded solver.
     */
    @Test
    @Timeout(60)
    void twoThreadsMatchesSingleThreadedResult() {
        var singleThread = solve(buildSolverConfig(null));
        var multiThread = solve(buildSolverConfig("2"));

        assertThat(multiThread.scoreTrace()).isEqualTo(singleThread.scoreTrace());
        assertThat(describe(multiThread.solution())).isEqualTo(describe(singleThread.solution()));
        assertThat(multiThread.solution().getScore()).isEqualTo(singleThread.solution().getScore());
    }

    /**
     * An exception thrown inside a custom Move on a move thread must propagate to the caller
     * instead of being swallowed or hanging the solver.
     */
    @Test
    @Timeout(60)
    void exceptionInCustomMovePropagatesToCaller() {
        var solver = SolverFactory.<TestdataSolution> create(buildThrowingMoveSolverConfig()).buildSolver();
        assertThatThrownBy(() -> solver.solve(buildProblem()))
                .hasStackTraceContaining("Relayed here in the parent thread")
                .hasStackTraceContaining(ThrowingMove.FAILURE_MESSAGE);
        assertThatNoMoveThreadLingers();
    }

    /**
     * The move thread executor must be fully shut down once solving finishes,
     * so no move threads outlive the solver.
     */
    @Test
    @Timeout(60)
    void noMoveThreadLingersAfterSolve() {
        solve(buildSolverConfig("2"));
        assertThatNoMoveThreadLingers();
    }

    // ************************************************************************
    // Helper methods
    // ************************************************************************

    private record SolveResult(TestdataSolution solution, List<String> scoreTrace) {
    }

    private static SolverConfig buildSolverConfig(String moveThreadCount) {
        var localSearchPhaseConfig = new LocalSearchPhaseConfig()
                .withTerminationConfig(new TerminationConfig().withStepCountLimit(STEP_COUNT_LIMIT));
        if (moveThreadCount != null) {
            localSearchPhaseConfig.setMoveThreadCount(moveThreadCount);
        }
        return new SolverConfig()
                .withSolutionClass(TestdataSolution.class)
                .withEntityClasses(TestdataEntity.class)
                .withEasyScoreCalculatorClass(ValueDifferenceScoreCalculator.class)
                .withEnvironmentMode(EnvironmentMode.NO_ASSERT)
                .withRandomSeed(SEED)
                .withPhases(new ConstructionHeuristicPhaseConfig(), localSearchPhaseConfig);
    }

    private static SolverConfig buildThrowingMoveSolverConfig() {
        var localSearchPhaseConfig = new LocalSearchPhaseConfig()
                .withTerminationConfig(new TerminationConfig().withStepCountLimit(10))
                .withMoveThreadCount("2")
                .withMoveSelectorConfig(
                        new MoveListFactoryConfig().withMoveListFactoryClass(ThrowingMoveListFactory.class));
        return new SolverConfig()
                .withSolutionClass(TestdataSolution.class)
                .withEntityClasses(TestdataEntity.class)
                .withEasyScoreCalculatorClass(ValueDifferenceScoreCalculator.class)
                .withEnvironmentMode(EnvironmentMode.NO_ASSERT)
                .withRandomSeed(SEED)
                .withPhases(new ConstructionHeuristicPhaseConfig(), localSearchPhaseConfig);
    }

    private static TestdataSolution buildProblem() {
        var solution = new TestdataSolution("multi-threaded-test");
        var valueList = new ArrayList<TestdataValue>(VALUE_COUNT);
        for (int i = 0; i < VALUE_COUNT; i++) {
            valueList.add(new TestdataValue("v" + i));
        }
        var entityList = new ArrayList<TestdataEntity>(ENTITY_COUNT);
        for (int i = 0; i < ENTITY_COUNT; i++) {
            entityList.add(new TestdataEntity("e" + i, valueList.get(i % VALUE_COUNT)));
        }
        solution.setValueList(valueList);
        solution.setEntityList(entityList);
        return solution;
    }

    private static SolveResult solve(SolverConfig solverConfig) {
        var solver = SolverFactory.<TestdataSolution> create(solverConfig).buildSolver();
        var scoreTrace = new ArrayList<String>();
        solver.addEventListener(event -> scoreTrace.add(event.getNewBestScore().toString()));
        return new SolveResult(solver.solve(buildProblem()), scoreTrace);
    }

    /**
     * The planning entity variables are compared by value code, since the test domain
     * does not guarantee deep equality of the solution.
     */
    private static List<String> describe(TestdataSolution solution) {
        return solution.getEntityList().stream()
                .map(entity -> entity.getValue() == null ? "null" : entity.getValue().getCode())
                .toList();
    }

    private static void assertThatNoMoveThreadLingers() {
        List<Thread> lingering = null;
        // phaseEnded() terminates the executor synchronously, but a thread may take a moment to fully exit.
        for (int i = 0; i < 50; i++) {
            lingering = Thread.getAllStackTraces().keySet().stream()
                    .filter(thread -> thread.isAlive() && thread.getName().contains("MoveThread"))
                    .toList();
            if (lingering.isEmpty()) {
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        assertThat(lingering).as("move threads still alive after solving ended").isEmpty();
    }

    // ************************************************************************
    // Test fixtures
    // ************************************************************************

    /**
     * Deterministic score: each entity prefers the value whose index equals the entity index.
     */
    public static final class ValueDifferenceScoreCalculator
            implements EasyScoreCalculator<TestdataSolution, SimpleScore> {

        @Override
        public @NonNull SimpleScore calculateScore(@NonNull TestdataSolution solution) {
            var valueList = solution.getValueList();
            int score = 0;
            int entityIndex = 0;
            for (var entity : solution.getEntityList()) {
                var value = entity.getValue();
                if (value == null) {
                    return SimpleScore.of(-1_000_000);
                }
                score -= Math.abs(valueList.indexOf(value) - entityIndex);
                entityIndex++;
            }
            return SimpleScore.of(score);
        }

    }

    public static final class ThrowingMoveListFactory implements MoveListFactory<TestdataSolution> {

        @Override
        public List<? extends Move<TestdataSolution>> createMoveList(@NonNull TestdataSolution solution) {
            return List.of(new ThrowingMove());
        }

    }

    static final class ThrowingMove implements Move<TestdataSolution> {

        static final String FAILURE_MESSAGE = "Boom: move execution failed on purpose.";

        @Override
        public void execute(MutableSolutionView<TestdataSolution> solutionView) {
            throw new IllegalStateException(FAILURE_MESSAGE);
        }

        @Override
        public Move<TestdataSolution> rebase(@NonNull Lookup lookup) {
            return this;
        }

        @Override
        public String describe() {
            return "ThrowingMove";
        }

    }

}
