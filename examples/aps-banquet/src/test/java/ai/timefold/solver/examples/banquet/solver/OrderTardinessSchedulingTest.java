package ai.timefold.solver.examples.banquet.solver;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.StartTimes;
import ai.timefold.solver.examples.banquet.domain.BanquetSchedule;
import ai.timefold.solver.examples.banquet.domain.CookingTask;
import ai.timefold.solver.examples.banquet.domain.KitchenResource;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;

import org.junit.jupiter.api.Test;

/** Verifies that the solver spends its medium-level score budget on due date compliance. */
class OrderTardinessSchedulingTest {

    /**
     * Two tasks share one resource and only one of them can finish inside the tight deadline,
     * so a zero-medium schedule must start the high weight order first.
     */
    @Test
    void solverKeepsTheHighWeightOrderOnTime() {
        var rushOrder = new ProductionOrder("ORDER-R", "加急单", 10, 5);
        var normalOrder = new ProductionOrder("ORDER-N", "普通单", 40, 1);
        var rushTask = new CookingTask("R-task", "加急单", "烹饪", KitchenResource.FRYER, 8, null);
        rushTask.setOrder(rushOrder);
        var normalTask = new CookingTask("N-task", "普通单", "烹饪", KitchenResource.FRYER, 8, null);
        normalTask.setOrder(normalOrder);
        var problem = new BanquetSchedule(List.of(rushTask, normalTask), List.of(), StartTimes.upTo(40));

        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(2));

        assertThat(solution.getScore().hardScore()).isZero();
        assertThat(solution.getScore().mediumScore()).isZero();
        assertThat(solution.getTotalTardinessMinutes()).isZero();
        assertThat(solution.getMakespan()).isEqualTo(16);
    }
}
