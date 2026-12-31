package ai.timefold.solver.examples.banquet;

/** A timing relation between two tasks, with delay bounds in minutes. */
public record TaskDependency(String id, String predecessorId, DependencyAnchor predecessorAnchor, String successorId,
        int minimumDelay, int maximumDelay) {

    int violationMinutes(CookingTask predecessor, CookingTask successor) {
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
