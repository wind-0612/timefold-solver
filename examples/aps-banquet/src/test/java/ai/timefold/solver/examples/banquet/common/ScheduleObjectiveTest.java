package ai.timefold.solver.examples.banquet.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ScheduleObjectiveTest {

    @Test
    void comparesTardinessBeforeMakespan() {
        assertThat(new ScheduleObjective(0, 100)).isLessThan(new ScheduleObjective(1, 10));
        assertThat(new ScheduleObjective(2, 10)).isLessThan(new ScheduleObjective(2, 20));
        assertThat(new ScheduleObjective(2, 10)).isEqualTo(new ScheduleObjective(2, 10));
    }

    @Test
    void evaluateUsesTheLatestCompletionPerOrder() {
        var starts = new int[] { 10, 25 };
        var durations = new int[] { 5, 10 };
        var orderOfTask = new int[] { 0, 0 };
        var dueMinutes = new int[] { 30 };
        var orderWeights = new int[] { 2 };
        var scratch = new long[1];

        var objective = ScheduleObjective.evaluate(starts, durations, orderOfTask, dueMinutes, orderWeights, scratch);

        assertThat(objective.weightedTardiness()).isEqualTo(10);
        assertThat(objective.makespan()).isEqualTo(35);
    }

    @Test
    void evaluateReusesScratchWithoutStaleCompletions() {
        var starts = new int[] { 40 };
        var durations = new int[] { 5 };
        var orderOfTask = new int[] { 0 };
        var dueMinutes = new int[] { 30 };
        var orderWeights = new int[] { 3 };
        var scratch = new long[] { 999 };

        var objective = ScheduleObjective.evaluate(starts, durations, orderOfTask, dueMinutes, orderWeights, scratch);

        assertThat(objective.weightedTardiness()).isEqualTo(45);
        assertThat(objective.makespan()).isEqualTo(45);
    }

    @Test
    void evaluateWithoutOrdersReducesToMakespan() {
        var starts = new int[] { 0, 12 };
        var durations = new int[] { 8, 8 };
        var orderOfTask = new int[] { -1, -1 };

        var objective = ScheduleObjective.evaluate(starts, durations, orderOfTask, new int[0], new int[0],
                new long[0]);

        assertThat(objective.weightedTardiness()).isZero();
        assertThat(objective.makespan()).isEqualTo(20);
    }
}
