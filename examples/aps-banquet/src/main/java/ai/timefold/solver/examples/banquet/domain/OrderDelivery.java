package ai.timefold.solver.examples.banquet.domain;

/**
 * The delivery outcome of one order in a solved schedule.
 *
 * @param order the order that was evaluated
 * @param completionMinute the latest end minute of the assigned tasks of the order
 * @param tardinessMinutes the minutes by which the completion is late, or zero when on time
 */
public record OrderDelivery(ProductionOrder order, int completionMinute, int tardinessMinutes) {
}
