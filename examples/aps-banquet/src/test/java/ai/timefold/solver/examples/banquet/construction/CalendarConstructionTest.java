package ai.timefold.solver.examples.banquet.construction;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Random;

import ai.timefold.solver.examples.banquet.common.TimeGrid;

import org.junit.jupiter.api.Test;

class CalendarConstructionTest {

    private static final TimeGrid[] GRIDS = { new TimeGrid(new int[][] { { 0, 10 }, { 100, 110 } }) };

    @Test
    void evaluateAlignsStartsToWorkingWindows() {
        var orders = List.of(List.of(0, 1));
        var durations = new int[] { 8, 8 };

        var starts = OrderEvaluator.evaluate(orders, 2, durations, 100,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), GRIDS);

        assertThat(starts).containsExactly(0, 100);
    }

    @Test
    void evaluateReturnsNullWhenTaskExceedsEveryWindow() {
        var orders = List.of(List.of(0, 1));
        var durations = new int[] { 8, 20 };

        var starts = OrderEvaluator.evaluate(orders, 2, durations, 100,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), GRIDS);

        assertThat(starts).isNull();
    }

    @Test
    void evaluateRejectsUpperDelayViolationsAcrossGaps() {
        var orders = List.of(List.of(0, 1));
        var durations = new int[] { 8, 8 };

        var starts = OrderEvaluator.evaluate(orders, 2, durations, 100,
                List.of(), List.of(), List.of(), List.of(0), List.of(1), List.of(20), GRIDS);

        assertThat(starts).isNull();
    }

    @Test
    void gifflerThompsonProducesCalendarFeasibleOrders() {
        var jobs = List.of(List.of(0, 1));
        var durations = new int[] { 8, 8 };

        var orders = GifflerThompson.orders(jobs, 1, new int[] { 0, 0 }, durations, new Random(0),
                GifflerThompson.Rule.MWKR, GRIDS);
        var starts = OrderEvaluator.evaluate(orders, 2, durations, 100,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), GRIDS);

        assertThat(orders.getFirst()).containsExactly(0, 1);
        assertThat(starts).containsExactly(0, 100);
    }
}
