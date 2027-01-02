package ai.timefold.solver.examples.banquet.solver;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.StartTimes;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.domain.ResourceCalendar;

import org.junit.jupiter.api.Test;

class CalendarSchedulingTest {

    /** Two eight-minute tasks share a resource with working windows [0,10) and [100,110). */
    @Test
    void solverSchedulesOnlyInsideWorkingWindows() {
        var calendar = new ResourceCalendar(ProductionResource.FRYER, new int[][] { { 0, 10 }, { 100, 110 } });
        var order = new ProductionOrder("ORDER-1", "加急单", 110, 1);
        var first = new ProductionTask("T1", "加急单", "工序 1", ProductionResource.FRYER, 8, null);
        var second = new ProductionTask("T2", "加急单", "工序 2", ProductionResource.FRYER, 8, null);
        first.setOrder(order);
        second.setOrder(order);
        var problem = new ProductionSchedule(List.of(first, second), List.of(), StartTimes.upTo(100), List.of(calendar));

        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(2));

        assertThat(solution.getScore().hardScore()).isZero();
        assertThat(solution.getScore().mediumScore()).isZero();
        assertThat(solution.getTotalTardinessMinutes()).isZero();
        for (var task : solution.getTaskList()) {
            assertThat(calendar.timeGrid().fits(task.getStartMinute(), task.getDurationMinutes())).isTrue();
        }
        assertThat(solution.getMakespan()).isEqualTo(108);
    }
}
