package ai.timefold.solver.examples.banquet.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.examples.banquet.data.BanquetData;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

import org.junit.jupiter.api.Test;

class ProductionScheduleTest {

    @Test
    void baseScheduleReachesOptimalMakespan() {
        var solution = BanquetSolver.solve(BanquetData.createBaseSchedule(), Duration.ofSeconds(2));

        assertThat(solution.getScore()).isEqualTo(HardMediumSoftScore.ofSoft(-43));
        assertThat(solution.getMakespan()).isEqualTo(43);
        assertThat(solution.getTaskList()).hasSize(19);
    }

    @Test
    void rushOrderReachesOptimalMakespan() {
        var solution = BanquetSolver.solve(BanquetData.createRushOrderSchedule(), Duration.ofSeconds(2));

        assertThat(solution.getScore()).isEqualTo(HardMediumSoftScore.ofSoft(-53));
        assertThat(solution.getMakespan()).isEqualTo(53);
        assertThat(solution.getTaskList()).hasSize(22);
    }

    @Test
    void dataMatchesRecipeTable() {
        var schedule = BanquetData.createRushOrderSchedule();
        var durationById = new HashMap<String, Integer>();
        var resourceById = new HashMap<String, ProductionResource>();
        for (var task : schedule.getTaskList()) {
            durationById.put(task.getId(), task.getDurationMinutes());
            resourceById.put(task.getId(), task.getResource());
        }
        assertThat(durationById)
                .containsEntry("A-steam", 6)
                .containsEntry("A-fry", 8)
                .containsEntry("A-peanut", 10)
                .containsEntry("A-plate", 5)
                .containsEntry("B-prep", 5)
                .containsEntry("B-fry", 8)
                .containsEntry("B-stir", 5)
                .containsEntry("C-prep", 7)
                .containsEntry("C-fry", 5)
                .containsEntry("C-steam", 10)
                .containsEntry("D-prep", 10)
                .containsEntry("D-fry", 5)
                .containsEntry("D-stir", 12)
                .containsEntry("E-steam", 15)
                .containsEntry("E-prep", 5)
                .containsEntry("F-prep", 5)
                .containsEntry("F-steam", 8)
                .containsEntry("F-fry", 5)
                .containsEntry("F-stir", 8)
                .containsEntry("G-prep", 8)
                .containsEntry("G-fry", 13)
                .containsEntry("G-soup", 10);
        assertThat(resourceById)
                .containsEntry("C-prep", ProductionResource.PREPARATION)
                .containsEntry("C-fry", ProductionResource.FRYER)
                .containsEntry("C-steam", ProductionResource.STEAMER)
                .containsEntry("F-steam", ProductionResource.STEAMER)
                .containsEntry("F-fry", ProductionResource.FRYER)
                .containsEntry("F-stir", ProductionResource.WOK);

        var dependencyById = new HashMap<String, TaskDependency>();
        for (var dependency : schedule.getDependencyList()) {
            dependencyById.put(dependency.id(), dependency);
        }
        assertThat(dependencyById).containsKeys(
                "A-steam-plate", "A-fry-plate", "A-peanut-plate",
                "B-prep-fry", "B-fry-stir",
                "C-prep-fry", "C-fry-steam",
                "D-prep-fry", "D-fry-stir",
                "E-steam-prep",
                "F-prep-steam", "F-prep-fry", "F-steam-fry", "F-fry-stir",
                "G-prep-fry", "G-fry-soup");
        assertThat(dependencyById.get("F-steam-fry"))
                .isEqualTo(new TaskDependency("F-steam-fry", "F-steam", DependencyAnchor.END, "F-fry", 0,
                        Integer.MAX_VALUE));
        assertThat(dependencyById.get("G-prep-fry"))
                .isEqualTo(new TaskDependency("G-prep-fry", "G-prep", DependencyAnchor.START, "G-fry", 2,
                        Integer.MAX_VALUE));
        assertThat(dependencyById.get("G-fry-soup"))
                .isEqualTo(new TaskDependency("G-fry-soup", "G-fry", DependencyAnchor.END, "G-soup", 0, 10));
    }

    @Test
    void dataReferencesOnlyExistingTasks() {
        assertDataReferences(BanquetData.createBaseSchedule());
        assertDataReferences(BanquetData.createRushOrderSchedule());
    }

    private static void assertDataReferences(ProductionSchedule schedule) {
        var taskIdSet = new HashSet<String>();
        for (var task : schedule.getTaskList()) {
            assertThat(taskIdSet.add(task.getId())).as("duplicate task id %s", task.getId()).isTrue();
        }
        for (var dependency : schedule.getDependencyList()) {
            assertThat(taskIdSet).contains(dependency.predecessorId(), dependency.successorId());
            assertThat(dependency.minimumDelay()).isNotNegative();
            assertThat(dependency.maximumDelay()).isGreaterThanOrEqualTo(dependency.minimumDelay());
        }
    }
}
