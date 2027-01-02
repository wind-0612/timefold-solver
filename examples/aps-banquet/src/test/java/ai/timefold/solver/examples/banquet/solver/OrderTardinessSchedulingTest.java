package ai.timefold.solver.examples.banquet.solver;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.test.ConstraintVerifier;
import ai.timefold.solver.examples.banquet.common.StartTimes;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;

import org.junit.jupiter.api.Test;

/** Verifies due date compliance on the scoring layer and hard feasibility on the solver layer. */
class OrderTardinessSchedulingTest {

    /**
     * Two tasks share one resource, so both orders have the same makespan.
     * The medium score must break that tie in favor of the high weight order.
     */
    @Test
    void mediumScorePrefersTheHighWeightOrderOnTime() {
        var rushOrder = new ProductionOrder("ORDER-R", "加急单", 10, 5);
        var normalOrder = new ProductionOrder("ORDER-N", "普通单", 40, 1);
        var rushTask = new ProductionTask("R-task", "加急单", "烹饪", ProductionResource.FRYER, 8, null);
        rushTask.setOrder(rushOrder);
        var normalTask = new ProductionTask("N-task", "普通单", "烹饪", ProductionResource.FRYER, 8, null);
        normalTask.setOrder(normalOrder);
        var problem = new ProductionSchedule(List.of(rushTask, normalTask), List.of(), StartTimes.upTo(40));

        var verifier = ConstraintVerifier.build(new BanquetConstraintProvider(),
                ProductionSchedule.class, ProductionTask.class);
        var onTime = createAssignment(rushOrder, normalOrder, 0, 8);
        var late = createAssignment(rushOrder, normalOrder, 8, 0);

        assertThat((HardMediumSoftScore) verifier.verifyThat().givenSolution(onTime).getScore())
                .isEqualTo(HardMediumSoftScore.ofSoft(-16));
        assertThat((HardMediumSoftScore) verifier.verifyThat().givenSolution(late).getScore())
                .isEqualTo(HardMediumSoftScore.of(0, -30, -16));

        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(2));
        assertThat(solution.getScore().hardScore()).isZero();
        assertThat(solution.getScore().mediumScore()).isZero();
        assertThat(solution.getTotalTardinessMinutes()).isZero();
        assertThat(solution.getMakespan()).isEqualTo(16);
    }

    private static ProductionSchedule createAssignment(ProductionOrder rushOrder, ProductionOrder normalOrder,
            int rushStart, int normalStart) {
        var rushTask = new ProductionTask("R-task", "加急单", "烹饪", ProductionResource.FRYER, 8, rushStart);
        rushTask.setOrder(rushOrder);
        var normalTask = new ProductionTask("N-task", "普通单", "烹饪", ProductionResource.FRYER, 8, normalStart);
        normalTask.setOrder(normalOrder);
        return new ProductionSchedule(List.of(rushTask, normalTask), List.of(), StartTimes.upTo(40));
    }
}
