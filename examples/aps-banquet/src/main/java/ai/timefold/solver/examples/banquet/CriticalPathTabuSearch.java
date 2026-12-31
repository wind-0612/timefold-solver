package ai.timefold.solver.examples.banquet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Tabu search over resource task orders with a critical-block neighborhood (N7).
 * <p>
 * The neighborhood swaps the first two or last two tasks of each critical block (N5),
 * and reinserts a boundary task before or after the block (boundary reinsertion).
 * Each search run starts with the cheap swap-only neighborhood and switches to the full
 * reinsertion neighborhood after a stagnation period.
 * The instance must be a pure job shop: all constraints are lower-bound precedence edges.
 * An evaluation uses a longest-path computation on the combined precedence and resource graph.
 */
final class CriticalPathTabuSearch {

    /** Result of one tabu search run. */
    record Outcome(List<List<Integer>> orders, int[] starts, int makespan) {
    }

    private final int taskCount;
    private final int resourceCount;
    private final int[] durations;
    private final int[] resources;
    private final int[] position;
    private final int[] depPredCount;
    private final int[] outStart;
    private final int[] outTarget;
    private final int[] outWeight;
    private final int[] inStart;
    private final int[] inSource;
    private final int[] inWeight;
    private final int[] indegree;
    private final int[] queue;
    private final int[] scratchQueue;
    private final int[] starts;
    private final int[] candidateStarts;
    private final int[] tail;
    private final int[] topo;
    private final boolean[] critical;
    private final int[] blockResource;
    private final int[] blockStartPosition;
    private final int[] blockEndPosition;
    private final int[] moveBuffer;
    private final long[] seenKeys;
    private final int[] seenStamps;
    private int blockCount;

    private CriticalPathTabuSearch(int taskCount, int resourceCount, int[] durations, int[] resources,
            List<Integer> depFrom, List<Integer> depTo, List<Integer> depWeight) {
        this.taskCount = taskCount;
        this.resourceCount = resourceCount;
        this.durations = durations;
        this.resources = resources;
        this.position = new int[taskCount];
        this.indegree = new int[taskCount];
        this.queue = new int[taskCount];
        this.scratchQueue = new int[taskCount];
        this.starts = new int[taskCount];
        this.candidateStarts = new int[taskCount];
        this.tail = new int[taskCount];
        this.topo = new int[taskCount];
        this.critical = new boolean[taskCount];
        this.blockResource = new int[taskCount];
        this.blockStartPosition = new int[taskCount];
        this.blockEndPosition = new int[taskCount];
        this.moveBuffer = new int[(taskCount + 2) * 2];
        var seenSize = 16;
        while (seenSize < 4 * taskCount) {
            seenSize <<= 1;
        }
        this.seenKeys = new long[seenSize];
        this.seenStamps = new int[seenSize];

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
        var cursor = Arrays.copyOf(outStart, taskCount);
        for (var e = 0; e < depCount; e++) {
            var slot = cursor[depFrom.get(e)]++;
            outTarget[slot] = depTo.get(e);
            outWeight[slot] = depWeight.get(e);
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
        cursor = Arrays.copyOf(inStart, taskCount);
        for (var e = 0; e < depCount; e++) {
            var slot = cursor[depTo.get(e)]++;
            inSource[slot] = depFrom.get(e);
            inWeight[slot] = depWeight.get(e);
        }
    }

    /** Runs tabu search and returns the best schedule that it finds, or null when the start orders are infeasible. */
    static Outcome search(List<List<Integer>> initialOrders, int taskCount, int resourceCount, int[] durations,
            int[] resources, List<Integer> depFrom, List<Integer> depTo, List<Integer> depWeight,
            int iterationLimit, Random random, BooleanSupplier terminated, IntConsumer improvementListener) {
        var search = new CriticalPathTabuSearch(taskCount, resourceCount, durations, resources, depFrom, depTo,
                depWeight);
        return search.run(initialOrders, iterationLimit, random, terminated, improvementListener);
    }

    private Outcome run(List<List<Integer>> initialOrders, int iterationLimit, Random random,
            BooleanSupplier terminated, IntConsumer improvementListener) {
        var currentOrders = copyOrders(initialOrders);
        syncPositions(currentOrders);
        if (!evaluate(currentOrders, starts, topo)) {
            return null;
        }
        var currentMakespan = makespan(starts);
        var bestOrders = copyOrders(currentOrders);
        var bestStarts = starts.clone();
        var bestMakespan = currentMakespan;
        var tabuUntil = new HashMap<Long, Integer>();
        var lastImprovement = 0;
        var reinsertion = false;

        for (var iteration = 1; iteration <= iterationLimit && !terminated.getAsBoolean(); iteration++) {
            if (!reinsertion && iteration - lastImprovement >= REINSERTION_SWITCH_STAGNATION) {
                reinsertion = true;
            }
            computeCriticalBlocks(currentOrders);
            var bestAllowedResource = -1;
            var bestAllowedFrom = -1;
            var bestAllowedTo = -1;
            var bestAllowedMakespan = Integer.MAX_VALUE;
            var bestAnyResource = -1;
            var bestAnyFrom = -1;
            var bestAnyTo = -1;
            var bestAnyMakespan = Integer.MAX_VALUE;

            for (var resource = 0; resource < resourceCount; resource++) {
                var order = currentOrders.get(resource);
                for (var blockIndex = 0; blockIndex < blockCount; blockIndex++) {
                    if (blockResource[blockIndex] != resource) {
                        continue;
                    }
                    var moveCount = fillBlockMoves(moveBuffer, blockStartPosition[blockIndex],
                            blockEndPosition[blockIndex], order.size(), reinsertion);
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
                        if (!markSeen(dedupeKey, iteration)) {
                            continue;
                        }
                        var result = evaluateMove(currentOrders, resource, from, to);
                        if (result == INFEASIBLE) {
                            continue;
                        }
                        if (result < bestAnyMakespan || (result == bestAnyMakespan && random.nextBoolean())) {
                            bestAnyMakespan = result;
                            bestAnyResource = resource;
                            bestAnyFrom = from;
                            bestAnyTo = to;
                        }
                        if (isAllowed(order, from, to, result, bestMakespan, tabuUntil, iteration)
                                && (result < bestAllowedMakespan
                                        || (result == bestAllowedMakespan && random.nextBoolean()))) {
                            bestAllowedMakespan = result;
                            bestAllowedResource = resource;
                            bestAllowedFrom = from;
                            bestAllowedTo = to;
                        }
                    }
                }
            }

            var moveResource = bestAllowedResource != -1 ? bestAllowedResource : bestAnyResource;
            var moveFrom = bestAllowedResource != -1 ? bestAllowedFrom : bestAnyFrom;
            var moveTo = bestAllowedResource != -1 ? bestAllowedTo : bestAnyTo;
            if (moveResource == -1) {
                break;
            }
            var moveOrder = currentOrders.get(moveResource);
            var movedTask = moveOrder.get(moveFrom);
            var tenure = 5 + random.nextInt(8);
            var low = Math.min(moveFrom, moveTo);
            var high = Math.max(moveFrom, moveTo);
            for (var k = low; k <= high; k++) {
                if (k != moveFrom) {
                    tabuUntil.put(pairKey(movedTask, moveOrder.get(k)), iteration + tenure);
                }
            }
            insertWithPosition(currentOrders, moveResource, moveFrom, moveTo);
            if (!evaluate(currentOrders, starts, topo)) {
                // Should not happen: the candidate was feasible. Stop.
                break;
            }
            currentMakespan = makespan(starts);

            if (currentMakespan < bestMakespan) {
                bestMakespan = currentMakespan;
                bestOrders = copyOrders(currentOrders);
                bestStarts = starts.clone();
                lastImprovement = iteration;
                if (improvementListener != null) {
                    improvementListener.accept(bestMakespan);
                }
            }
        }
        return new Outcome(bestOrders, bestStarts, bestMakespan);
    }

    private static final int INFEASIBLE = Integer.MAX_VALUE;
    /** Iterations without an improvement before the search enables boundary reinsertion. */
    private static final int REINSERTION_SWITCH_STAGNATION = 1000;

    /**
     * Returns the candidate moves of the N7 neighborhood for one critical block
     * that spans the positions {@code blockStart..blockEnd} in its resource order.
     * Each element is a pair {@code {from, to}} for an insertion:
     * remove the task at position {@code from} and insert it at position {@code to}.
     * The moves swap the first two or last two tasks of the block,
     * reinsert the first task before the block, and reinsert the last task after the block.
     */
    static List<int[]> blockMoves(int blockStart, int blockEnd, int orderSize) {
        return blockMoves(blockStart, blockEnd, orderSize, true);
    }

    /**
     * Returns the candidate moves of the N7 neighborhood for one critical block.
     * When {@code reinsertion} is false, only swaps are returned:
     * the first two and last two tasks of the block, and the tasks adjacent to the block boundaries.
     */
    static List<int[]> blockMoves(int blockStart, int blockEnd, int orderSize, boolean reinsertion) {
        var flatMoves = new int[(orderSize + 2) * 2];
        var count = fillBlockMoves(flatMoves, blockStart, blockEnd, orderSize, reinsertion);
        var moves = new ArrayList<int[]>(count);
        for (var m = 0; m < count; m++) {
            moves.add(new int[] {flatMoves[2 * m], flatMoves[2 * m + 1]});
        }
        return moves;
    }

    private static int fillBlockMoves(int[] flatMoves, int blockStart, int blockEnd, int orderSize,
            boolean reinsertion) {
        var count = 0;
        // Swap the first two tasks of the block.
        flatMoves[2 * count] = blockStart;
        flatMoves[2 * count + 1] = blockStart + 1;
        count++;
        // Swap the last two tasks of the block.
        if (blockEnd - blockStart > 1) {
            flatMoves[2 * count] = blockEnd;
            flatMoves[2 * count + 1] = blockEnd - 1;
            count++;
        }
        // Swap the first task with the adjacent task before the block, or reinsert it anywhere before the block.
        var firstTarget = reinsertion ? 0 : Math.max(0, blockStart - 1);
        for (var target = blockStart - 1; target >= firstTarget; target--) {
            flatMoves[2 * count] = blockStart;
            flatMoves[2 * count + 1] = target;
            count++;
        }
        // Swap the last task with the adjacent task after the block, or reinsert it anywhere after the block.
        var lastTarget = reinsertion ? orderSize - 1 : Math.min(orderSize - 1, blockEnd + 1);
        for (var target = blockEnd + 1; target <= lastTarget; target++) {
            flatMoves[2 * count] = blockEnd;
            flatMoves[2 * count + 1] = target;
            count++;
        }
        return count;
    }

    private boolean markSeen(long key, int stamp) {
        var mask = seenKeys.length - 1;
        var slot = (int) (key ^ (key >>> 32)) & mask;
        while (seenStamps[slot] == stamp) {
            if (seenKeys[slot] == key) {
                return false;
            }
            slot = (slot + 1) & mask;
        }
        seenStamps[slot] = stamp;
        seenKeys[slot] = key;
        return true;
    }

    private void computeCriticalBlocks(List<List<Integer>> orders) {
        // Tails: longest path from the start of each task to the end of the schedule.
        System.arraycopy(durations, 0, tail, 0, taskCount);
        for (var k = taskCount - 1; k >= 0; k--) {
            var task = topo[k];
            var taskTail = tail[task];
            for (var e = inStart[task]; e < inStart[task + 1]; e++) {
                var predecessor = inSource[e];
                var candidate = inWeight[e] + taskTail;
                if (candidate > tail[predecessor]) {
                    tail[predecessor] = candidate;
                }
            }
            var positionInOrder = position[task];
            if (positionInOrder > 0) {
                var predecessor = orders.get(resources[task]).get(positionInOrder - 1);
                var candidate = durations[predecessor] + taskTail;
                if (candidate > tail[predecessor]) {
                    tail[predecessor] = candidate;
                }
            }
        }
        var makespan = 0;
        for (var i = 0; i < taskCount; i++) {
            makespan = Math.max(makespan, starts[i] + tail[i]);
        }
        for (var i = 0; i < taskCount; i++) {
            critical[i] = starts[i] + tail[i] == makespan;
        }
        blockCount = 0;
        for (var resource = 0; resource < resourceCount; resource++) {
            var order = orders.get(resource);
            var k = 0;
            while (k < order.size()) {
                if (!critical[order.get(k)]) {
                    k++;
                    continue;
                }
                var start = k;
                while (k + 1 < order.size()) {
                    var current = order.get(k);
                    var next = order.get(k + 1);
                    if (!critical[next] || starts[next] != starts[current] + durations[current]) {
                        break;
                    }
                    k++;
                }
                if (k > start) {
                    blockResource[blockCount] = resource;
                    blockStartPosition[blockCount] = start;
                    blockEndPosition[blockCount] = k;
                    blockCount++;
                }
                k++;
            }
        }
    }

    private int evaluateMove(List<List<Integer>> orders, int resource, int from, int to) {
        insertWithPosition(orders, resource, from, to);
        var feasible = evaluate(orders, candidateStarts, scratchQueue);
        insertWithPosition(orders, resource, to, from);
        if (!feasible) {
            return INFEASIBLE;
        }
        return makespan(candidateStarts);
    }

    private static boolean isAllowed(List<Integer> order, int from, int to, int makespan, int bestMakespan,
            HashMap<Long, Integer> tabuUntil, int iteration) {
        if (makespan < bestMakespan) {
            return true;
        }
        var movedTask = order.get(from);
        var low = Math.min(from, to);
        var high = Math.max(from, to);
        for (var k = low; k <= high; k++) {
            if (k == from) {
                continue;
            }
            var until = tabuUntil.get(pairKey(movedTask, order.get(k)));
            if (until != null && until > iteration) {
                return false;
            }
        }
        return true;
    }

    private static long pairKey(int first, int second) {
        var low = Math.min(first, second);
        var high = Math.max(first, second);
        return ((long) low << 32) | (high & 0xffffffffL);
    }

    private void insertWithPosition(List<List<Integer>> orders, int resource, int from, int to) {
        if (from == to) {
            return;
        }
        var order = orders.get(resource);
        var task = order.remove(from);
        order.add(to, task);
        var low = Math.min(from, to);
        var high = Math.max(from, to);
        for (var k = low; k <= high; k++) {
            position[order.get(k)] = k;
        }
    }

    private void syncPositions(List<List<Integer>> orders) {
        for (var resource = 0; resource < orders.size(); resource++) {
            var order = orders.get(resource);
            for (var k = 0; k < order.size(); k++) {
                position[order.get(k)] = k;
            }
        }
    }

    private boolean evaluate(List<List<Integer>> orders, int[] outStarts, int[] queueOut) {
        Arrays.fill(outStarts, 0);
        for (var i = 0; i < taskCount; i++) {
            indegree[i] = depPredCount[i] + (position[i] > 0 ? 1 : 0);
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
            var start = outStarts[task];
            for (var e = outStart[task]; e < outStart[task + 1]; e++) {
                var target = outTarget[e];
                var candidate = start + outWeight[e];
                if (candidate > outStarts[target]) {
                    outStarts[target] = candidate;
                }
                if (--indegree[target] == 0) {
                    queueOut[tailIndex++] = target;
                }
            }
            var positionInOrder = position[task];
            var order = orders.get(resources[task]);
            if (positionInOrder + 1 < order.size()) {
                var target = order.get(positionInOrder + 1);
                var candidate = start + durations[task];
                if (candidate > outStarts[target]) {
                    outStarts[target] = candidate;
                }
                if (--indegree[target] == 0) {
                    queueOut[tailIndex++] = target;
                }
            }
        }
        return tailIndex == taskCount;
    }

    private int makespan(int[] startTimes) {
        var result = 0;
        for (var i = 0; i < taskCount; i++) {
            result = Math.max(result, startTimes[i] + durations[i]);
        }
        return result;
    }

    private List<List<Integer>> copyOrders(List<List<Integer>> orders) {
        var copy = new ArrayList<List<Integer>>(orders.size());
        for (var order : orders) {
            copy.add(new ArrayList<>(order));
        }
        return copy;
    }
}
