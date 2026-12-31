package ai.timefold.solver.examples.banquet;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.test.ConstraintVerifier;

import org.junit.jupiter.api.Test;

class CriticalPathTabuSearchTest {

    private static final Path JOB_SHOP_FILE =
            Path.of("D:/morewis/应用产品部/产品管理资料/研发/VPS/算例/jobshop1.txt");

    @Test
    void improvesAFeasibleFt06Schedule() throws Exception {
        var ft06 = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");
        var tasks = ft06.getTaskList();
        var taskCount = tasks.size();
        var durations = new int[taskCount];
        var resources = new int[taskCount];
        var resourceById = new HashMap<KitchenResource, Integer>();
        var indexById = new HashMap<String, Integer>();
        for (var i = 0; i < taskCount; i++) {
            durations[i] = tasks.get(i).getDurationMinutes();
            resources[i] = resourceById.computeIfAbsent(tasks.get(i).getResource(), ignored -> resourceById.size());
            indexById.put(tasks.get(i).getId(), i);
        }
        var lowFrom = new ArrayList<Integer>();
        var lowTo = new ArrayList<Integer>();
        var lowOffset = new ArrayList<Integer>();
        for (var dependency : ft06.getDependencyList()) {
            var from = indexById.get(dependency.predecessorId());
            lowFrom.add(from);
            lowTo.add(indexById.get(dependency.successorId()));
            lowOffset.add(durations[from]);
        }
        var chains = GifflerThompson.jobChains(ft06);
        var seedOrders = GifflerThompson.orders(chains, resourceById.size(), resources, durations,
                new Random(0L), GifflerThompson.Rule.MWKR);
        var seedStarts = BanquetConstructionCommand.evaluate(seedOrders, taskCount, durations,
                ft06.getStartMinuteList().getLast(), lowFrom, lowTo, lowOffset, List.of(), List.of(), List.of());
        var seedMakespan = 0;
        for (var i = 0; i < taskCount; i++) {
            seedMakespan = Math.max(seedMakespan, seedStarts[i] + durations[i]);
        }

        var outcome = CriticalPathTabuSearch.search(seedOrders, taskCount, resourceById.size(), durations, resources,
                lowFrom, lowTo, lowOffset, 300, new Random(42L), () -> false, null);

        assertThat(outcome).isNotNull();
        assertThat(outcome.makespan()).isLessThanOrEqualTo(seedMakespan);
        var makespan = 0;
        for (var i = 0; i < taskCount; i++) {
            tasks.get(i).setStartMinute(outcome.starts()[i]);
            makespan = Math.max(makespan, outcome.starts()[i] + durations[i]);
        }
        assertThat(makespan).isEqualTo(outcome.makespan());
        var constraintVerifier = ConstraintVerifier.build(new BanquetConstraintProvider(),
                BanquetSchedule.class, CookingTask.class);
        var score = constraintVerifier.verifyThat().givenSolution(ft06)
                .settingAllShadowVariables().getScore();
        assertThat(score).isEqualTo(HardSoftScore.ofSoft(-makespan));
    }

    @Test
    void blockMovesCoverInternalSwapsAndBoundaryReinsertions() {
        // Block at positions 2..4 of an order with 6 positions.
        assertThat(toPairs(CriticalPathTabuSearch.blockMoves(2, 4, 6)))
                .containsExactly("2-3", "4-3", "2-1", "2-0", "4-5");
        // Block of two positions at the start of the order.
        assertThat(toPairs(CriticalPathTabuSearch.blockMoves(0, 1, 3)))
                .containsExactly("0-1", "1-2");
        // Block at the end of the order has no move after the block.
        assertThat(toPairs(CriticalPathTabuSearch.blockMoves(2, 3, 4)))
                .containsExactly("2-3", "2-1", "2-0");
        // Block of two positions in the middle of the order.
        assertThat(toPairs(CriticalPathTabuSearch.blockMoves(1, 2, 4)))
                .containsExactly("1-2", "1-0", "2-3");
        // The swap-only phase excludes reinsertions across more than one position.
        assertThat(toPairs(CriticalPathTabuSearch.blockMoves(2, 4, 6, false)))
                .containsExactly("2-3", "4-3", "2-1", "4-5");
        assertThat(toPairs(CriticalPathTabuSearch.blockMoves(0, 1, 3, false)))
                .containsExactly("0-1", "1-2");
    }

    private static List<String> toPairs(List<int[]> moves) {
        return moves.stream().map(move -> move[0] + "-" + move[1]).toList();
    }

    @Test
    void reassignsTaskToAlternativeMachine() {
        // Two independent tasks compete for machine 0; moving one task to machine 1 halves the makespan.
        var durations = new int[] { 10, 10 };
        var resources = new int[] { 0, 0 };
        var candidateResources = new int[][] { { 0, 1 }, { 0, 1 } };
        var candidateDurations = new int[][] { { 10, 10 }, { 10, 10 } };
        var orders = new ArrayList<List<Integer>>();
        orders.add(new ArrayList<>(List.of(0, 1)));
        orders.add(new ArrayList<>());

        var outcome = CriticalPathTabuSearch.search(orders, 2, 2, durations, resources, candidateResources,
                candidateDurations, List.of(), List.of(), List.of(), 200, new Random(42L), () -> false, null);

        assertThat(outcome).isNotNull();
        assertThat(outcome.makespan()).isEqualTo(10);
        assertThat(outcome.resources()[0] + outcome.resources()[1]).isEqualTo(1);
    }

    @Test
    void reassignmentUsesMachineDependentDuration() {
        // Task 0 runs 10 minutes on machine 0 and 2 minutes on machine 1; task 1 needs 3 minutes on machine 0.
        var durations = new int[] { 10, 3 };
        var resources = new int[] { 0, 0 };
        var candidateResources = new int[][] { { 0, 1 }, { 0 } };
        var candidateDurations = new int[][] { { 10, 2 }, { 3 } };
        var orders = new ArrayList<List<Integer>>();
        orders.add(new ArrayList<>(List.of(0, 1)));
        orders.add(new ArrayList<>());

        var outcome = CriticalPathTabuSearch.search(orders, 2, 2, durations, resources, candidateResources,
                candidateDurations, List.of(), List.of(), List.of(), 200, new Random(42L), () -> false, null);

        assertThat(outcome).isNotNull();
        assertThat(outcome.makespan()).isEqualTo(3);
        assertThat(outcome.resources()).containsExactly(1, 0);
    }

    @Test
    void keepsFixedRoutingWithoutCandidateMachines() {
        var durations = new int[] { 10, 10 };
        var resources = new int[] { 0, 0 };
        var orders = new ArrayList<List<Integer>>();
        orders.add(new ArrayList<>(List.of(0, 1)));
        orders.add(new ArrayList<>());

        var outcome = CriticalPathTabuSearch.search(orders, 2, 2, durations, resources,
                List.of(), List.of(), List.of(), 200, new Random(42L), () -> false, null);

        assertThat(outcome).isNotNull();
        assertThat(outcome.makespan()).isEqualTo(20);
        assertThat(outcome.resources()).containsExactly(0, 0);
    }

    @Test
    void returnsNullForAnInfeasibleStartOrder() {
        // Job A: A1 -> A2, job B: B1 -> B2. Both orders make a cycle.
        var durations = new int[] { 2, 2, 2, 2 };
        var resources = new int[] { 0, 1, 1, 0 };
        var orders = new ArrayList<List<Integer>>();
        orders.add(new ArrayList<>(List.of(3, 0)));
        orders.add(new ArrayList<>(List.of(1, 2)));
        var depFrom = List.of(0, 2);
        var depTo = List.of(1, 3);
        var depWeight = List.of(2, 2);

        var outcome = CriticalPathTabuSearch.search(orders, 4, 2, durations, resources,
                depFrom, depTo, depWeight, 10, new Random(42L), () -> false, null);

        assertThat(outcome).isNull();
    }
}
