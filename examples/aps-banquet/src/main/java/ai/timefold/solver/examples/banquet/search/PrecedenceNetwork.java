package ai.timefold.solver.examples.banquet.search;

import java.util.Arrays;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.CandidateDurations;
import ai.timefold.solver.examples.banquet.common.ScheduleObjective;
import ai.timefold.solver.examples.banquet.common.TimeGrid;

/**
 * Precedence network and resource order state of one tabu search.
 * <p>
 * It stores the dependency edges, the resource sequence links, and the earliest start minutes.
 * A longest-path pass over the combined precedence and resource graph evaluates a schedule
 * and detects cycles.
 */
final class PrecedenceNetwork {

    private final int taskCount;
    private final int[][] candidateResources;
    private final int[][] candidateDurations;
    private final int[] durations;
    private final int[] resourceOfTask;
    private final int[] position;
    private final int[] nextTask;
    private final int[] prevTask;
    private final int[] depPredCount;
    private final int[] outStart;
    private final int[] outTarget;
    private final int[] outWeight;
    private final boolean[] outFollowsDuration;
    private final int[] inStart;
    private final int[] inSource;
    private final int[] inWeight;
    private final boolean[] inFollowsDuration;
    private final int[] indegree;
    private final int[] queue;
    private final int[] scratchQueue;
    private final int[] starts;
    private final int[] candidateStarts;
    private final int[] topo;
    private final TimeGrid[] timeGrids;
    private final int[] orderOfTask;
    private final int[] dueMinutes;
    private final int[] orderWeights;
    private final long[] completionScratch;

    PrecedenceNetwork(int taskCount, int[] durations, int[] resources, int[][] candidateResources,
            int[][] candidateDurations, List<Integer> depFrom, List<Integer> depTo, List<Integer> depWeight,
            boolean[] depFollowsDuration, TimeGrid[] timeGrids, int[] orderOfTask, int[] dueMinutes,
            int[] orderWeights) {
        this.taskCount = taskCount;
        this.candidateResources = candidateResources;
        this.candidateDurations = candidateDurations;
        this.durations = durations.clone();
        this.resourceOfTask = Arrays.copyOf(resources, taskCount);
        for (var task = 0; task < taskCount; task++) {
            this.durations[task] = durationFor(task, this.resourceOfTask[task]);
        }
        this.position = new int[taskCount];
        this.nextTask = new int[taskCount];
        this.prevTask = new int[taskCount];
        Arrays.fill(this.nextTask, -1);
        Arrays.fill(this.prevTask, -1);
        this.indegree = new int[taskCount];
        this.queue = new int[taskCount];
        this.scratchQueue = new int[taskCount];
        this.starts = new int[taskCount];
        this.candidateStarts = new int[taskCount];
        this.topo = new int[taskCount];
        this.timeGrids = timeGrids;
        this.orderOfTask = orderOfTask == null ? null : orderOfTask;
        this.dueMinutes = dueMinutes == null ? new int[0] : dueMinutes;
        this.orderWeights = orderWeights == null ? new int[0] : orderWeights;
        this.completionScratch = new long[this.dueMinutes.length];

        var depCount = depFrom.size();
        this.depPredCount = new int[taskCount];
        for (var e = 0; e < depCount; e++) {
            depPredCount[depTo.get(e)]++;
        }
        this.outStart = new int[taskCount + 1];
        for (var e = 0; e < depCount; e++) {
            outStart[depFrom.get(e) + 1]++;
        }
        for (var i = 0; i < taskCount; i++) {
            outStart[i + 1] += outStart[i];
        }
        this.outTarget = new int[depCount];
        this.outWeight = new int[depCount];
        this.outFollowsDuration = new boolean[depCount];
        var cursor = Arrays.copyOf(outStart, taskCount);
        for (var e = 0; e < depCount; e++) {
            var slot = cursor[depFrom.get(e)]++;
            outTarget[slot] = depTo.get(e);
            outWeight[slot] = depWeight.get(e);
            outFollowsDuration[slot] = depFollowsDuration != null && depFollowsDuration[e];
        }
        this.inStart = new int[taskCount + 1];
        for (var e = 0; e < depCount; e++) {
            inStart[depTo.get(e) + 1]++;
        }
        for (var i = 0; i < taskCount; i++) {
            inStart[i + 1] += inStart[i];
        }
        this.inSource = new int[depCount];
        this.inWeight = new int[depCount];
        this.inFollowsDuration = new boolean[depCount];
        cursor = Arrays.copyOf(inStart, taskCount);
        for (var e = 0; e < depCount; e++) {
            var slot = cursor[depTo.get(e)]++;
            inSource[slot] = depFrom.get(e);
            inWeight[slot] = depWeight.get(e);
            inFollowsDuration[slot] = depFollowsDuration != null && depFollowsDuration[e];
        }
    }

    int durationFor(int task, int resource) {
        return CandidateDurations.durationOrFallback(resource, candidateResources[task], candidateDurations[task],
                durations[task]);
    }

    int[] candidateResourcesOf(int task) {
        return candidateResources[task];
    }

    int candidateDuration(int task, int candidateIndex) {
        return candidateDurations[task][candidateIndex];
    }

    int duration(int task) {
        return durations[task];
    }

    void copyDurationsTo(int[] target) {
        System.arraycopy(durations, 0, target, 0, taskCount);
    }

    int resourceOfTask(int task) {
        return resourceOfTask[task];
    }

    int[] copyResources() {
        return Arrays.copyOf(resourceOfTask, taskCount);
    }

    int positionOf(int task) {
        return position[task];
    }

    int start(int task) {
        return starts[task];
    }

    int[] copyStarts() {
        return starts.clone();
    }

    int currentMakespan() {
        return makespan(starts);
    }

    ScheduleObjective currentObjective() {
        return objective(starts);
    }

    ScheduleObjective candidateObjective() {
        return objective(candidateStarts);
    }

    private ScheduleObjective objective(int[] startTimes) {
        if (orderOfTask == null) {
            return new ScheduleObjective(0, makespan(startTimes));
        }
        return ScheduleObjective.evaluate(startTimes, durations, orderOfTask, dueMinutes, orderWeights,
                completionScratch);
    }

    int candidateMakespan() {
        return makespan(candidateStarts);
    }

    int topo(int index) {
        return topo[index];
    }

    int previousTask(int task) {
        return prevTask[task];
    }

    int inStart(int task) {
        return inStart[task];
    }

    int inEnd(int task) {
        return inStart[task + 1];
    }

    int inSource(int edge) {
        return inSource[edge];
    }

    int inWeight(int edge) {
        return inWeight[edge];
    }

    boolean inFollowsDuration(int edge) {
        return inFollowsDuration[edge];
    }

    int inEdgeWeight(int edge) {
        var source = inSource[edge];
        return inWeight[edge] + (inFollowsDuration[edge] ? durations[source] : 0);
    }

    int readyTime(int task) {
        var ready = 0;
        for (var e = inStart[task]; e < inStart[task + 1]; e++) {
            ready = Math.max(ready, starts[inSource[e]] + inEdgeWeight(e));
        }
        return ready;
    }

    /**
     * Evaluates the current resource orders and stores the earliest start minutes.
     *
     * @return false when the graph contains a cycle
     */
    boolean evaluate() {
        return evaluate(starts, topo);
    }

    /**
     * Evaluates the current resource orders into the candidate start buffer.
     *
     * @return false when the graph contains a cycle
     */
    boolean evaluateCandidate() {
        return evaluate(candidateStarts, scratchQueue);
    }

    private boolean evaluate(int[] outStarts, int[] queueOut) {
        Arrays.fill(outStarts, 0);
        for (var i = 0; i < taskCount; i++) {
            indegree[i] = depPredCount[i] + (prevTask[i] != -1 ? 1 : 0);
        }
        var head = 0;
        var tailIndex = 0;
        for (var i = 0; i < taskCount; i++) {
            if (indegree[i] == 0) {
                queueOut[tailIndex++] = i;
            }
        }
        while (head < tailIndex) {
            var task = queueOut[head++];
            var ready = 0;
            for (var e = inStart[task]; e < inStart[task + 1]; e++) {
                ready = Math.max(ready, outStarts[inSource[e]] + inEdgeWeight(e));
            }
            var previous = prevTask[task];
            if (previous != -1) {
                ready = Math.max(ready, outStarts[previous] + durations[previous]);
            }
            var grid = timeGrids == null ? TimeGrid.ALL_DAY : timeGrids[resourceOfTask[task]];
            var start = grid.nextStart(ready, durations[task]);
            if (start < 0) {
                return false;
            }
            outStarts[task] = start;
            for (var e = outStart[task]; e < outStart[task + 1]; e++) {
                if (--indegree[outTarget[e]] == 0) {
                    queueOut[tailIndex++] = outTarget[e];
                }
            }
            var target = nextTask[task];
            if (target != -1 && --indegree[target] == 0) {
                queueOut[tailIndex++] = target;
            }
        }
        return tailIndex == taskCount;
    }

    int makespan(int[] startTimes) {
        var result = 0;
        for (var i = 0; i < taskCount; i++) {
            result = Math.max(result, startTimes[i] + durations[i]);
        }
        return result;
    }

    void syncPositions(List<List<Integer>> orders) {
        for (var resource = 0; resource < orders.size(); resource++) {
            refreshLinks(orders.get(resource));
        }
    }

    void insertWithPosition(List<List<Integer>> orders, int resource, int from, int to) {
        if (from == to) {
            return;
        }
        var order = orders.get(resource);
        var task = order.remove(from);
        order.add(to, task);
        var low = Math.max(0, Math.min(from, to) - 1);
        var high = Math.min(order.size() - 1, Math.max(from, to) + 1);
        for (var k = low; k <= high; k++) {
            linkAt(order, k);
        }
    }

    void moveTaskToResource(List<List<Integer>> orders, int task, int sourceResource, int targetResource,
            int targetPosition) {
        var sourceOrder = orders.get(sourceResource);
        var sourcePosition = position[task];
        sourceOrder.remove(sourcePosition);
        for (var k = sourcePosition; k < sourceOrder.size(); k++) {
            position[sourceOrder.get(k)] = k;
        }
        var targetOrder = orders.get(targetResource);
        targetOrder.add(targetPosition, task);
        for (var k = targetPosition; k < targetOrder.size(); k++) {
            position[targetOrder.get(k)] = k;
        }
        resourceOfTask[task] = targetResource;
        durations[task] = durationFor(task, targetResource);
        refreshLinks(sourceOrder);
        refreshLinks(targetOrder);
    }

    private void refreshLinks(List<Integer> order) {
        for (var k = 0; k < order.size(); k++) {
            linkAt(order, k);
        }
    }

    private void linkAt(List<Integer> order, int k) {
        var current = order.get(k);
        position[current] = k;
        prevTask[current] = k > 0 ? order.get(k - 1) : -1;
        nextTask[current] = k + 1 < order.size() ? order.get(k + 1) : -1;
    }
}
