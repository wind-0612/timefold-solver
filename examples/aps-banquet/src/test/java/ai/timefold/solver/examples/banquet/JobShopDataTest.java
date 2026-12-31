package ai.timefold.solver.examples.banquet;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;

import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.test.ConstraintVerifier;

import org.junit.jupiter.api.Test;

class JobShopDataTest {

    private static final Path JOB_SHOP_FILE =
            Path.of("D:/morewis/应用产品部/产品管理资料/研发/VPS/算例/jobshop1.txt");
    private static final Path FLOW_SHOP_FILE =
            Path.of("D:/morewis/应用产品部/产品管理资料/研发/VPS/算例/flowshop1.txt");

    @Test
    void parsesAll82Instances() throws Exception {
        var names = JobShopData.listInstances(JOB_SHOP_FILE);

        assertThat(names).hasSize(82);
        assertThat(names).contains("abz5", "abz9", "ft06", "ft10", "ft20",
                "la01", "la40", "orb01", "orb10", "swv01", "swv20", "yn1", "yn4");
    }

    @Test
    void ft06MapsMachinesAndJobPrecedence() throws Exception {
        var problem = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");

        assertThat(problem.getTaskList()).hasSize(36);
        assertThat(problem.getDependencyList()).hasSize(30);
        var resources = new HashSet<KitchenResource>();
        for (var task : problem.getTaskList()) {
            resources.add(task.getResource());
        }
        assertThat(resources).hasSize(6);
        assertThat(problem.getTaskList().getFirst().getResource()).isEqualTo(KitchenResource.of("M2"));
        assertThat(problem.getTaskList().getFirst().getDurationMinutes()).isEqualTo(1);
        assertThat(problem.getDependencyList().getFirst())
                .isEqualTo(new TaskDependency("J1-O2-after", "J1-O1", DependencyAnchor.END,
                        "J1-O2", 0, Integer.MAX_VALUE));
    }

    @Test
    void largeInstanceParses() throws Exception {
        var problem = JobShopData.createSchedule(JOB_SHOP_FILE, "la31");

        assertThat(problem.getTaskList()).hasSize(300);
        assertThat(problem.getDependencyList()).hasSize(270);
        assertThat(problem.getStartMinuteList().getLast()).isPositive();
    }

    @Test
    void ft06KnownOptimumSatisfiesAllConstraints() throws Exception {
        var problem = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");
        var optimumStarts = new HashMap<String, Integer>();
        var pairs = new String[][] {
                { "J1-O1", "5" }, { "J1-O2", "6" }, { "J1-O3", "16" }, { "J1-O4", "30" }, { "J1-O5", "42" }, { "J1-O6", "49" },
                { "J2-O1", "0" }, { "J2-O2", "8" }, { "J2-O3", "13" }, { "J2-O4", "28" }, { "J2-O5", "38" }, { "J2-O6", "48" },
                { "J3-O1", "0" }, { "J3-O2", "5" }, { "J3-O3", "9" }, { "J3-O4", "18" }, { "J3-O5", "27" }, { "J3-O6", "42" },
                { "J4-O1", "8" }, { "J4-O2", "13" }, { "J4-O3", "22" }, { "J4-O4", "27" }, { "J4-O5", "30" }, { "J4-O6", "45" },
                { "J5-O1", "13" }, { "J5-O2", "22" }, { "J5-O3", "25" }, { "J5-O4", "38" }, { "J5-O5", "48" },
                { "J5-O6", "52" },
                { "J6-O1", "13" }, { "J6-O2", "16" }, { "J6-O3", "19" }, { "J6-O4", "28" }, { "J6-O5", "38" }, { "J6-O6", "42" }
        };
        for (var pair : pairs) {
            optimumStarts.put(pair[0], Integer.valueOf(pair[1]));
        }
        for (var task : problem.getTaskList()) {
            task.setStartMinute(optimumStarts.get(task.getId()));
        }

        var constraintVerifier = ConstraintVerifier.build(new BanquetConstraintProvider(),
                BanquetSchedule.class, CookingTask.class);
        var score = constraintVerifier.verifyThat().givenSolution(problem)
                .settingAllShadowVariables().getScore();

        assertThat(score).isEqualTo(HardSoftScore.ofSoft(-55));
        assertThat(problem.getMakespan()).isEqualTo(55);
    }

    @Test
    void hellerInstancesParseWithZeroDurations() throws Exception {
        var hel2 = JobShopData.createSchedule(FLOW_SHOP_FILE, "hel2");
        var hel1 = JobShopData.createSchedule(FLOW_SHOP_FILE, "hel1");

        assertThat(hel2.getTaskList()).hasSize(200);
        assertThat(hel2.getTaskList()).filteredOn(task -> task.getDurationMinutes() == 0).hasSize(4);
        assertThat(hel1.getTaskList()).hasSize(1000);
        assertThat(hel1.getTaskList()).filteredOn(task -> task.getDurationMinutes() == 0).hasSize(32);
    }

    @Test
    void hel2SolvesFeasiblyWithZeroDurationTasks() throws Exception {
        var problem = JobShopData.createSchedule(FLOW_SHOP_FILE, "hel2");

        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(2));

        assertThat(solution.getScore().hardScore()).isZero();
        assertThat(solution.getMakespan()).isEqualTo(-solution.getScore().softScore());
        assertThat(solution.getTaskList()).hasSize(200);
    }

    @Test
    void ft06SolvesFeasibly() throws Exception {
        var problem = JobShopData.createSchedule(JOB_SHOP_FILE, "ft06");

        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(2));

        // The known optimum of ft06 is 55.
        assertThat(solution.getScore()).isEqualTo(HardSoftScore.ofSoft(-55));
        assertThat(solution.getMakespan()).isEqualTo(55);
        assertThat(solution.getTaskList()).hasSize(36);
    }
}
