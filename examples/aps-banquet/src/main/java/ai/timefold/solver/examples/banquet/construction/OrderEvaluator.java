package ai.timefold.solver.examples.banquet.construction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import ai.timefold.solver.examples.banquet.common.CandidateDurations;
import ai.timefold.solver.examples.banquet.common.ScheduleObjective;
import ai.timefold.solver.examples.banquet.common.TimeGrid;

/** Shared operations on resource task orders and candidate resource assignments. */
public final class OrderEvaluator {

    private OrderEvaluator() {
    }

    /**
     * @param taskCount the number of tasks
     * @param resourceCount the number of resources
     * @param resources the resource index per task
     * @param predecessorCount the dependency predecessor count per task
     * @param successors the dependency successor indices per task
     * @param random the random source
     * @return a random precedence-feasible task order per resource
     */
    public static List<List<Integer>> randomOrders(int taskCount, int resourceCount, int[] resources,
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

    /**
     * Returns the earliest start minutes allowed by a resource order,
     * or null when the order has no feasible schedule within the value range.
     *
     * @param orders the task orders per resource
     * @param taskCount the number of tasks
     * @param durations the duration per task
     * @param maxStart the largest allowed start minute
     * @param lowFrom the lower-bound edge source tasks
     * @param lowTo the lower-bound edge target tasks
     * @param lowOffset the lower-bound edge weights
     * @param upFrom the upper-bound edge source tasks
     * @param upTo the upper-bound edge target tasks
     * @param upCap the upper-bound edge weights
     * @return the earliest start minute per task, or null when infeasible
     */
    public static int[] evaluate(List<List<Integer>> orders, int taskCount, int[] durations, int maxStart,
            List<Integer> lowFrom, List<Integer> lowTo, List<Integer> lowOffset, List<Integer> upFrom,
            List<Integer> upTo, List<Integer> upCap) {
        return evaluate(orders, taskCount, durations, maxStart, lowFrom, lowTo, lowOffset, upFrom, upTo, upCap, null);
    }

    /**
     * Returns the earliest start minutes allowed by a resource order and optional resource calendars,
     * or null when the order has no feasible schedule within the value range.
     *
     * @param orders the task orders per resource
     * @param taskCount the number of tasks
     * @param durations the duration per task
     * @param maxStart the largest allowed start minute
     * @param lowFrom the lower-bound edge source tasks
     * @param lowTo the lower-bound edge target tasks
     * @param lowOffset the lower-bound edge weights
     * @param upFrom the upper-bound edge source tasks
     * @param upTo the upper-bound edge target tasks
     * @param upCap the upper-bound edge weights
     * @param timeGrids the working windows per resource, or null for a 24x7 calendar
     * @return the earliest start minute per task, or null when infeasible
     */
    public static int[] evaluate(List<List<Integer>> orders, int taskCount, int[] durations, int maxStart,
            List<Integer> lowFrom, List<Integer> lowTo, List<Integer> lowOffset, List<Integer> upFrom,
            List<Integer> upTo, List<Integer> upCap, TimeGrid[] timeGrids) {
        var resourceOfTask = new int[taskCount];
        for (var resource = 0; resource < orders.size(); resource++) {
            for (var task : orders.get(resource)) {
                resourceOfTask[task] = resource;
            }
        }
        var calendarMode = timeGrids != null && Arrays.stream(timeGrids)
                .anyMatch(grid -> grid != TimeGrid.ALL_DAY);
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
                var candidate = calendarMode
                        ? timeGrids[resourceOfTask[edge[1]]].nextStart(lowerBound[edge[0]] + edge[2],
                                durations[edge[1]])
                        : lowerBound[edge[0]] + edge[2];
                if (candidate < 0) {
                    return null;
                }
                if (candidate > lowerBound[edge[1]]) {
                    lowerBound[edge[1]] = candidate;
                    changed = true;
                }
            }
            if (!calendarMode) {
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
            }
            for (var i = 0; i < taskCount; i++) {
                if (lowerBound[i] > upperBound[i] || lowerBound[i] < 0 || upperBound[i] > maxStart) {
                    return null;
                }
                if (calendarMode && !timeGrids[resourceOfTask[i]].fits(lowerBound[i], durations[i])) {
                    return null;
                }
            }
            if (!changed) {
                break;
            }
        }
        if (calendarMode) {
            for (var edge : upperEdges) {
                if (lowerBound[edge[1]] > (long) lowerBound[edge[0]] + edge[2]) {
                    return null;
                }
            }
        }
        return lowerBound;
    }

    /**
     * @param starts the start minute per task
     * @param durations the duration per task
     * @param orderOfTask the dense order index per task, or -1 when the task has no order
     * @param dueMinutes the due minute per order
     * @param orderWeights the tardiness weight per order
     * @param completionScratch reusable buffer of length {@code dueMinutes.length}
     * @return the lexicographic objective of the given start assignment
     */
    public static ScheduleObjective objective(int[] starts, int[] durations, int[] orderOfTask, int[] dueMinutes,
            int[] orderWeights, long[] completionScratch) {
        return ScheduleObjective.evaluate(starts, durations, orderOfTask, dueMinutes, orderWeights, completionScratch);
    }

    /**
     * @param starts the start minute per task
     * @param durations the duration per task
     * @return the latest end minute
     */
    public static int makespan(int[] starts, int[] durations) {
        var result = 0;
        for (var i = 0; i < starts.length; i++) {
            result = Math.max(result, starts[i] + durations[i]);
        }
        return result;
    }

    /**
     * @param taskCount the number of tasks
     * @param resources the resource index per task
     * @param candidateResources the candidate resource indices per task
     * @param candidateDurations the duration per candidate resource
     * @return the duration per task on its assigned resource
     */
    public static int[] durationsForAssignment(int taskCount, int[] resources, int[][] candidateResources,
            int[][] candidateDurations) {
        var durations = new int[taskCount];
        for (var task = 0; task < taskCount; task++) {
            durations[task] = durationFor(task, resources[task], candidateResources, candidateDurations);
        }
        return durations;
    }

    /**
     * @param task the task index
     * @param resource the resource index
     * @param candidateResources the candidate resource indices per task
     * @param candidateDurations the duration per candidate resource
     * @return the duration of the task on the resource
     * @throws IllegalArgumentException when the resource is not a candidate resource of the task
     */
    public static int durationFor(int task, int resource, int[][] candidateResources, int[][] candidateDurations) {
        return CandidateDurations.durationFor(resource, candidateResources[task], candidateDurations[task]);
    }

    /**
     * @param task the task index
     * @param candidateResources the candidate resource indices per task
     * @param candidateDurations the duration per candidate resource
     * @return the smallest duration of the task over all candidate resources
     */
    public static int minimumDuration(int task, int[][] candidateResources, int[][] candidateDurations) {
        return CandidateDurations.minimumDuration(candidateDurations[task]);
    }

    /**
     * Assigns every task to a candidate resource by increasing completion load.
     *
     * @param taskCount the number of tasks
     * @param resourceCount the number of resources
     * @param candidateResources the candidate resource indices per task
     * @param candidateDurations the duration per candidate resource
     * @param random the random source
     * @return the chosen resource index per task
     */
    public static int[] randomAssignment(int taskCount, int resourceCount, int[][] candidateResources,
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
}
