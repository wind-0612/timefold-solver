package ai.timefold.solver.examples.banquet.domain;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.TreeSet;

import ai.timefold.solver.core.api.domain.solution.PlanningEntityCollectionProperty;
import ai.timefold.solver.core.api.domain.solution.PlanningScore;
import ai.timefold.solver.core.api.domain.solution.PlanningSolution;
import ai.timefold.solver.core.api.domain.solution.ProblemFactCollectionProperty;
import ai.timefold.solver.core.api.domain.valuerange.ValueRangeProvider;
import ai.timefold.solver.core.api.score.HardMediumSoftScore;

/** A finite-capacity production schedule for the APS model. */
@PlanningSolution
public final class ProductionSchedule {

    @PlanningEntityCollectionProperty
    private List<ProductionTask> taskList;

    @ProblemFactCollectionProperty
    private List<TaskDependency> dependencyList;

    @ProblemFactCollectionProperty
    private List<ResourceCalendar> calendarList;

    @ValueRangeProvider(id = "startMinuteRange")
    @ProblemFactCollectionProperty
    private List<Integer> startMinuteList;

    @PlanningScore
    private HardMediumSoftScore score;

    /** Required for planning cloning. */
    public ProductionSchedule() {
    }

    /**
     * @param taskList the planning tasks
     * @param dependencyList the timing dependencies between tasks
     * @param startMinuteList the candidate start minutes
     */
    public ProductionSchedule(List<ProductionTask> taskList, List<TaskDependency> dependencyList,
            List<Integer> startMinuteList) {
        this(taskList, dependencyList, startMinuteList, List.of());
    }

    /**
     * @param taskList the planning tasks
     * @param dependencyList the timing dependencies between tasks
     * @param startMinuteList the candidate start minutes
     * @param calendarList the working windows per resource, or empty for a 24x7 calendar
     */
    public ProductionSchedule(List<ProductionTask> taskList, List<TaskDependency> dependencyList,
            List<Integer> startMinuteList, List<ResourceCalendar> calendarList) {
        this.taskList = taskList;
        this.dependencyList = dependencyList;
        this.calendarList = calendarList == null ? List.of() : List.copyOf(calendarList);
        this.startMinuteList = withCalendarStarts(startMinuteList, this.calendarList);
    }

    private static List<Integer> withCalendarStarts(List<Integer> base, List<ResourceCalendar> calendars) {
        if (calendars.isEmpty()) {
            return base;
        }
        var starts = new TreeSet<Integer>(base);
        for (var calendar : calendars) {
            for (var window : calendar.windows()) {
                starts.add(window[0]);
            }
        }
        return List.copyOf(starts);
    }

    /** @return the planning tasks. */
    public List<ProductionTask> getTaskList() {
        return taskList;
    }

    /** @return the timing dependencies between tasks. */
    public List<TaskDependency> getDependencyList() {
        return dependencyList;
    }

    /** @return the working windows per resource, or an empty list when all resources run 24x7. */
    public List<ResourceCalendar> getCalendarList() {
        return calendarList == null ? List.of() : calendarList;
    }

    /** @return the candidate start minutes. */
    public List<Integer> getStartMinuteList() {
        return startMinuteList;
    }

    /** @return the resources that the tasks can use. */
    @ValueRangeProvider(id = "resourceRange")
    public List<ProductionResource> getResourceList() {
        var resources = new LinkedHashSet<ProductionResource>();
        for (var task : taskList) {
            resources.addAll(task.getCandidateResources());
        }
        return List.copyOf(resources);
    }

    /** @return the planning score. */
    public HardMediumSoftScore getScore() {
        return score;
    }

    /** @param score the new planning score. */
    public void setScore(HardMediumSoftScore score) {
        this.score = score;
    }

    /** @return the latest end minute of all assigned tasks, or zero when no task is assigned. */
    public int getMakespan() {
        var makespan = 0;
        for (var task : taskList) {
            if (task.getEndMinute() != null) {
                makespan = Math.max(makespan, task.getEndMinute());
            }
        }
        return makespan;
    }

    /** @return the distinct orders of the tasks, in first-seen order. */
    @ProblemFactCollectionProperty
    public List<ProductionOrder> getOrderList() {
        var orders = new LinkedHashSet<ProductionOrder>();
        for (var task : taskList) {
            if (task.getOrder() != null) {
                orders.add(task.getOrder());
            }
        }
        return List.copyOf(orders);
    }

    /** @return one delivery record per order with assigned tasks, sorted by order id. */
    public List<OrderDelivery> getOrderDeliveries() {
        var completions = new HashMap<ProductionOrder, Integer>();
        for (var task : taskList) {
            var order = task.getOrder();
            if (order == null || task.getEndMinute() == null) {
                continue;
            }
            completions.merge(order, task.getEndMinute(), Math::max);
        }
        return completions.entrySet().stream()
                .map(entry -> new OrderDelivery(entry.getKey(), entry.getValue(),
                        entry.getKey().tardinessMinutes(entry.getValue())))
                .sorted((first, second) -> first.order().id().compareTo(second.order().id()))
                .toList();
    }

    /** @return the total late minutes over all orders, or zero when every order is on time. */
    public int getTotalTardinessMinutes() {
        var total = 0;
        for (var delivery : getOrderDeliveries()) {
            total += delivery.tardinessMinutes();
        }
        return total;
    }

    /** @return the total weight multiplied late minutes over all orders. */
    public long getTotalWeightedTardiness() {
        var total = 0L;
        for (var delivery : getOrderDeliveries()) {
            total += (long) delivery.tardinessMinutes() * delivery.order().weight();
        }
        return total;
    }
}
