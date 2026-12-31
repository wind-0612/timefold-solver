package ai.timefold.solver.examples.banquet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import ai.timefold.solver.core.api.solver.phase.PhaseCommand;
import ai.timefold.solver.core.api.solver.phase.PhaseCommandContext;
import ai.timefold.solver.core.preview.api.move.Move;
import ai.timefold.solver.core.preview.api.move.builtin.Moves;

/**
 * Constructs a compact schedule by searching resource task orders
 * and propagating dependency and resource timing bounds.
 * <p>
 * A solution is encoded as one task sequence per resource.
 * A pure job shop starts from Giffler-Thompson active schedules and improves them with
 * critical-block tabu search. Other models use steepest-descent 2-opt with iterated local search.
 */
public final class BanquetConstructionCommand implements PhaseCommand<BanquetSchedule> {

    private static final int BASE_RESTART_COUNT = 20000;
    private static final int MIN_RESTART_COUNT = 50;
    private static final int PERTURBATION_SWAPS = 2;
    private static final GifflerThompson.Rule[] RESTART_RULES = {
            GifflerThompson.Rule.MIN_EST,
            GifflerThompson.Rule.MOPNR,
            GifflerThompson.Rule.MWKR,
            GifflerThompson.Rule.RANDOM,
            GifflerThompson.Rule.MWKR,
            GifflerThompson.Rule.MWKR,
            GifflerThompson.Rule.SPT,
            GifflerThompson.Rule.LPT,
            GifflerThompson.Rule.LWKR
    };

    private final String prefix;
    private final boolean logImprovements;

    public BanquetConstructionCommand() {
        this("");
    }

    public BanquetConstructionCommand(String label) {
        this.prefix = label.isEmpty() ? "" : "[" + label + "] ";
        this.logImprovements = !label.isEmpty();
    }

    @Override
    public void changeWorkingSolution(PhaseCommandContext<BanquetSchedule> context) {
        var solution = context.getWorkingSolution();
        var tasks = solution.getTaskList();
        var taskCount = tasks.size();
        var maxStart = solution.getStartMinuteList().getLast();
        var resourceById = new HashMap<KitchenResource, Integer>();
        for (var standard : List.of(KitchenResource.PREPARATION, KitchenResource.FRYER,
                KitchenResource.STEAMER, KitchenResource.WOK)) {
            resourceById.put(standard, resourceById.size());
        }
        for (var task : tasks) {
            for (var candidate : task.getCandidateResources()) {
                if (!resourceById.containsKey(candidate)) {
                    resourceById.put(candidate, resourceById.size());
                }
            }
        }
        var durations = new int[taskCount];
        var resources = new int[taskCount];
        var candidateResources = new int[taskCount][];
        var candidateDurations = new int[taskCount][];
        var hasFlexibleRouting = false;
        var indexById = new HashMap<String, Integer>();
        for (var i = 0; i < taskCount; i++) {
            var task = tasks.get(i);
            indexById.put(task.getId(), i);
            durations[i] = task.getDurationMinutes();
            resources[i] = resourceById.get(task.getResource());
            var candidates = task.getCandidateResources();
            var candidateIndices = new int[candidates.size()];
            for (var c = 0; c < candidates.size(); c++) {
                candidateIndices[c] = resourceById.get(candidates.get(c));
            }
            candidateResources[i] = candidateIndices;
            candidateDurations[i] = task.getCandidateDurations();
            if (candidateIndices.length > 1) {
                hasFlexibleRouting = true;
            }
        }
        var resourceCount = resourceById.size();
        var flexibleRouting = hasFlexibleRouting;
        var restartCount = Math.max(MIN_RESTART_COUNT, BASE_RESTART_COUNT / taskCount);

        var lowFrom = new ArrayList<Integer>();
        var lowTo = new ArrayList<Integer>();
        var lowOffset = new ArrayList<Integer>();
        var depBaseOffset = new ArrayList<Integer>();
        var depFollowsDuration = new boolean[solution.getDependencyList().size()];
        var upFrom = new ArrayList<Integer>();
        var upTo = new ArrayList<Integer>();
        var upCap = new ArrayList<Integer>();
        var predecessorCount = new int[taskCount];
        var successors = new ArrayList<List<Integer>>();
        for (var i = 0; i < taskCount; i++) {
            successors.add(new ArrayList<>());
        }
        var dependencyIndex = 0;
        for (var dependency : solution.getDependencyList()) {
            var from = indexById.get(dependency.predecessorId());
            var to = indexById.get(dependency.successorId());
            var followsDuration = dependency.predecessorAnchor() == DependencyAnchor.END;
            var anchorOffset = followsDuration ? durations[from] : 0;
            lowFrom.add(from);
            lowTo.add(to);
            lowOffset.add(anchorOffset + dependency.minimumDelay());
            depBaseOffset.add(dependency.minimumDelay());
            depFollowsDuration[dependencyIndex++] = followsDuration;
            if (dependency.maximumDelay() != Integer.MAX_VALUE) {
                upFrom.add(from);
                upTo.add(to);
                upCap.add(anchorOffset + dependency.maximumDelay());
            }
            predecessorCount[to]++;
            successors.get(from).add(to);
        }

        var random = new Random(0L);
        var jobChains = GifflerThompson.jobChains(solution);
        var bestStarts = new int[taskCount];
        var bestResources = resources.clone();
        var bestMakespan = Integer.MAX_VALUE;
        var improvementCount = 0;
        if (jobChains != null) {
            var tabuIterations = 15000;
            var workerCount = Math.min(8, Runtime.getRuntime().availableProcessors());
            var terminated = new AtomicBoolean(false);
            var globalBest = new AtomicInteger(Integer.MAX_VALUE);
            var improvementCounter = new AtomicInteger();
            var logLock = new Object();
            var storedBestMakespan = new int[] { Integer.MAX_VALUE };
            var storedBestStarts = new int[taskCount];
            var storedBestResources = new int[taskCount];
            var workers = new ArrayList<Thread>(workerCount);
            for (var workerIndex = 0; workerIndex < workerCount; workerIndex++) {
                var index = workerIndex;
                // Each worker owns its random source and its tabu search workspace.
                workers.add(new Thread(() -> {
                    var workerRandom = new Random(0x9E3779B97F4A7C15L * (index + 1));
                    for (var restart = index; !terminated.get(); restart++) {
                        // The first restart keeps the initial routing; later restarts diversify a flexible routing.
                        var restartResources = restart == index || !flexibleRouting
                                ? resources
                                : randomAssignment(taskCount, resourceCount, candidateResources, candidateDurations,
                                        workerRandom);
                        var restartDurations = durationsForAssignment(taskCount, restartResources, candidateResources,
                                candidateDurations);
                        // Restart from a fresh Giffler-Thompson schedule with the next priority rule.
                        var seedOrders = GifflerThompson.orders(jobChains, resourceCount, restartResources,
                                restartDurations, workerRandom, RESTART_RULES[restart % RESTART_RULES.length]);
                        var outcome = CriticalPathTabuSearch.search(seedOrders, taskCount, resourceCount,
                                restartDurations, restartResources, candidateResources, candidateDurations, lowFrom,
                                lowTo, depBaseOffset, depFollowsDuration, tabuIterations, workerRandom,
                                terminated::get, makespan -> {
                                    if (makespan < globalBest.get()) {
                                        synchronized (logLock) {
                                            if (makespan < globalBest.get()) {
                                                globalBest.set(makespan);
                                                printImprovement(improvementCounter.incrementAndGet(), makespan);
                                            }
                                        }
                                    }
                                });
                        if (outcome != null) {
                            synchronized (storedBestStarts) {
                                if (outcome.makespan() <= storedBestMakespan[0]) {
                                    storedBestMakespan[0] = outcome.makespan();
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
            while (!context.isPhaseTerminated()) {
                try {
                    Thread.sleep(10L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            terminated.set(true);
            for (var worker : workers) {
                try {
                    worker.join();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            bestMakespan = storedBestMakespan[0];
            improvementCount = improvementCounter.get();
            if (bestMakespan != Integer.MAX_VALUE) {
                bestStarts = storedBestStarts;
                bestResources = storedBestResources;
            }
        } else {
            List<List<Integer>> currentOrders = null;
            int[] currentStarts = null;
            var currentMakespan = Integer.MAX_VALUE;
            for (var restart = 0; restart < restartCount && !context.isPhaseTerminated(); restart++) {
                if (currentOrders == null || restart % 2 == 0) {
                    // Even restarts: a new random resource order.
                    var candidateOrders = randomOrders(taskCount, resourceCount, resources, predecessorCount,
                            successors, random);
                    var candidateStarts = evaluate(candidateOrders, taskCount, durations, maxStart,
                            lowFrom, lowTo, lowOffset, upFrom, upTo, upCap);
                    if (candidateStarts == null) {
                        currentOrders = null;
                        continue;
                    }
                    currentOrders = candidateOrders;
                    currentStarts = candidateStarts;
                } else {
                    // Odd restarts: perturb the previous local optimum (iterated local search).
                    var perturbedOrders = copyOrders(currentOrders);
                    for (var p = 0; p < PERTURBATION_SWAPS; p++) {
                        var resource = random.nextInt(resourceCount);
                        var order = perturbedOrders.get(resource);
                        if (order.size() >= 2) {
                            swap(order, random.nextInt(order.size()), random.nextInt(order.size()));
                        }
                    }
                    var perturbedStarts = evaluate(perturbedOrders, taskCount, durations, maxStart,
                            lowFrom, lowTo, lowOffset, upFrom, upTo, upCap);
                    if (perturbedStarts == null) {
                        currentOrders = null;
                        continue;
                    }
                    currentOrders = perturbedOrders;
                    currentStarts = perturbedStarts;
                }
                currentMakespan = makespan(currentStarts, durations);

                // Steepest-descent 2-opt over resource task orders.
                var localOptimum = false;
                while (!localOptimum && !context.isPhaseTerminated()) {
                    var bestCandidateMakespan = currentMakespan;
                    List<List<Integer>> bestCandidateOrders = null;
                    int[] bestCandidateStarts = null;
                    for (var resource = 0; resource < resourceCount; resource++) {
                        var order = currentOrders.get(resource);
                        for (var i = 0; i < order.size(); i++) {
                            for (var j = i + 1; j < order.size(); j++) {
                                var candidateOrders = copyOrders(currentOrders);
                                swap(candidateOrders.get(resource), i, j);
                                var candidateStarts = evaluate(candidateOrders, taskCount, durations, maxStart,
                                        lowFrom, lowTo, lowOffset, upFrom, upTo, upCap);
                                if (candidateStarts == null) {
                                    continue;
                                }
                                var candidateMakespan = makespan(candidateStarts, durations);
                                if (candidateMakespan < bestCandidateMakespan) {
                                    bestCandidateMakespan = candidateMakespan;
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
                        currentMakespan = bestCandidateMakespan;
                        currentStarts = bestCandidateStarts;
                    }
                }

                if (currentMakespan < bestMakespan) {
                    bestMakespan = currentMakespan;
                    bestStarts = currentStarts.clone();
                    printImprovement(++improvementCount, bestMakespan);
                }
            }
        }

        if (logImprovements) {
            System.out.printf("%s构造阶段结束：共 %d 次改进，最优分数 0hard/-%dsoft%n",
                    prefix, improvementCount, bestMakespan);
        }
        if (bestMakespan == Integer.MAX_VALUE) {
            throw new IllegalStateException("No feasible resource order found.");
        }

        var taskMetaModel = context.getSolutionMetaModel()
                .genuineEntity(CookingTask.class);
        var startMinuteVariableMetaModel = taskMetaModel.basicVariable("startMinute", Integer.class);
        var resourceVariableMetaModel = taskMetaModel.basicVariable("resource", KitchenResource.class);
        var resourceByIndex = new KitchenResource[resourceCount];
        for (var entry : resourceById.entrySet()) {
            resourceByIndex[entry.getValue()] = entry.getKey();
        }
        var moves = new ArrayList<Move<BanquetSchedule>>();
        for (var i = 0; i < taskCount; i++) {
            if (!Integer.valueOf(bestStarts[i]).equals(tasks.get(i).getStartMinute())) {
                moves.add(Moves.change(startMinuteVariableMetaModel, tasks.get(i), bestStarts[i]));
            }
            if (bestResources[i] != resources[i]) {
                moves.add(Moves.change(resourceVariableMetaModel, tasks.get(i), resourceByIndex[bestResources[i]]));
            }
        }
        context.execute(Moves.compose(moves));
    }

    private void printImprovement(int count, int makespan) {
        if (logImprovements) {
            System.out.printf("%s构造改进 #%d：0hard/-%dsoft，总工期 %d 分钟%n",
                    prefix, count, makespan, makespan);
        }
    }

    private static void swap(List<Integer> order, int i, int j) {
        var temp = order.get(i);
        order.set(i, order.get(j));
        order.set(j, temp);
    }

    private static int[] durationsForAssignment(int taskCount, int[] resources, int[][] candidateResources,
            int[][] candidateDurations) {
        var durations = new int[taskCount];
        for (var task = 0; task < taskCount; task++) {
            durations[task] = durationFor(task, resources[task], candidateResources, candidateDurations);
        }
        return durations;
    }

    private static int durationFor(int task, int resource, int[][] candidateResources, int[][] candidateDurations) {
        var candidates = candidateResources[task];
        for (var c = 0; c < candidates.length; c++) {
            if (candidates[c] == resource) {
                return candidateDurations[task][c];
            }
        }
        throw new IllegalArgumentException(
                "The resource (%d) of task (%d) is not one of its candidate resources."
                        .formatted(resource, task));
    }

    private static int minimumDuration(int task, int[][] candidateResources, int[][] candidateDurations) {
        var minimum = Integer.MAX_VALUE;
        var candidates = candidateResources[task];
        for (var c = 0; c < candidates.length; c++) {
            minimum = Math.min(minimum, candidateDurations[task][c]);
        }
        return minimum;
    }

    private static int[] randomAssignment(int taskCount, int resourceCount, int[][] candidateResources,
            int[][] candidateDurations, Random random) {
        var assignment = new int[taskCount];
        var loads = new int[resourceCount];
        var flexibleTasks = new ArrayList<Integer>();
        for (var task = 0; task < taskCount; task++) {
            var candidates = candidateResources[task];
            if (candidates.length == 1) {
                assignment[task] = candidates[0];
                loads[candidates[0]] += candidateDurations[task][0];
            } else {
                flexibleTasks.add(task);
            }
        }
        Collections.shuffle(flexibleTasks, random);
        flexibleTasks.sort(Comparator
                .comparingInt((Integer task) -> minimumDuration(task, candidateResources, candidateDurations))
                .reversed());
        for (var task : flexibleTasks) {
            var candidates = candidateResources[task];
            var minimumDuration = minimumDuration(task, candidateResources, candidateDurations);
            var minimumCompletion = Integer.MAX_VALUE;
            for (var candidate : candidates) {
                minimumCompletion = Math.min(minimumCompletion,
                        loads[candidate] + durationFor(task, candidate, candidateResources, candidateDurations));
            }
            var threshold = minimumCompletion + minimumDuration;
            var chosen = candidates[0];
            var optionCount = 0;
            for (var candidate : candidates) {
                var completion = loads[candidate]
                        + durationFor(task, candidate, candidateResources, candidateDurations);
                if (completion <= threshold) {
                    optionCount++;
                    if (random.nextInt(optionCount) == 0) {
                        chosen = candidate;
                    }
                }
            }
            assignment[task] = chosen;
            loads[chosen] += durationFor(task, chosen, candidateResources, candidateDurations);
        }
        return assignment;
    }

    private static List<List<Integer>> randomOrders(int taskCount, int resourceCount, int[] resources,
            int[] predecessorCount, List<List<Integer>> successors, Random random) {
        var remaining = predecessorCount.clone();
        var orders = new ArrayList<List<Integer>>(resourceCount);
        for (var r = 0; r < resourceCount; r++) {
            orders.add(new ArrayList<>());
        }
        var eligible = new ArrayList<Integer>();
        for (var i = 0; i < taskCount; i++) {
            if (remaining[i] == 0) {
                eligible.add(i);
            }
        }
        var placed = 0;
        while (placed < taskCount) {
            var task = eligible.remove(random.nextInt(eligible.size()));
            orders.get(resources[task]).add(task);
            placed++;
            for (var next : successors.get(task)) {
                if (--remaining[next] == 0) {
                    eligible.add(next);
                }
            }
        }
        return orders;
    }

    private static List<List<Integer>> copyOrders(List<List<Integer>> orders) {
        var copy = new ArrayList<List<Integer>>(orders.size());
        for (var order : orders) {
            copy.add(new ArrayList<>(order));
        }
        return copy;
    }

    /**
     * Returns the earliest start minutes allowed by a resource order,
     * or null when the order has no feasible schedule within the value range.
     */
    static int[] evaluate(List<List<Integer>> orders, int taskCount, int[] durations, int maxStart,
            List<Integer> lowFrom, List<Integer> lowTo, List<Integer> lowOffset,
            List<Integer> upFrom, List<Integer> upTo, List<Integer> upCap) {
        var lowerEdges = new ArrayList<int[]>();
        for (var order : orders) {
            for (var k = 1; k < order.size(); k++) {
                var prev = order.get(k - 1);
                lowerEdges.add(new int[] { prev, order.get(k), durations[prev] });
            }
        }
        for (var e = 0; e < lowFrom.size(); e++) {
            lowerEdges.add(new int[] { lowFrom.get(e), lowTo.get(e), lowOffset.get(e) });
        }
        var upperEdges = new ArrayList<int[]>();
        for (var e = 0; e < upFrom.size(); e++) {
            upperEdges.add(new int[] { upFrom.get(e), upTo.get(e), upCap.get(e) });
        }

        var lowerBound = new int[taskCount];
        var upperBound = new int[taskCount];
        Arrays.fill(upperBound, maxStart);
        for (var iteration = 0; iteration < lowerEdges.size() + upperEdges.size() + 2; iteration++) {
            var changed = false;
            for (var edge : lowerEdges) {
                var candidate = lowerBound[edge[0]] + edge[2];
                if (candidate > lowerBound[edge[1]]) {
                    lowerBound[edge[1]] = candidate;
                    changed = true;
                }
            }
            for (var edge : upperEdges) {
                var candidate = lowerBound[edge[1]] - edge[2];
                if (candidate > lowerBound[edge[0]]) {
                    lowerBound[edge[0]] = candidate;
                    changed = true;
                }
            }
            for (var edge : lowerEdges) {
                var candidate = upperBound[edge[1]] - edge[2];
                if (candidate < upperBound[edge[0]]) {
                    upperBound[edge[0]] = candidate;
                    changed = true;
                }
            }
            for (var edge : upperEdges) {
                var candidate = upperBound[edge[0]] + edge[2];
                if (candidate < upperBound[edge[1]]) {
                    upperBound[edge[1]] = candidate;
                    changed = true;
                }
            }
            for (var i = 0; i < taskCount; i++) {
                if (lowerBound[i] > upperBound[i] || lowerBound[i] < 0 || upperBound[i] > maxStart) {
                    return null;
                }
            }
            if (!changed) {
                break;
            }
        }
        return lowerBound;
    }

    private static int makespan(int[] starts, int[] durations) {
        var result = 0;
        for (var i = 0; i < starts.length; i++) {
            result = Math.max(result, starts[i] + durations[i]);
        }
        return result;
    }
}
