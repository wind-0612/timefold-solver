package ai.timefold.solver.examples.banquet.domain;

/** A timing relation between two tasks, with delay bounds in minutes. */
public record TaskDependency(String id, String predecessorId, DependencyAnchor predecessorAnchor, String successorId,
        int minimumDelay, int maximumDelay) {

    /**
     * Returns the number of minutes by which the schedule violates this dependency.
     *
     * @param predecessor the predecessor task
     * @param successor the successor task
     * @return the violation in minutes, or zero when the dependency is satisfied or a task is unassigned
     */
    public int violationMinutes(ProductionTask predecessor, ProductionTask successor) {
        if (predecessor.getStartMinute() == null || successor.getStartMinute() == null) {
            return 0;
        }
        var anchorMinute = predecessorAnchor == DependencyAnchor.START
                ? predecessor.getStartMinute()
                : predecessor.getEndMinute();
        var actualDelay = (long) successor.getStartMinute() - anchorMinute;
        var violation = Math.max(0L, (long) minimumDelay - actualDelay)
                + Math.max(0L, actualDelay - maximumDelay);
        return Math.toIntExact(violation);
    }
}
