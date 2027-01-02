package ai.timefold.solver.examples.banquet.search;

import java.util.ArrayList;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.ScheduleObjective;

/**
 * Finds the critical path blocks of a schedule and enumerates their neighborhood moves.
 * <p>
 * A block is a maximal run of consecutive critical tasks on one resource without idle time.
 */
final class CriticalBlockAnalyzer {

    static final int MODE_SWAP = 0;
    static final int MODE_REINSERT = 1;

    private final int taskCount;
    private final int[] tail;
    private final boolean[] critical;
    private final int[] blockResource;
    private final int[] blockStartPosition;
    private final int[] blockEndPosition;
    private final boolean[] blockAllowFirstSwap;
    private final boolean[] blockAllowLastSwap;
    private int blockCount;

    CriticalBlockAnalyzer(int taskCount) {
        this.taskCount = taskCount;
        this.tail = new int[taskCount];
        this.critical = new boolean[taskCount];
        this.blockResource = new int[taskCount];
        this.blockStartPosition = new int[taskCount];
        this.blockEndPosition = new int[taskCount];
        this.blockAllowFirstSwap = new boolean[taskCount];
        this.blockAllowLastSwap = new boolean[taskCount];
    }

    /**
     * Computes the task tails, the critical tasks, and the critical blocks.
     *
     * @param orders the current task orders per resource
     * @param network the evaluated precedence network
     * @param objective the objective of the current schedule
     */
    void analyze(List<List<Integer>> orders, PrecedenceNetwork network, ScheduleObjective objective) {
        // Tails: longest path from the end of each task to the end of the schedule.
        network.copyDurationsTo(tail);
        for (var k = taskCount - 1; k >= 0; k--) {
            var task = network.topo(k);
            var taskTail = tail[task];
            for (var e = network.inStart(task); e < network.inEnd(task); e++) {
                var predecessor = network.inSource(e);
                var candidate = network.inEdgeWeight(e) + taskTail;
                if (candidate > tail[predecessor]) {
                    tail[predecessor] = candidate;
                }
            }
            var predecessor = network.previousTask(task);
            if (predecessor != -1) {
                var candidate = network.duration(predecessor) + taskTail;
                if (candidate > tail[predecessor]) {
                    tail[predecessor] = candidate;
                }
            }
        }
        var makespan = 0;
        for (var i = 0; i < taskCount; i++) {
            makespan = Math.max(makespan, network.start(i) + tail[i]);
        }
        for (var i = 0; i < taskCount; i++) {
            critical[i] = network.start(i) + tail[i] == makespan;
        }
        var duePressure = objective.weightedTardiness() > 0;
        blockCount = 0;
        for (var resource = 0; resource < orders.size(); resource++) {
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
                    if (!critical[next] || network.start(next) != network.start(current) + network.duration(current)) {
                        break;
                    }
                    k++;
                }
                if (k > start) {
                    blockResource[blockCount] = resource;
                    blockStartPosition[blockCount] = start;
                    blockEndPosition[blockCount] = k;
                    blockAllowFirstSwap[blockCount] = duePressure || network.start(order.get(start)) > 0;
                    blockAllowLastSwap[blockCount] = duePressure
                            || network.start(order.get(k)) + network.duration(order.get(k)) < makespan;
                    blockCount++;
                }
                k++;
            }
        }
    }

    int blockCount() {
        return blockCount;
    }

    int blockResource(int blockIndex) {
        return blockResource[blockIndex];
    }

    int blockStartPosition(int blockIndex) {
        return blockStartPosition[blockIndex];
    }

    int blockEndPosition(int blockIndex) {
        return blockEndPosition[blockIndex];
    }

    boolean blockAllowFirstSwap(int blockIndex) {
        return blockAllowFirstSwap[blockIndex];
    }

    boolean blockAllowLastSwap(int blockIndex) {
        return blockAllowLastSwap[blockIndex];
    }

    boolean isCritical(int task) {
        return critical[task];
    }

    int tailOf(int task) {
        return tail[task];
    }

    /**
     * Returns the candidate moves of the N7 neighborhood for one critical block
     * that spans the positions {@code blockStart..blockEnd} in its resource order.
     * Each element is a pair {@code {from, to}} for an insertion:
     * remove the task at position {@code from} and insert it at position {@code to}.
     * The moves swap the first two or last two tasks of the block,
     * reinsert the first task before the block, and reinsert the last task after the block.
     *
     * @param blockStart the first position of the block
     * @param blockEnd the last position of the block
     * @param orderSize the size of the resource order
     * @return the candidate insertion moves
     */
    static List<int[]> blockMoves(int blockStart, int blockEnd, int orderSize) {
        return blockMoves(blockStart, blockEnd, orderSize, true);
    }

    /**
     * Returns the candidate moves of the N7 neighborhood for one critical block.
     * When {@code reinsertion} is false, only the swaps of the first two and last two tasks
     * of the block are returned.
     *
     * @param blockStart the first position of the block
     * @param blockEnd the last position of the block
     * @param orderSize the size of the resource order
     * @param reinsertion true to include boundary reinsertions
     * @return the candidate insertion moves
     */
    static List<int[]> blockMoves(int blockStart, int blockEnd, int orderSize, boolean reinsertion) {
        var flatMoves = new int[(orderSize + 4) * 2];
        var count = fillBlockMoves(flatMoves, blockStart, blockEnd, orderSize,
                reinsertion ? MODE_REINSERT : MODE_SWAP, true, true);
        var moves = new ArrayList<int[]>(count);
        for (var m = 0; m < count; m++) {
            moves.add(new int[] { flatMoves[2 * m], flatMoves[2 * m + 1] });
        }
        return moves;
    }

    /**
     * Writes the candidate moves of one critical block into a flat buffer.
     *
     * @param flatMoves the buffer of {@code {from, to}} pairs
     * @param blockStart the first position of the block
     * @param blockEnd the last position of the block
     * @param orderSize the size of the resource order
     * @param mode {@link #MODE_SWAP} or {@link #MODE_REINSERT}
     * @param allowFirstSwap true to swap the first two tasks of the block
     * @param allowLastSwap true to swap the last two tasks of the block
     * @return the number of moves written to the buffer
     */
    static int fillBlockMoves(int[] flatMoves, int blockStart, int blockEnd, int orderSize, int mode,
            boolean allowFirstSwap, boolean allowLastSwap) {
        var count = 0;
        if (allowFirstSwap) {
            // Swap the first two tasks of the block.
            flatMoves[2 * count] = blockStart;
            flatMoves[2 * count + 1] = blockStart + 1;
            count++;
        }
        if (blockEnd - blockStart > 1 && allowLastSwap) {
            // Swap the last two tasks of the block.
            flatMoves[2 * count] = blockEnd;
            flatMoves[2 * count + 1] = blockEnd - 1;
            count++;
        }
        if (mode == MODE_REINSERT) {
            // Reinsert the first task anywhere before the block.
            for (var target = blockStart - 1; target >= 0; target--) {
                flatMoves[2 * count] = blockStart;
                flatMoves[2 * count + 1] = target;
                count++;
            }
            // Reinsert the last task anywhere after the block.
            for (var target = blockEnd + 1; target < orderSize; target++) {
                flatMoves[2 * count] = blockEnd;
                flatMoves[2 * count + 1] = target;
                count++;
            }
        }
        return count;
    }
}
