package ai.timefold.solver.examples.banquet.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.test.ConstraintVerifier;
import ai.timefold.solver.examples.banquet.construction.GifflerThompson;
import ai.timefold.solver.examples.banquet.construction.OrderEvaluator;
import ai.timefold.solver.examples.banquet.data.FjspData;
import ai.timefold.solver.examples.banquet.data.JobShopData;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.settings.ApplicationSettings;
import ai.timefold.solver.examples.banquet.solver.BanquetConstraintProvider;
import ai.timefold.solver.examples.banquet.testsupport.InstanceTestSupport;

import org.junit.jupiter.api.Test;

class CriticalPathTabuSearchTest {

    private static final Path JOB_SHOP_FILE = ApplicationSettings.jobShopFile();

    @Test
    void improvesAFeasibleFt06Schedule() throws Exception {
        var ft06 = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");
        var tasks = ft06.getTaskList();
        var taskCount = tasks.size();
        var durations = InstanceTestSupport.durations(ft06);
        var resources = InstanceTestSupport.resources(ft06);
        var resourceCount = InstanceTestSupport.resourceCount(resources);
        var edges = InstanceTestSupport.edges(ft06, durations);
        var chains = GifflerThompson.jobChains(ft06);
        var seedOrders = GifflerThompson.orders(chains, resourceCount, resources, durations,
                new Random(0L), GifflerThompson.Rule.MWKR);
        var seedStarts = OrderEvaluator.evaluate(seedOrders, taskCount, durations,
                ft06.getStartMinuteList().getLast(), edges.lowFrom(), edges.lowTo(), edges.lowOffset(),
                edges.upFrom(), edges.upTo(), edges.upCap());
        var seedMakespan = 0;
        for (var i = 0; i < taskCount; i++) {
            seedMakespan = Math.max(seedMakespan, seedStarts[i] + durations[i]);
        }

        var outcome = CriticalPathTabuSearch.search(seedOrders, taskCount, resourceCount, durations, resources,
                edges.lowFrom(), edges.lowTo(), edges.lowOffset(), 300, new Random(42L), () -> false, null);

        assertThat(outcome).isNotNull();
        assertThat(outcome.makespan()).isLessThanOrEqualTo(seedMakespan);
        var makespan = 0;
        for (var i = 0; i < taskCount; i++) {
            tasks.get(i).setStartMinute(outcome.starts()[i]);
            makespan = Math.max(makespan, outcome.starts()[i] + durations[i]);
        }
        assertThat(makespan).isEqualTo(outcome.makespan());
        var constraintVerifier = ConstraintVerifier.build(new BanquetConstraintProvider(),
                ProductionSchedule.class, ProductionTask.class);
        var score = constraintVerifier.verifyThat().givenSolution(ft06)
                .settingAllShadowVariables().getScore();
        assertThat(score).isEqualTo(HardMediumSoftScore.ofSoft(-makespan));
    }

    @Test
    void blockMovesCoverInternalSwapsAndBoundaryReinsertions() {
        // Block at positions 2..4 of an order with 6 positions.
        assertThat(toPairs(CriticalBlockAnalyzer.blockMoves(2, 4, 6)))
                .containsExactly("2-3", "4-3", "2-1", "2-0", "4-5");
        // Block of two positions at the start of the order.
        assertThat(toPairs(CriticalBlockAnalyzer.blockMoves(0, 1, 3)))
                .containsExactly("0-1", "1-2");
        // Block at the end of the order has no move after the block.
        assertThat(toPairs(CriticalBlockAnalyzer.blockMoves(2, 3, 4)))
                .containsExactly("2-3", "2-1", "2-0");
        // Block of two positions in the middle of the order.
        assertThat(toPairs(CriticalBlockAnalyzer.blockMoves(1, 2, 4)))
                .containsExactly("1-2", "1-0", "2-3");
        // The swap-only phase contains only the first and last swap of the block.
        assertThat(toPairs(CriticalBlockAnalyzer.blockMoves(2, 4, 6, false)))
                .containsExactly("2-3", "4-3");
        assertThat(toPairs(CriticalBlockAnalyzer.blockMoves(0, 1, 3, false)))
                .containsExactly("0-1");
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

    @Test
    void flexibleReassignmentCanGrowResourceOrdersBeyondInitialMaximum() throws Exception {
        var problem = FjspData.createSchedule(ApplicationSettings.fjspRoot(), "hurink/vdata/la04.txt");
        var tasks = problem.getTaskList();
        var taskCount = tasks.size();
        var resourceList = problem.getResourceList();
        var resourceIndex = new HashMap<ProductionResource, Integer>();
        for (var i = 0; i < resourceList.size(); i++) {
            resourceIndex.put(resourceList.get(i), i);
        }
        var resourceCount = resourceList.size();
        var durations = new int[taskCount];
        var resources = new int[taskCount];
        var candidateResources = new int[taskCount][];
        var candidateDurations = new int[taskCount][];
        for (var i = 0; i < taskCount; i++) {
            var task = tasks.get(i);
            durations[i] = task.getDurationMinutes();
            resources[i] = resourceIndex.get(task.getResource());
            candidateResources[i] = task.getCandidateResources().stream()
                    .mapToInt(resourceIndex::get).toArray();
            candidateDurations[i] = task.getCandidateDurations();
        }
        var workerRandom = new Random(0x9E3779B97F4A7C15L);
        var chains = GifflerThompson.jobChains(problem);
        var seedOrders = GifflerThompson.orders(chains, resourceCount, resources, durations,
                workerRandom, GifflerThompson.Rule.MWKR);
        var edges = InstanceTestSupport.edges(problem, durations);
        var followsDuration = new boolean[edges.lowFrom().size()];
        for (var i = 0; i < followsDuration.length; i++) {
            followsDuration[i] = true;
        }
        var zeroWeights = Collections.nCopies(edges.lowFrom().size(), 0);

        var outcome = CriticalPathTabuSearch.search(seedOrders, taskCount, resourceCount, durations, resources,
                candidateResources, candidateDurations, edges.lowFrom(), edges.lowTo(), zeroWeights,
                followsDuration, 15_000, workerRandom, () -> false, null);

        assertThat(outcome).isNotNull();
        assertThat(outcome.makespan()).isPositive();
    }

    @Test
    void tabuSearchPrioritizesHighWeightOrderWhenMakespanTies() {
        var durations = new int[] { 8, 8 };
        var resources = new int[] { 0, 0 };
        var candidateResources = new int[][] { { 0 }, { 0 } };
        var candidateDurations = new int[][] { { 8 }, { 8 } };
        var initialOrders = List.of(List.of(1, 0));

        var outcome = CriticalPathTabuSearch.search(initialOrders, 2, 1, durations, resources,
                candidateResources, candidateDurations, List.of(), List.of(), List.of(), new boolean[0],
                2000, new Random(0), () -> false, null, null, new int[] { 0, 1 }, new int[] { 10, 40 },
                new int[] { 5, 1 });

        assertThat(outcome).isNotNull();
        assertThat(outcome.objective().weightedTardiness()).isZero();
        assertThat(outcome.makespan()).isEqualTo(16);
    }
}
