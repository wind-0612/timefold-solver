package ai.timefold.solver.examples.banquet.domain;

/**
 * A delivery commitment for the tasks that belong to it.
 * <p>
 * The completion minute of an order is the latest end minute of its assigned tasks.
 * An order completes on time when its completion is not after the due minute.
 *
 * @param id the unique order identifier
 * @param displayName the human readable order name
 * @param dueMinute the inclusive completion deadline in minutes, not negative
 * @param weight the tardiness penalty multiplier per late minute, positive
 */
public record ProductionOrder(String id, String displayName, int dueMinute, int weight) {

    public ProductionOrder {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("The id of a production order must not be blank.");
        }
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("The displayName of order (%s) must not be blank.".formatted(id));
        }
        if (dueMinute < 0) {
            throw new IllegalArgumentException("The dueMinute (%d) of order (%s) must not be negative."
                    .formatted(dueMinute, id));
        }
        if (weight < 1) {
            throw new IllegalArgumentException("The weight (%d) of order (%s) must be positive."
                    .formatted(weight, id));
        }
    }

    /** @return the number of late minutes for the given completion minute, or zero when on time. */
    public int tardinessMinutes(int completionMinute) {
        return Math.max(0, completionMinute - dueMinute);
    }

    @Override
    public String toString() {
        return id;
    }
}
