package ai.timefold.solver.examples.banquet.search;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tabu tenures for task reordering moves and resource reassignment moves. */
final class TabuMemory {

    private final Map<Long, Integer> blockUntil = new HashMap<>();
    private final Map<Long, Integer> assignmentUntil = new HashMap<>();

    /**
     * @param order the resource task order before the move
     * @param from the position of the moved task
     * @param to the target position
     * @param makespan the candidate makespan
     * @param bestMakespan the best makespan found so far
     * @param iteration the current iteration
     * @return true when the move is not tabu or improves the best makespan
     */
    boolean isBlockMoveAllowed(List<Integer> order, int from, int to, int makespan, int bestMakespan,
            int iteration) {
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
            var until = blockUntil.get(pairKey(movedTask, order.get(k)));
            if (until != null && until > iteration) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param task the moved task
     * @param targetResource the target resource
     * @param makespan the candidate makespan
     * @param bestMakespan the best makespan found so far
     * @param iteration the current iteration
     * @return true when the assignment is not tabu or improves the best makespan
     */
    boolean isAssignAllowed(int task, int targetResource, int makespan, int bestMakespan, int iteration) {
        if (makespan < bestMakespan) {
            return true;
        }
        var until = assignmentUntil.get(assignKey(task, targetResource));
        return until == null || until <= iteration;
    }

    /**
     * @param movedTask the moved task
     * @param order the resource task order before the move
     * @param from the position of the moved task
     * @param to the target position
     * @param iteration the current iteration
     * @param tenure the tabu tenure in iterations
     */
    void forbidBlockMove(int movedTask, List<Integer> order, int from, int to, int iteration, int tenure) {
        var low = Math.min(from, to);
        var high = Math.max(from, to);
        for (var k = low; k <= high; k++) {
            if (k != from) {
                blockUntil.put(pairKey(movedTask, order.get(k)), iteration + tenure);
            }
        }
    }

    /**
     * @param task the moved task
     * @param sourceResource the resource that the task leaves
     * @param iteration the current iteration
     * @param tenure the tabu tenure in iterations
     */
    void forbidAssignment(int task, int sourceResource, int iteration, int tenure) {
        assignmentUntil.put(assignKey(task, sourceResource), iteration + tenure);
    }

    private static long assignKey(int task, int resource) {
        return ((long) task << 32) | (resource & 0xffffffffL);
    }

    private static long pairKey(int first, int second) {
        var low = Math.min(first, second);
        var high = Math.max(first, second);
        return ((long) low << 32) | (high & 0xffffffffL);
    }
}
