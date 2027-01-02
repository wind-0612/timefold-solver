package ai.timefold.solver.examples.banquet.construction;

import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import ai.timefold.solver.examples.banquet.common.ScheduleObjective;
import ai.timefold.solver.examples.banquet.search.CriticalPathTabuSearch;

/**
 * Construction heuristic for pure job shop models.
 * <p>
 * It runs Giffler-Thompson restarts with critical-block tabu search on several worker threads
 * and keeps the best schedule. The solver thread terminates the workers when the phase ends.
 */
final class JobShopConstruction {

    private static final GifflerThompson.Rule[] RESTART_RULES = {
            GifflerThompson.Rule.MWKR,
            GifflerThompson.Rule.RANDOM,
            GifflerThompson.Rule.MIN_EST,
            GifflerThompson.Rule.MOPNR,
            GifflerThompson.Rule.MWKR,
            GifflerThompson.Rule.MWKR,
            GifflerThompson.Rule.SPT,
            GifflerThompson.Rule.LPT,
            GifflerThompson.Rule.LWKR
    };
    /** A flexible routing restarts often to try new assignments; a fixed routing runs long chains. */
    private static final int FLEXIBLE_ROUTING_TABU_ITERATIONS = 15000;

    private JobShopConstruction() {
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
        var flexibleRouting = model.flexibleRouting;
        var jobChains = model.jobChains;
        var tabuIterations = flexibleRouting ? FLEXIBLE_ROUTING_TABU_ITERATIONS : Integer.MAX_VALUE;
        var workerCount = Math.min(8, Runtime.getRuntime().availableProcessors());
        var workersTerminated = new AtomicBoolean(false);
        var globalBest = new AtomicInteger(Integer.MAX_VALUE);
        var improvementCounter = new AtomicInteger();
        var logLock = new Object();
        var storedBestObjective = new ScheduleObjective[] { ScheduleObjective.INFEASIBLE };
        var storedBestStarts = new int[taskCount];
        var storedBestResources = new int[taskCount];
        var workers = new ArrayList<Thread>(workerCount);
        for (var workerIndex = 0; workerIndex < workerCount; workerIndex++) {
            var index = workerIndex;
            // Each worker owns its random source and its tabu search workspace.
            workers.add(new Thread(() -> {
                var workerRandom = new Random(0x9E3779B97F4A7C15L * (index + 1));
                for (var restart = index; !workersTerminated.get(); restart++) {
                    // The first restart keeps the initial routing; later restarts diversify a flexible routing.
                    var restartResources = restart == index || !flexibleRouting
                            ? model.resources
                            : OrderEvaluator.randomAssignment(taskCount, resourceCount, model.candidateResources,
                                    model.candidateDurations, workerRandom);
                    var restartDurations = OrderEvaluator.durationsForAssignment(taskCount, restartResources,
                            model.candidateResources, model.candidateDurations);
                    // Restart from a fresh Giffler-Thompson schedule with the next priority rule.
                    var seedOrders = GifflerThompson.orders(jobChains, resourceCount, restartResources,
                            restartDurations, workerRandom, RESTART_RULES[restart % RESTART_RULES.length],
                            model.timeGrids);
                    if (seedOrders == null) {
                        continue;
                    }
                    var outcome = CriticalPathTabuSearch.search(seedOrders, taskCount, resourceCount,
                            restartDurations, restartResources, model.candidateResources, model.candidateDurations,
                            model.lowFrom, model.lowTo, model.dependencyBaseOffset, model.dependencyFollowsDuration,
                            tabuIterations, workerRandom, workersTerminated::get, makespan -> {
                                if (makespan < globalBest.get()) {
                                    synchronized (logLock) {
                                        if (makespan < globalBest.get()) {
                                            globalBest.set(makespan);
                                            reporter.improvement(improvementCounter.incrementAndGet(), makespan);
                                        }
                                    }
                                }
                            }, model.timeGrids, model.orderOfTask, model.dueMinutes, model.orderWeights);
                    if (outcome != null) {
                        synchronized (storedBestStarts) {
                            if (outcome.objective().compareTo(storedBestObjective[0]) <= 0) {
                                storedBestObjective[0] = outcome.objective();
                                System.arraycopy(outcome.starts(), 0, storedBestStarts, 0, taskCount);
                                System.arraycopy(outcome.resources(), 0, storedBestResources, 0, taskCount);
                            }
                        }
                    }
                }
            }, "banquet-tabu-" + workerIndex));
            workers.getLast().start();
        }
        // The solver thread polls the phase termination; the workers stop on the flag.
        while (!terminated.getAsBoolean()) {
            try {
                Thread.sleep(10L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        workersTerminated.set(true);
        for (var worker : workers) {
            try {
                worker.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        var bestObjective = storedBestObjective[0];
        return new ConstructionResult(storedBestStarts, storedBestResources, bestObjective.makespan(),
                improvementCounter.get(), bestObjective);
    }
}
