package ai.timefold.solver.examples.banquet;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.test.ConstraintVerifier;

import org.junit.jupiter.api.Test;

class GifflerThompsonTest {

    private static final Path JOB_SHOP_FILE =
            Path.of("D:/morewis/应用产品部/产品管理资料/研发/VPS/算例/jobshop1.txt");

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
        var durations = durations(ft06);
        var resources = resources(ft06);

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
        var durations = durations(ft06);
        var resources = resources(ft06);
        var orders = GifflerThompson.orders(chains, resources.length, resources, durations,
                new Random(0L), GifflerThompson.Rule.MWKR);
        var edges = edges(ft06, resources, durations);

        var starts = BanquetConstructionCommand.evaluate(orders, ft06.getTaskList().size(), durations,
                ft06.getStartMinuteList().getLast(), edges.lowFrom, edges.lowTo, edges.lowOffset,
                edges.upFrom, edges.upTo, edges.upCap);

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
                BanquetSchedule.class, CookingTask.class);
        var score = constraintVerifier.verifyThat().givenSolution(ft06)
                .settingAllShadowVariables().getScore();

        assertThat(score).isEqualTo(HardSoftScore.ofSoft(-makespan));
        assertThat(ft06.getMakespan()).isEqualTo(makespan);
    }

    private static int[] durations(BanquetSchedule solution) {
        var tasks = solution.getTaskList();
        var durations = new int[tasks.size()];
        for (var i = 0; i < tasks.size(); i++) {
            durations[i] = tasks.get(i).getDurationMinutes();
        }
        return durations;
    }

    private static int[] resources(BanquetSchedule solution) {
        var tasks = solution.getTaskList();
        var resourceById = new HashMap<KitchenResource, Integer>();
        var resources = new int[tasks.size()];
        for (var i = 0; i < tasks.size(); i++) {
            resources[i] = resourceById.computeIfAbsent(tasks.get(i).getResource(), ignored -> resourceById.size());
        }
        return resources;
    }

    private static Edges edges(BanquetSchedule solution, int[] resources, int[] durations) {
        var tasks = solution.getTaskList();
        var indexById = new HashMap<String, Integer>();
        for (var i = 0; i < tasks.size(); i++) {
            indexById.put(tasks.get(i).getId(), i);
        }
        var edges = new Edges();
        for (var dependency : solution.getDependencyList()) {
            var from = indexById.get(dependency.predecessorId());
            var to = indexById.get(dependency.successorId());
            var anchorOffset = dependency.predecessorAnchor() == DependencyAnchor.END ? durations[from] : 0;
            edges.lowFrom.add(from);
            edges.lowTo.add(to);
            edges.lowOffset.add(anchorOffset + dependency.minimumDelay());
            if (dependency.maximumDelay() != Integer.MAX_VALUE) {
                edges.upFrom.add(from);
                edges.upTo.add(to);
                edges.upCap.add(anchorOffset + dependency.maximumDelay());
            }
        }
        return edges;
    }

    private static final class Edges {
        final List<Integer> lowFrom = new ArrayList<>();
        final List<Integer> lowTo = new ArrayList<>();
        final List<Integer> lowOffset = new ArrayList<>();
        final List<Integer> upFrom = new ArrayList<>();
        final List<Integer> upTo = new ArrayList<>();
        final List<Integer> upCap = new ArrayList<>();
    }
}
