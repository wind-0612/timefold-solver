package ai.timefold.solver.examples.banquet.construction;

import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

import ai.timefold.solver.examples.banquet.common.ResourceOrders;
import ai.timefold.solver.examples.banquet.common.ScheduleObjective;

/**
 * Construction heuristic for non-job-shop models.
 * <p>
 * It samples precedence-feasible resource orders and improves them with
 * steepest-descent 2-opt and iterated local search.
 */
final class IteratedLocalSearchConstruction {

    private static final int BASE_RESTART_COUNT = 20000;
    private static final int MIN_RESTART_COUNT = 50;
    private static final int PERTURBATION_SWAPS = 2;

    private IteratedLocalSearchConstruction() {
    }

    /**
     * @param model the indexed planning problem
     * @param reporter the progress reporter
     * @param terminated returns true when the solver phase ends
     * @return the best schedule found
     */
    static ConstructionResult run(ConstructionModel model, ConstructionReporter reporter, BooleanSupplier terminated) {
        var taskCount = model.taskCount;
        var resourceCount = model.resourceCount;
        var durations = model.durations;
        var maxStart = model.maxStart;
        var random = new Random(0L);
        var restartCount = Math.max(MIN_RESTART_COUNT, BASE_RESTART_COUNT / taskCount);
        var completionScratch = new long[model.orderCount];
        List<List<Integer>> currentOrders = null;
        int[] currentStarts = null;
        var currentObjective = ScheduleObjective.INFEASIBLE;
        var bestStarts = new int[taskCount];
        var bestObjective = ScheduleObjective.INFEASIBLE;
        var improvementCount = 0;
        for (var restart = 0; restart < restartCount && !terminated.getAsBoolean(); restart++) {
            if (currentOrders == null || restart % 2 == 0) {
                // Even restarts: a new random resource order.
                var candidateOrders = OrderEvaluator.randomOrders(taskCount, resourceCount, model.resources,
                        model.predecessorCount, model.successors, random);
                var candidateStarts = OrderEvaluator.evaluate(candidateOrders, taskCount, durations, maxStart,
                        model.lowFrom, model.lowTo, model.lowOffset, model.upFrom, model.upTo, model.upCap,
                        model.timeGrids);
                if (candidateStarts == null) {
                    currentOrders = null;
                    continue;
                }
                currentOrders = candidateOrders;
                currentStarts = candidateStarts;
            } else {
                // Odd restarts: perturb the previous local optimum (iterated local search).
                var perturbedOrders = ResourceOrders.copy(currentOrders);
                for (var p = 0; p < PERTURBATION_SWAPS; p++) {
                    var resource = random.nextInt(resourceCount);
                    var order = perturbedOrders.get(resource);
                    if (order.size() >= 2) {
                        ResourceOrders.swap(order, random.nextInt(order.size()), random.nextInt(order.size()));
                    }
                }
                var perturbedStarts = OrderEvaluator.evaluate(perturbedOrders, taskCount, durations, maxStart,
                        model.lowFrom, model.lowTo, model.lowOffset, model.upFrom, model.upTo, model.upCap,
                        model.timeGrids);
                if (perturbedStarts == null) {
                    currentOrders = null;
                    continue;
                }
                currentOrders = perturbedOrders;
                currentStarts = perturbedStarts;
            }
            currentObjective = objectiveOf(currentStarts, model, completionScratch);

            // Steepest-descent 2-opt over resource task orders.
            var localOptimum = false;
            while (!localOptimum && !terminated.getAsBoolean()) {
                var bestCandidateObjective = currentObjective;
                List<List<Integer>> bestCandidateOrders = null;
                int[] bestCandidateStarts = null;
                for (var resource = 0; resource < resourceCount; resource++) {
                    var order = currentOrders.get(resource);
                    for (var i = 0; i < order.size(); i++) {
                        for (var j = i + 1; j < order.size(); j++) {
                            var candidateOrders = ResourceOrders.copy(currentOrders);
                            ResourceOrders.swap(candidateOrders.get(resource), i, j);
                            var candidateStarts = OrderEvaluator.evaluate(candidateOrders, taskCount, durations, maxStart,
                                    model.lowFrom, model.lowTo, model.lowOffset, model.upFrom, model.upTo, model.upCap,
                                    model.timeGrids);
                            if (candidateStarts == null) {
                                continue;
                            }
                            var candidateObjective = objectiveOf(candidateStarts, model, completionScratch);
                            if (candidateObjective.compareTo(bestCandidateObjective) < 0) {
                                bestCandidateObjective = candidateObjective;
                                bestCandidateOrders = candidateOrders;
                                bestCandidateStarts = candidateStarts;
                            }
                        }
                    }
                }
                if (bestCandidateOrders == null) {
                    localOptimum = true;
                } else {
                    currentOrders = bestCandidateOrders;
                    currentObjective = bestCandidateObjective;
                    currentStarts = bestCandidateStarts;
                }
            }

            if (currentObjective.compareTo(bestObjective) < 0) {
                bestObjective = currentObjective;
                bestStarts = currentStarts.clone();
                reporter.improvement(++improvementCount, bestObjective.makespan());
            }
        }
        return new ConstructionResult(bestStarts, model.resources.clone(), bestObjective.makespan(),
                improvementCount, bestObjective);
    }

    private static ScheduleObjective objectiveOf(int[] starts, ConstructionModel model, long[] scratch) {
        return OrderEvaluator.objective(starts, model.durations, model.orderOfTask, model.dueMinutes,
                model.orderWeights, scratch);
    }
}
