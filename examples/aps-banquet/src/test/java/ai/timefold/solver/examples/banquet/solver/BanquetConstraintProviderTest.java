package ai.timefold.solver.examples.banquet.solver;

import java.util.List;

import ai.timefold.solver.core.api.score.stream.test.ConstraintVerifier;
import ai.timefold.solver.examples.banquet.domain.BanquetSchedule;
import ai.timefold.solver.examples.banquet.domain.CookingTask;
import ai.timefold.solver.examples.banquet.domain.DependencyAnchor;
import ai.timefold.solver.examples.banquet.domain.KitchenResource;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ResourceCalendar;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

import org.junit.jupiter.api.Test;

class BanquetConstraintProviderTest {

    private final ConstraintVerifier<BanquetConstraintProvider, BanquetSchedule> constraintVerifier =
            ConstraintVerifier.build(new BanquetConstraintProvider(), BanquetSchedule.class, CookingTask.class);

    @Test
    void resourceConflictPenalizesOverlapMinutes() {
        var first = new CookingTask("A-fry", "凉菜拼盘", "炸排骨", KitchenResource.FRYER, 8, 0);
        var second = new CookingTask("B-fry", "糖醋里脊", "炸里脊", KitchenResource.FRYER, 8, 6);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.resourceConflict(factory))
                .given(first, second)
                .penalizesBy(2);
    }

    @Test
    void resourceConflictAllowsAdjacentTasks() {
        var first = new CookingTask("A-fry", "凉菜拼盘", "炸排骨", KitchenResource.FRYER, 8, 0);
        var second = new CookingTask("B-fry", "糖醋里脊", "炸里脊", KitchenResource.FRYER, 8, 8);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.resourceConflict(factory))
                .given(first, second)
                .penalizesBy(0);
    }

    @Test
    void resourceEligibilityPenalizesIneligibleMachine() {
        var task = new CookingTask("J1-O5", "作业 J1", "工序 5", KitchenResource.of("M2"), 34,
                List.of(KitchenResource.of("M2"), KitchenResource.of("M4")), 0);
        task.setResource(KitchenResource.of("M9"));

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.resourceEligibility(factory))
                .given(task)
                .penalizesBy(1);
    }

    @Test
    void resourceEligibilityAcceptsCandidateMachine() {
        var task = new CookingTask("J1-O5", "作业 J1", "工序 5", KitchenResource.of("M2"), 34,
                List.of(KitchenResource.of("M2"), KitchenResource.of("M4")), 0);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.resourceEligibility(factory))
                .given(task)
                .penalizesBy(0);
    }

    @Test
    void resourceConflictAllowsZeroDurationTasks() {
        var first = new CookingTask("J2-O10", "作业 J2", "工序 10", KitchenResource.of("M9"), 0, 5);
        var second = new CookingTask("J3-O10", "作业 J3", "工序 10", KitchenResource.of("M9"), 4, 3);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.resourceConflict(factory))
                .given(first, second)
                .penalizesBy(0);
    }

    @Test
    void taskTimingPenalizesExactDelayViolation() {
        var fry = new CookingTask("B-fry", "糖醋里脊", "炸里脊", KitchenResource.FRYER, 8, 0);
        var stir = new CookingTask("B-stir", "糖醋里脊", "炒里脊", KitchenResource.WOK, 5, 11);
        var dependency = new TaskDependency("B-fry-stir", "B-fry", DependencyAnchor.END,
                "B-stir", 2, 2);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.taskTiming(factory))
                .given(dependency, fry, stir)
                .penalizesBy(1);
    }

    @Test
    void taskTimingPenalizesMaximumDelayViolation() {
        var fry = new CookingTask("G-fry", "丸子汤", "炸丸子", KitchenResource.FRYER, 13, 10);
        var soup = new CookingTask("G-soup", "丸子汤", "做汤", KitchenResource.WOK, 10, 34);
        var dependency = new TaskDependency("G-fry-soup", "G-fry", DependencyAnchor.END,
                "G-soup", 0, 10);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.taskTiming(factory))
                .given(dependency, fry, soup)
                .penalizesBy(1);
    }

    @Test
    void taskTimingPenalizesMinimumDelayWithUnlimitedMaximum() {
        var peanuts = new CookingTask("A-peanut", "凉菜拼盘", "煮花生米", KitchenResource.WOK, 10, 23);
        var plate = new CookingTask("A-plate", "凉菜拼盘", "凉菜装盘", KitchenResource.PREPARATION, 5, 5);
        var dependency = new TaskDependency("A-peanut-plate", "A-peanut", DependencyAnchor.END,
                "A-plate", 15, Integer.MAX_VALUE);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.taskTiming(factory))
                .given(dependency, peanuts, plate)
                .penalizesBy(43);
    }

    @Test
    void taskTimingSupportsPredecessorStartAnchor() {
        var preparation = new CookingTask("G-prep", "丸子汤", "配菜", KitchenResource.PREPARATION, 8, 10);
        var fry = new CookingTask("G-fry", "丸子汤", "炸丸子", KitchenResource.FRYER, 13, 12);
        var dependency = new TaskDependency("G-prep-fry", "G-prep", DependencyAnchor.START,
                "G-fry", 2, Integer.MAX_VALUE);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.taskTiming(factory))
                .given(dependency, preparation, fry)
                .penalizesBy(0);
    }

    @Test
    void taskTimingRejectsEarlyStartAnchorViolation() {
        var preparation = new CookingTask("G-prep", "丸子汤", "配菜", KitchenResource.PREPARATION, 8, 10);
        var fry = new CookingTask("G-fry", "丸子汤", "炸丸子", KitchenResource.FRYER, 13, 11);
        var dependency = new TaskDependency("G-prep-fry", "G-prep", DependencyAnchor.START,
                "G-fry", 2, Integer.MAX_VALUE);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.taskTiming(factory))
                .given(dependency, preparation, fry)
                .penalizesBy(1);
    }

    @Test
    void makespanUsesLatestEndTime() {
        var first = new CookingTask("A-steam", "凉菜拼盘", "蒸腊肉", KitchenResource.STEAMER, 6, 0);
        var second = new CookingTask("E-prep", "清蒸河蟹", "配菜", KitchenResource.PREPARATION, 5, 10);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.makespan(factory))
                .given(first, second)
                .penalizesBy(15);
    }

    @Test
    void orderTardinessPenalizesWeightedLateCompletion() {
        var order = new ProductionOrder("ORDER-B", "糖醋里脊", 40, 2);
        var stir = new CookingTask("B-stir", "糖醋里脊", "炒里脊", KitchenResource.WOK, 5, 38);
        stir.setOrder(order);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.orderTardiness(factory))
                .given(stir)
                .penalizesBy(6);
    }

    @Test
    void orderTardinessIgnoresOnTimeCompletion() {
        var order = new ProductionOrder("ORDER-B", "糖醋里脊", 50, 2);
        var stir = new CookingTask("B-stir", "糖醋里脊", "炒里脊", KitchenResource.WOK, 5, 38);
        stir.setOrder(order);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.orderTardiness(factory))
                .given(stir)
                .penalizesBy(0);
    }

    @Test
    void orderTardinessUsesLatestTaskCompletionPerOrder() {
        var order = new ProductionOrder("ORDER-C", "西湖醋鱼", 30, 1);
        var fry = new CookingTask("C-fry", "西湖醋鱼", "煎鱼", KitchenResource.FRYER, 5, 10);
        var steam = new CookingTask("C-steam", "西湖醋鱼", "蒸鱼", KitchenResource.STEAMER, 10, 25);
        fry.setOrder(order);
        steam.setOrder(order);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.orderTardiness(factory))
                .given(fry, steam)
                .penalizesBy(5);
    }

    @Test
    void orderTardinessIgnoresTasksWithoutOrder() {
        var task = new CookingTask("J1-O1", "作业 J1", "工序 1", KitchenResource.of("M1"), 5, 40);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.orderTardiness(factory))
                .given(task)
                .penalizesBy(0);
    }

    @Test
    void windowFitPenalizesMinutesOutsideWorkingWindows() {
        var calendar = new ResourceCalendar(KitchenResource.FRYER, new int[][] { { 0, 480 }, { 600, 1080 } });
        var task = new CookingTask("A-fry", "凉菜拼盘", "炸排骨", KitchenResource.FRYER, 30, 470);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.windowFit(factory))
                .given(calendar, task)
                .penalizesBy(20);
    }

    @Test
    void windowFitAcceptsTaskInsideWorkingWindow() {
        var calendar = new ResourceCalendar(KitchenResource.FRYER, new int[][] { { 0, 480 }, { 600, 1080 } });
        var task = new CookingTask("A-fry", "凉菜拼盘", "炸排骨", KitchenResource.FRYER, 30, 600);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.windowFit(factory))
                .given(calendar, task)
                .penalizesBy(0);
    }

    @Test
    void windowFitAllowsTaskWithoutCalendar() {
        var task = new CookingTask("A-fry", "凉菜拼盘", "炸排骨", KitchenResource.FRYER, 30, 470);

        constraintVerifier.verifyThat((provider, factory) -> BanquetConstraintProvider.windowFit(factory))
                .given(task)
                .penalizesBy(0);
    }
}
