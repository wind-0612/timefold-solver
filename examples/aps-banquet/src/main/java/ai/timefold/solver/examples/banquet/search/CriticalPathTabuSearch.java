package ai.timefold.solver.examples.banquet.search;

import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import ai.timefold.solver.examples.banquet.common.ResourceOrders;
import ai.timefold.solver.examples.banquet.common.ScheduleObjective;
import ai.timefold.solver.examples.banquet.common.TimeGrid;

/**
 * Tabu search over resource task orders with a critical-block neighborhood (N7) and resource reassignment.
 * <p>
 * The neighborhood swaps the first two or last two tasks of each critical block (N5),
 * and moves a critical task to another candidate resource at its estimated best gap.
 * Swaps at the schedule start and end are omitted, because they cannot improve the makespan.
 * Small instances also enable boundary reinsertion (before the first or after the last task
 * of a block) after a stagnation period; large instances keep the cheaper swap-only neighborhood.
 * The instance must be a pure job shop: all constraints are lower-bound precedence edges.
 * An evaluation uses a longest-path computation on the combined precedence and resource graph.
 */
public final class CriticalPathTabuSearch {

    /**
     * Result of one tabu search run.
     *
     * @param orders the task orders per resource
     * @param resources the resource index per task
     * @param starts the start minute per task
     * @param makespan the latest end minute
     * @param objective the lexicographic objective of this schedule
     */
    public record Outcome(List<List<Integer>> orders, int[] resources, int[] starts, int makespan,
            ScheduleObjective objective) {

        /** Creates an outcome with a makespan-only objective. */
        public Outcome(List<List<Integer>> orders, int[] resources, int[] starts, int makespan) {
            this(orders, resources, starts, makespan, new ScheduleObjective(0, makespan));
        }
    }

    private static final int MOVE_NONE = 0;
    private static final int MOVE_BLOCK = 1;
    private static final int MOVE_ASSIGN = 2;
    private static final int SMALL_INSTANCE_TASK_LIMIT = 200;
    /** Iterations without an improvement before a small instance enables boundary reinsertion. */
    private static final int REINSERTION_SWITCH_STAGNATION = 5000;

    private final int taskCount;
    private final int resourceCount;
    private final PrecedenceNetwork network;
    private final CriticalBlockAnalyzer analyzer;
    private final SeenMoves seenMoves;
    private final TabuMemory tabuMemory = new TabuMemory();
    private final TimeGrid[] timeGrids;
    private int[] moveBuffer;

    private CriticalPathTabuSearch(int taskCount, int resourceCount, int[] durations, int[] resources,
            int[][] candidateResources, int[][] candidateDurations, List<Integer> depFrom, List<Integer> depTo,
            List<Integer> depWeight, boolean[] depFollowsDuration, TimeGrid[] timeGrids, int[] orderOfTask,
            int[] dueMinutes, int[] orderWeights) {
        this.taskCount = taskCount;
        this.resourceCount = resourceCount;
        this.network = new PrecedenceNetwork(taskCount, durations, resources, candidateResources, candidateDurations,
                depFrom, depTo, depWeight, depFollowsDuration, timeGrids, orderOfTask, dueMinutes, orderWeights);
        this.analyzer = new CriticalBlockAnalyzer(taskCount);
        this.seenMoves = new SeenMoves(taskCount);
        this.timeGrids = timeGrids;
    }

    /**
     * Runs tabu search with a fixed resource per task.
     *
     * @param initialOrders the start resource task orders
     * @param taskCount the number of tasks
     * @param resourceCount the number of resources
     * @param durations the duration per task
     * @param resources the resource index per task
     * @param depFrom the dependency source tasks
     * @param depTo the dependency target tasks
     * @param depWeight the dependency minimum delays
     * @param iterationLimit the maximum number of iterations
     * @param random the random source
     * @param terminated returns true when the search must stop
     * @param improvementListener receives the makespan of each new best schedule, or null for no listener
     * @return the best schedule found, or null when the start orders are infeasible
     */
    public static Outcome search(List<List<Integer>> initialOrders, int taskCount, int resourceCount, int[] durations,
            int[] resources, List<Integer> depFrom, List<Integer> depTo, List<Integer> depWeight,
            int iterationLimit, Random random, BooleanSupplier terminated, IntConsumer improvementListener) {
        var fixedCandidateResources = new int[taskCount][];
        var fixedCandidateDurations = new int[taskCount][];
        for (var task = 0; task < taskCount; task++) {
            fixedCandidateResources[task] = new int[] { resources[task] };
            fixedCandidateDurations[task] = new int[] { durations[task] };
        }
        return search(initialOrders, taskCount, resourceCount, durations, resources, fixedCandidateResources,
                fixedCandidateDurations, depFrom, depTo, depWeight, null, iterationLimit, random, terminated,
                improvementListener);
    }

    /**
     * Runs tabu search and returns the best schedule that it finds, or null when the start orders are infeasible.
     * A task can move to any resource in its candidate resources.
     */
    static Outcome search(List<List<Integer>> initialOrders, int taskCount, int resourceCount, int[] durations,
            int[] resources, int[][] candidateResources, int[][] candidateDurations, List<Integer> depFrom,
            List<Integer> depTo, List<Integer> depWeight, int iterationLimit, Random random,
            BooleanSupplier terminated, IntConsumer improvementListener) {
        return search(initialOrders, taskCount, resourceCount, durations, resources, candidateResources,
                candidateDurations, depFrom, depTo, depWeight, null, iterationLimit, random, terminated,
                improvementListener);
    }

    /**
     * Runs tabu search where a dependency whose flag is true adds the duration of its predecessor
     * to the passed dependency weight. Use it when the duration of a task depends on its resource.
     *
     * @param initialOrders the start resource task orders
     * @param taskCount the number of tasks
     * @param resourceCount the number of resources
     * @param durations the duration per task
     * @param resources the resource index per task
     * @param candidateResources the candidate resource indices per task
     * @param candidateDurations the duration per candidate resource
     * @param depFrom the dependency source tasks
     * @param depTo the dependency target tasks
     * @param depWeight the dependency minimum delays
     * @param depFollowsDuration the dependency flags that add the predecessor duration
     * @param iterationLimit the maximum number of iterations
     * @param random the random source
     * @param terminated returns true when the search must stop
     * @param improvementListener receives the makespan of each new best schedule, or null for no listener
     * @return the best schedule found, or null when the start orders are infeasible
     */
    public static Outcome search(List<List<Integer>> initialOrders, int taskCount, int resourceCount,
            int[] durations, int[] resources, int[][] candidateResources, int[][] candidateDurations,
            List<Integer> depFrom, List<Integer> depTo, List<Integer> depWeight, boolean[] depFollowsDuration,
            int iterationLimit, Random random, BooleanSupplier terminated, IntConsumer improvementListener) {
        return search(initialOrders, taskCount, resourceCount, durations, resources, candidateResources,
                candidateDurations, depFrom, depTo, depWeight, depFollowsDuration, iterationLimit, random,
                terminated, improvementListener, null, null, null, null);
    }

    /**
     * Runs tabu search with optional per-resource working windows and order due dates.
     *
     * @param timeGrids the working windows per resource, or null for a 24x7 calendar
     * @param orderOfTask the dense order index per task, or null when tasks have no due dates
     * @param dueMinutes the due minute per order
     * @param orderWeights the tardiness weight per order
     */
    public static Outcome search(List<List<Integer>> initialOrders, int taskCount, int resourceCount,
            int[] durations, int[] resources, int[][] candidateResources, int[][] candidateDurations,
            List<Integer> depFrom, List<Integer> depTo, List<Integer> depWeight, boolean[] depFollowsDuration,
            int iterationLimit, Random random, BooleanSupplier terminated, IntConsumer improvementListener,
            TimeGrid[] timeGrids, int[] orderOfTask, int[] dueMinutes, int[] orderWeights) {
        var search = new CriticalPathTabuSearch(taskCount, resourceCount, durations, resources, candidateResources,
                candidateDurations, depFrom, depTo, depWeight, depFollowsDuration, timeGrids, orderOfTask,
                dueMinutes, orderWeights);
        return search.run(initialOrders, iterationLimit, random, terminated, improvementListener);
    }

    private Outcome run(List<List<Integer>> initialOrders, int iterationLimit, Random random,
            BooleanSupplier terminated, IntConsumer improvementListener) {
        var currentOrders = ResourceOrders.copy(initialOrders);
        // A flexible routing can move tasks to another resource, so an order can grow up to the task count.
        moveBuffer = new int[2 * (taskCount + 4)];
        network.syncPositions(currentOrders);
        if (!network.evaluate()) {
            return null;
        }
        var currentObjective = network.currentObjective();
        var bestOrders = ResourceOrders.copy(currentOrders);
        var bestResources = network.copyResources();
        var bestStarts = network.copyStarts();
        var bestObjective = currentObjective;
        var lastImprovement = 0;
        var reinsertion = false;
        var reinsertionEnabled = taskCount <= SMALL_INSTANCE_TASK_LIMIT;

        for (var iteration = 1; iteration <= iterationLimit && !terminated.getAsBoolean(); iteration++) {
            if (reinsertionEnabled && !reinsertion && iteration - lastImprovement >= REINSERTION_SWITCH_STAGNATION) {
                reinsertion = true;
            }
            analyzer.analyze(currentOrders, network, currentObjective);
            var bestAllowedKind = MOVE_NONE;
            var bestAllowedA = -1;
            var bestAllowedB = -1;
            var bestAllowedC = -1;
            var bestAllowedObjective = ScheduleObjective.INFEASIBLE;
            var bestAnyKind = MOVE_NONE;
            var bestAnyA = -1;
            var bestAnyB = -1;
            var bestAnyC = -1;
            var bestAnyObjective = ScheduleObjective.INFEASIBLE;

            for (var resource = 0; resource < resourceCount; resource++) {
                var order = currentOrders.get(resource);
                for (var blockIndex = 0; blockIndex < analyzer.blockCount(); blockIndex++) {
                    if (analyzer.blockResource(blockIndex) != resource) {
                        continue;
                    }
                    var moveCount = CriticalBlockAnalyzer.fillBlockMoves(moveBuffer,
                            analyzer.blockStartPosition(blockIndex), analyzer.blockEndPosition(blockIndex),
                            order.size(), reinsertion ? CriticalBlockAnalyzer.MODE_REINSERT
                                    : CriticalBlockAnalyzer.MODE_SWAP,
                            analyzer.blockAllowFirstSwap(blockIndex), analyzer.blockAllowLastSwap(blockIndex));
                    for (var m = 0; m < moveCount; m++) {
                        var from = moveBuffer[2 * m];
                        var to = moveBuffer[2 * m + 1];
                        var dedupeFrom = from;
                        var dedupeTo = to;
                        if (Math.abs(from - to) == 1) {
                            dedupeFrom = Math.min(from, to);
                            dedupeTo = dedupeFrom + 1;
                        }
                        var dedupeKey = ((long) resource << 32) | ((long) dedupeFrom << 16) | dedupeTo;
                        if (!seenMoves.mark(dedupeKey, iteration)) {
                            continue;
                        }
                        var result = evaluateMove(currentOrders, resource, from, to);
                        if (result == ScheduleObjective.INFEASIBLE) {
                            continue;
                        }
                        if (isBetterOrTie(result, bestAnyObjective, random)) {
                            bestAnyKind = MOVE_BLOCK;
                            bestAnyA = resource;
                            bestAnyB = from;
                            bestAnyC = to;
                            bestAnyObjective = result;
                        }
                        if (tabuMemory.isBlockMoveAllowed(order, from, to, result, bestObjective, iteration)
                                && isBetterOrTie(result, bestAllowedObjective, random)) {
                            bestAllowedKind = MOVE_BLOCK;
                            bestAllowedA = resource;
                            bestAllowedB = from;
                            bestAllowedC = to;
                            bestAllowedObjective = result;
                        }
                    }
                }
            }

            for (var task = 0; task < taskCount; task++) {
                var candidates = network.candidateResourcesOf(task);
                if (!analyzer.isCritical(task) || candidates.length <= 1) {
                    continue;
                }
                var currentResource = network.resourceOfTask(task);
                var ready = network.readyTime(task);
                for (var candidateIndex = 0; candidateIndex < candidates.length; candidateIndex++) {
                    var candidate = candidates[candidateIndex];
                    if (candidate == currentResource) {
                        continue;
                    }
                    var candidateDuration = network.candidateDuration(task, candidateIndex);
                    var candidateGrid = timeGrids == null ? TimeGrid.ALL_DAY : timeGrids[candidate];
                    var gap = bestInsertionGap(currentOrders.get(candidate), candidateDuration, ready,
                            analyzer.tailOf(task), candidateGrid);
                    var result = evaluateAssignMove(currentOrders, task, candidate, gap);
                    if (result == ScheduleObjective.INFEASIBLE) {
                        continue;
                    }
                    if (isBetterOrTie(result, bestAnyObjective, random)) {
                        bestAnyKind = MOVE_ASSIGN;
                        bestAnyA = task;
                        bestAnyB = candidate;
                        bestAnyC = gap;
                        bestAnyObjective = result;
                    }
                    if (tabuMemory.isAssignAllowed(task, candidate, result, bestObjective, iteration)
                            && isBetterOrTie(result, bestAllowedObjective, random)) {
                        bestAllowedKind = MOVE_ASSIGN;
                        bestAllowedA = task;
                        bestAllowedB = candidate;
                        bestAllowedC = gap;
                        bestAllowedObjective = result;
                    }
                }
            }

            if (bestAllowedKind != MOVE_NONE) {
                bestAnyKind = bestAllowedKind;
                bestAnyA = bestAllowedA;
                bestAnyB = bestAllowedB;
                bestAnyC = bestAllowedC;
            }
            if (bestAnyKind == MOVE_NONE) {
                break;
            }
            if (bestAnyKind == MOVE_BLOCK) {
                var moveOrder = currentOrders.get(bestAnyA);
                var movedTask = moveOrder.get(bestAnyB);
                var tenure = 10 + random.nextInt(11 + taskCount / 50);
                tabuMemory.forbidBlockMove(movedTask, moveOrder, bestAnyB, bestAnyC, iteration, tenure);
                network.insertWithPosition(currentOrders, bestAnyA, bestAnyB, bestAnyC);
            } else {
                var movedTask = bestAnyA;
                var targetResource = bestAnyB;
                var sourceResource = network.resourceOfTask(movedTask);
                var tenure = 10 + random.nextInt(11 + taskCount / 50);
                tabuMemory.forbidAssignment(movedTask, sourceResource, iteration, tenure);
                network.moveTaskToResource(currentOrders, movedTask, sourceResource, targetResource, bestAnyC);
            }
            if (!network.evaluate()) {
                // Should not happen: the candidate was feasible. Stop.
                break;
            }
            currentObjective = network.currentObjective();

            if (currentObjective.compareTo(bestObjective) < 0) {
                bestObjective = currentObjective;
                bestOrders = ResourceOrders.copy(currentOrders);
                bestResources = network.copyResources();
                bestStarts = network.copyStarts();
                lastImprovement = iteration;
                if (improvementListener != null) {
                    improvementListener.accept(bestObjective.makespan());
                }
            }
        }
        return new Outcome(bestOrders, bestResources, bestStarts, bestObjective.makespan(), bestObjective);
    }

    private static boolean isBetterOrTie(ScheduleObjective candidate, ScheduleObjective best, Random random) {
        var comparison = candidate.compareTo(best);
        return comparison < 0 || (comparison == 0 && random.nextBoolean());
    }

    private ScheduleObjective evaluateMove(List<List<Integer>> orders, int resource, int from, int to) {
        network.insertWithPosition(orders, resource, from, to);
        var feasible = network.evaluateCandidate();
        network.insertWithPosition(orders, resource, to, from);
        if (!feasible) {
            return ScheduleObjective.INFEASIBLE;
        }
        return network.candidateObjective();
    }

    private ScheduleObjective evaluateAssignMove(List<List<Integer>> orders, int task, int targetResource,
            int targetPosition) {
        var sourceResource = network.resourceOfTask(task);
        var sourcePosition = network.positionOf(task);
        network.moveTaskToResource(orders, task, sourceResource, targetResource, targetPosition);
        var feasible = network.evaluateCandidate();
        network.moveTaskToResource(orders, task, targetResource, sourceResource, sourcePosition);
        if (!feasible) {
            return ScheduleObjective.INFEASIBLE;
        }
        return network.candidateObjective();
    }

    private int bestInsertionGap(List<Integer> order, int duration, int ready, int taskTail, TimeGrid grid) {
        var bestGap = 0;
        var bestEstimate = Integer.MAX_VALUE;
        for (var gap = 0; gap <= order.size(); gap++) {
            var start = ready;
            if (gap > 0) {
                var previous = order.get(gap - 1);
                start = Math.max(start, network.start(previous) + network.duration(previous));
            }
            var alignedStart = grid.nextStart(start, duration);
            if (alignedStart < 0) {
                continue;
            }
            var estimate = alignedStart + taskTail;
            if (gap < order.size()) {
                var next = order.get(gap);
                var delay = Math.max(0, alignedStart + duration - network.start(next));
                estimate = Math.max(estimate, network.start(next) + delay + analyzer.tailOf(next));
            }
            if (estimate < bestEstimate) {
                bestEstimate = estimate;
                bestGap = gap;
            }
        }
        return bestGap;
    }

}
