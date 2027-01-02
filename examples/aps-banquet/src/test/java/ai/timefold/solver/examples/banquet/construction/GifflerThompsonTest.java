package ai.timefold.solver.examples.banquet.construction;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Random;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.test.ConstraintVerifier;
import ai.timefold.solver.examples.banquet.data.BanquetData;
import ai.timefold.solver.examples.banquet.data.JobShopData;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.settings.ApplicationSettings;
import ai.timefold.solver.examples.banquet.solver.BanquetConstraintProvider;
import ai.timefold.solver.examples.banquet.testsupport.InstanceTestSupport;

import org.junit.jupiter.api.Test;

class GifflerThompsonTest {

    private static final Path JOB_SHOP_FILE = ApplicationSettings.jobShopFile();

    @Test
    void jobChainsMapsEachJobAndRejectsTheBanquetModel() throws Exception {
        var ft06 = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");

        var chains = GifflerThompson.jobChains(ft06);

        assertThat(chains).hasSize(6);
        assertThat(chains).allSatisfy(chain -> assertThat(chain).hasSize(6));
        var taskIds = new HashSet<String>();
        for (var chain : chains) {
            for (var index : chain) {
                taskIds.add(ft06.getTaskList().get(index).getId());
            }
        }
        assertThat(taskIds).hasSize(36);
        assertThat(GifflerThompson.jobChains(BanquetData.createBaseSchedule())).isNull();
    }

    @Test
    void ordersScheduleEachTaskOnceForEveryRule() throws Exception {
        var ft06 = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");
        var chains = GifflerThompson.jobChains(ft06);
        var durations = InstanceTestSupport.durations(ft06);
        var resources = InstanceTestSupport.resources(ft06);

        for (var rule : GifflerThompson.Rule.values()) {
            for (var seed = 0; seed < 5; seed++) {
                var orders = GifflerThompson.orders(chains, resources.length, resources, durations,
                        new Random(seed), rule);

                var scheduled = new HashSet<Integer>();
                for (var order : orders) {
                    scheduled.addAll(order);
                }
                assertThat(scheduled).as("rule %s seed %d", rule, seed).hasSize(36);
            }
        }
    }

    @Test
    void ft06GifflerThompsonOrdersFormAFeasibleSchedule() throws Exception {
        var ft06 = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");
        var chains = GifflerThompson.jobChains(ft06);
        var durations = InstanceTestSupport.durations(ft06);
        var resources = InstanceTestSupport.resources(ft06);
        var orders = GifflerThompson.orders(chains, resources.length, resources, durations,
                new Random(0L), GifflerThompson.Rule.MWKR);
        var edges = InstanceTestSupport.edges(ft06, durations);

        var starts = OrderEvaluator.evaluate(orders, ft06.getTaskList().size(), durations,
                ft06.getStartMinuteList().getLast(), edges.lowFrom(), edges.lowTo(), edges.lowOffset(),
                edges.upFrom(), edges.upTo(), edges.upCap());

        assertThat(starts).isNotNull();
        var makespan = 0;
        for (var i = 0; i < starts.length; i++) {
            assertThat(starts[i]).isNotNegative();
            makespan = Math.max(makespan, starts[i] + durations[i]);
        }
        assertThat(makespan).isLessThanOrEqualTo(70);
        for (var i = 0; i < starts.length; i++) {
            ft06.getTaskList().get(i).setStartMinute(starts[i]);
        }
        var constraintVerifier = ConstraintVerifier.build(new BanquetConstraintProvider(),
                ProductionSchedule.class, ProductionTask.class);
        var score = constraintVerifier.verifyThat().givenSolution(ft06)
                .settingAllShadowVariables().getScore();

        assertThat(score).isEqualTo(HardMediumSoftScore.ofSoft(-makespan));
        assertThat(ft06.getMakespan()).isEqualTo(makespan);
    }
}
