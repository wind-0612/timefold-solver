package ai.timefold.solver.examples.banquet.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.StartTimes;
import ai.timefold.solver.examples.banquet.domain.DependencyAnchor;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

/** Built-in banquet recipe data sets for the base plan and the rush-order plan. */
public final class BanquetData {

    private static final int UNLIMITED_DELAY = Integer.MAX_VALUE;
    private static final int MAX_START_MINUTE = 120;

    private BanquetData() {
    }

    /** @return the planning problem with the six base dishes. */
    public static ProductionSchedule createBaseSchedule() {
        return createSchedule(false);
    }

    /** @return the planning problem with the six base dishes and the rush-order soup. */
    public static ProductionSchedule createRushOrderSchedule() {
        return createSchedule(true);
    }

    private static ProductionSchedule createSchedule(boolean includeRushOrder) {
        var taskList = new ArrayList<ProductionTask>();
        var dependencyList = new ArrayList<TaskDependency>();

        addTask(taskList, "A-steam", "凉菜拼盘", "蒸腊肉", ProductionResource.STEAMER, 6);
        addTask(taskList, "A-fry", "凉菜拼盘", "炸排骨", ProductionResource.FRYER, 8);
        addTask(taskList, "A-peanut", "凉菜拼盘", "煮花生米", ProductionResource.WOK, 10);
        addTask(taskList, "A-plate", "凉菜拼盘", "凉菜装盘", ProductionResource.PREPARATION, 5);
        addDependency(dependencyList, "A-steam-plate", "A-steam", DependencyAnchor.END, "A-plate", 10,
                UNLIMITED_DELAY);
        addDependency(dependencyList, "A-fry-plate", "A-fry", DependencyAnchor.END, "A-plate", 5, UNLIMITED_DELAY);
        addDependency(dependencyList, "A-peanut-plate", "A-peanut", DependencyAnchor.END, "A-plate", 15,
                UNLIMITED_DELAY);

        addTask(taskList, "B-prep", "糖醋里脊", "配菜", ProductionResource.PREPARATION, 5);
        addTask(taskList, "B-fry", "糖醋里脊", "炸里脊", ProductionResource.FRYER, 8);
        addTask(taskList, "B-stir", "糖醋里脊", "炒里脊", ProductionResource.WOK, 5);
        addDependency(dependencyList, "B-prep-fry", "B-prep", DependencyAnchor.END, "B-fry", 0, UNLIMITED_DELAY);
        addDependency(dependencyList, "B-fry-stir", "B-fry", DependencyAnchor.END, "B-stir", 2, 2);

        addTask(taskList, "C-prep", "西湖醋鱼", "配菜", ProductionResource.PREPARATION, 7);
        addTask(taskList, "C-fry", "西湖醋鱼", "煎鱼", ProductionResource.FRYER, 5);
        addTask(taskList, "C-steam", "西湖醋鱼", "蒸鱼", ProductionResource.STEAMER, 10);
        addDependency(dependencyList, "C-prep-fry", "C-prep", DependencyAnchor.END, "C-fry", 0, UNLIMITED_DELAY);
        addDependency(dependencyList, "C-fry-steam", "C-fry", DependencyAnchor.END, "C-steam", 0, UNLIMITED_DELAY);

        addTask(taskList, "D-prep", "宫保鸡丁", "配菜", ProductionResource.PREPARATION, 10);
        addTask(taskList, "D-fry", "宫保鸡丁", "炸鸡丁", ProductionResource.FRYER, 5);
        addTask(taskList, "D-stir", "宫保鸡丁", "炒鸡丁", ProductionResource.WOK, 12);
        addDependency(dependencyList, "D-prep-fry", "D-prep", DependencyAnchor.END, "D-fry", 0, UNLIMITED_DELAY);
        addDependency(dependencyList, "D-fry-stir", "D-fry", DependencyAnchor.END, "D-stir", 0, UNLIMITED_DELAY);

        addTask(taskList, "E-steam", "清蒸河蟹", "蒸螃蟹", ProductionResource.STEAMER, 15);
        addTask(taskList, "E-prep", "清蒸河蟹", "配菜", ProductionResource.PREPARATION, 5);
        addDependency(dependencyList, "E-steam-prep", "E-steam", DependencyAnchor.END, "E-prep", 0, UNLIMITED_DELAY);

        addTask(taskList, "F-prep", "锅巴肉片", "配菜", ProductionResource.PREPARATION, 5);
        addTask(taskList, "F-steam", "锅巴肉片", "蒸锅巴", ProductionResource.STEAMER, 8);
        addTask(taskList, "F-fry", "锅巴肉片", "炸肉", ProductionResource.FRYER, 5);
        addTask(taskList, "F-stir", "锅巴肉片", "炒菜", ProductionResource.WOK, 8);
        addDependency(dependencyList, "F-prep-steam", "F-prep", DependencyAnchor.END, "F-steam", 0, UNLIMITED_DELAY);
        addDependency(dependencyList, "F-prep-fry", "F-prep", DependencyAnchor.END, "F-fry", 0, UNLIMITED_DELAY);
        addDependency(dependencyList, "F-steam-fry", "F-steam", DependencyAnchor.END, "F-fry", 0, UNLIMITED_DELAY);
        addDependency(dependencyList, "F-fry-stir", "F-fry", DependencyAnchor.END, "F-stir", 0, 0);

        if (includeRushOrder) {
            addTask(taskList, "G-prep", "丸子汤", "配菜", ProductionResource.PREPARATION, 8);
            addTask(taskList, "G-fry", "丸子汤", "炸丸子", ProductionResource.FRYER, 13);
            addTask(taskList, "G-soup", "丸子汤", "煮丸子", ProductionResource.WOK, 10);
            addDependency(dependencyList, "G-prep-fry", "G-prep", DependencyAnchor.START, "G-fry", 2,
                    UNLIMITED_DELAY);
            addDependency(dependencyList, "G-fry-soup", "G-fry", DependencyAnchor.END, "G-soup", 0, 10);
        }

        attachOrders(taskList);
        return new ProductionSchedule(taskList, dependencyList, StartTimes.upTo(MAX_START_MINUTE));
    }

    /**
     * Every dish gets an order with a loose deadline of the full planning horizon,
     * so the delivery report shows one line per dish without changing the makespan outcome.
     *
     * @param taskList the task list to attach orders to
     */
    private static void attachOrders(List<ProductionTask> taskList) {
        var orderByItemName = new HashMap<String, ProductionOrder>();
        for (var task : taskList) {
            var itemName = task.getItemName();
            var order = orderByItemName.computeIfAbsent(itemName,
                    name -> new ProductionOrder("ORDER-" + name, name, MAX_START_MINUTE, 1));
            task.setOrder(order);
        }
    }

    private static void addTask(List<ProductionTask> taskList, String id, String itemName, String operationName,
            ProductionResource resource, int durationMinutes) {
        taskList.add(new ProductionTask(id, itemName, operationName, resource, durationMinutes));
    }

    private static void addDependency(List<TaskDependency> dependencyList, String id, String predecessorId,
            DependencyAnchor predecessorAnchor, String successorId, int minimumDelay, int maximumDelay) {
        dependencyList.add(new TaskDependency(id, predecessorId, predecessorAnchor, successorId, minimumDelay,
                maximumDelay));
    }
}
