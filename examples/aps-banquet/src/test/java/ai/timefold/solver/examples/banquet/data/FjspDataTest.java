package ai.timefold.solver.examples.banquet.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;

import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.settings.ApplicationSettings;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

import org.junit.jupiter.api.Test;

class FjspDataTest {

    private static final Path FJSP_ROOT = ApplicationSettings.fjspRoot();

    @Test
    void listsAll336Instances() throws Exception {
        var names = FjspData.listInstances(FJSP_ROOT);

        assertThat(names).hasSize(336);
        assertThat(names).contains("barnes/mt10c1.txt", "hurink/edata/la01.txt", "hurink/rdata/la01.txt",
                "hurink/vdata/orb7.txt", "brandimarte/mk01.txt");
    }

    @Test
    void parsesHurinkInstanceWithCandidateMachines() throws Exception {
        var problem = FjspData.createSchedule(FJSP_ROOT, "hurink/edata/la01.txt");
        var tasksById = new HashMap<String, ProductionTask>();
        for (var task : problem.getTaskList()) {
            tasksById.put(task.getId(), task);
        }

        assertThat(problem.getTaskList()).hasSize(50);
        assertThat(problem.getDependencyList()).hasSize(40);
        var fixed = tasksById.get("J1-O1");
        assertThat(fixed.getCandidateResources()).containsExactly(ProductionResource.of("M1"));
        assertThat(fixed.getResource()).isEqualTo(ProductionResource.of("M1"));
        assertThat(fixed.getDurationMinutes()).isEqualTo(21);
        var flexible = tasksById.get("J1-O5");
        assertThat(flexible.getCandidateResources()).containsExactly(ProductionResource.of("M2"),
                ProductionResource.of("M4"));
        assertThat(flexible.getDurationMinutes()).isEqualTo(34);
        assertThat(flexible.getCandidateResources()).contains(flexible.getResource());
    }

    @Test
    void parsesAllInstances() throws Exception {
        var names = FjspData.listInstances(FJSP_ROOT);

        assertThat(names).hasSize(336);
        assertThat(names).anyMatch(name -> name.startsWith("behnke/"));
        assertThat(names).anyMatch(name -> name.startsWith("brandimarte/"));
        assertThat(names).anyMatch(name -> name.startsWith("dauzere/"));
        assertThat(names).anyMatch(name -> name.startsWith("fattahi/"));
        assertThat(names).anyMatch(name -> name.startsWith("kacem/"));
        for (var name : names) {
            var problem = FjspData.createSchedule(FJSP_ROOT, name);
            assertThat(problem.getTaskList()).as(name).isNotEmpty();
            for (var task : problem.getTaskList()) {
                assertThat(task.getCandidateResources()).as(name + " " + task.getId()).contains(task.getResource());
                assertThat(task.getCandidateDurations()).as(name + " " + task.getId())
                        .hasSize(task.getCandidateResources().size());
            }
        }
    }

    @Test
    void parsesZeroDurationOperation() throws Exception {
        var problem = FjspData.createSchedule(FJSP_ROOT, "hurink/vdata/orb7.txt");
        var zeroTask = problem.getTaskList().stream()
                .filter(task -> task.getId().equals("J10-O10"))
                .findFirst()
                .orElseThrow();

        assertThat(zeroTask.getDurationMinutes()).isZero();
        assertThat(zeroTask.getCandidateResources()).hasSize(6);
    }

    @Test
    void parsesVariableProcessingTimesAndDurations() throws Exception {
        var problem = FjspData.createSchedule(FJSP_ROOT, "brandimarte/mk01.txt");
        var tasksById = new HashMap<String, ProductionTask>();
        for (var task : problem.getTaskList()) {
            tasksById.put(task.getId(), task);
        }

        assertThat(problem.getTaskList()).hasSize(55);
        var first = tasksById.get("J1-O1");
        assertThat(first.getCandidateResources()).containsExactly(ProductionResource.of("M0"), ProductionResource.of("M2"));
        assertThat(first.getCandidateDurations()).containsExactly(5, 4);
    }

    @Test
    void solvesVariableProcessingTimeInstancesFeasibly() throws Exception {
        for (var name : List.of("brandimarte/mk01.txt", "fattahi/mfjs01.txt", "kacem/k1.txt")) {
            var problem = FjspData.createSchedule(FJSP_ROOT, name);

            var solution = BanquetSolver.solve(problem, Duration.ofSeconds(2));

            assertThat(solution.getScore().hardScore()).as(name).isZero();
            assertThat(solution.getMakespan()).as(name).isEqualTo(-solution.getScore().softScore());
            for (var task : solution.getTaskList()) {
                assertThat(task.getCandidateResources()).as(name + " " + task.getId()).contains(task.getResource());
                var candidateIndex = task.getCandidateResources().indexOf(task.getResource());
                assertThat(task.getDurationMinutes()).as(name + " " + task.getId())
                        .isEqualTo(task.getCandidateDurations()[candidateIndex]);
            }
        }
    }

    @Test
    void solvesBarnesAndHurinkFeasibly() throws Exception {
        for (var name : List.of("hurink/edata/la01.txt", "hurink/vdata/orb7.txt", "barnes/mt10c1.txt")) {
            var problem = FjspData.createSchedule(FJSP_ROOT, name);

            var solution = BanquetSolver.solve(problem, Duration.ofSeconds(2));

            assertThat(solution.getScore().hardScore()).as(name).isZero();
            assertThat(solution.getMakespan()).as(name).isEqualTo(-solution.getScore().softScore());
            for (var task : solution.getTaskList()) {
                assertThat(task.getCandidateResources()).as(name + " " + task.getId()).contains(task.getResource());
            }
        }
    }
}
