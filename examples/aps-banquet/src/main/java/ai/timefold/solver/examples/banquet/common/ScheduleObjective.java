package ai.timefold.solver.examples.banquet.common;

import java.util.Arrays;

/**
 * Lexicographic objective of a constructed schedule: weighted order tardiness first, makespan second.
 * <p>
 * This mirrors the medium/soft levels of the planning score. Schedules without orders have zero
 * weighted tardiness, so the objective reduces to the makespan.
 */
public final class ScheduleObjective implements Comparable<ScheduleObjective> {

    public static final ScheduleObjective INFEASIBLE = new ScheduleObjective(Long.MAX_VALUE, Integer.MAX_VALUE);

    private final long weightedTardiness;
    private final int makespan;

    public ScheduleObjective(long weightedTardiness, int makespan) {
        this.weightedTardiness = weightedTardiness;
        this.makespan = makespan;
    }

    /**
     * @param starts the start minute per task
     * @param durations the duration per task
     * @param orderOfTask the dense order index per task, or -1 when the task has no order
     * @param dueMinutes the due minute per order
     * @param orderWeights the tardiness weight per order
     * @param completionScratch reusable buffer of length {@code dueMinutes.length}
     * @return the objective of the given start assignment
     */
    public static ScheduleObjective evaluate(int[] starts, int[] durations, int[] orderOfTask, int[] dueMinutes,
            int[] orderWeights, long[] completionScratch) {
        Arrays.fill(completionScratch, 0L);
        var makespan = 0L;
        for (var task = 0; task < starts.length; task++) {
            var end = (long) starts[task] + durations[task];
            makespan = Math.max(makespan, end);
            var order = orderOfTask[task];
            if (order >= 0 && end > completionScratch[order]) {
                completionScratch[order] = end;
            }
        }
        var weightedTardiness = 0L;
        for (var order = 0; order < dueMinutes.length; order++) {
            if (completionScratch[order] > dueMinutes[order]) {
                weightedTardiness += (completionScratch[order] - dueMinutes[order]) * orderWeights[order];
            }
        }
        return new ScheduleObjective(weightedTardiness, (int) Math.min(Integer.MAX_VALUE, makespan));
    }

    /** @return the total weighted late minutes over all orders. */
    public long weightedTardiness() {
        return weightedTardiness;
    }

    /** @return the latest end minute of all tasks. */
    public int makespan() {
        return makespan;
    }

    @Override
    public int compareTo(ScheduleObjective other) {
        var tardinessComparison = Long.compare(weightedTardiness, other.weightedTardiness);
        return tardinessComparison != 0 ? tardinessComparison : Integer.compare(makespan, other.makespan);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ScheduleObjective objective)) {
            return false;
        }
        return weightedTardiness == objective.weightedTardiness && makespan == objective.makespan;
    }

    @Override
    public int hashCode() {
        return 31 * Long.hashCode(weightedTardiness) + Integer.hashCode(makespan);
    }

    @Override
    public String toString() {
        return "%d tardiness / %d makespan".formatted(weightedTardiness, makespan);
    }
}
