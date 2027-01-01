package ai.timefold.solver.examples.banquet.domain;

import java.util.LinkedHashSet;
import java.util.List;

import ai.timefold.solver.core.api.domain.solution.PlanningEntityCollectionProperty;
import ai.timefold.solver.core.api.domain.solution.PlanningScore;
import ai.timefold.solver.core.api.domain.solution.PlanningSolution;
import ai.timefold.solver.core.api.domain.solution.ProblemFactCollectionProperty;
import ai.timefold.solver.core.api.domain.valuerange.ValueRangeProvider;
import ai.timefold.solver.core.api.score.HardSoftScore;

/** A finite-capacity cooking plan for the APS banquet model. */
@PlanningSolution
public final class BanquetSchedule {

    @PlanningEntityCollectionProperty
    private List<CookingTask> taskList;

    @ProblemFactCollectionProperty
    private List<TaskDependency> dependencyList;

    @ValueRangeProvider(id = "startMinuteRange")
    @ProblemFactCollectionProperty
    private List<Integer> startMinuteList;

    @PlanningScore
    private HardSoftScore score;

    /** Required for planning cloning. */
    public BanquetSchedule() {
    }

    /**
     * @param taskList the planning tasks
     * @param dependencyList the timing dependencies between tasks
     * @param startMinuteList the candidate start minutes
     */
    public BanquetSchedule(List<CookingTask> taskList, List<TaskDependency> dependencyList,
            List<Integer> startMinuteList) {
        this.taskList = taskList;
        this.dependencyList = dependencyList;
        this.startMinuteList = startMinuteList;
    }

    /** @return the planning tasks. */
    public List<CookingTask> getTaskList() {
        return taskList;
    }

    /** @return the timing dependencies between tasks. */
    public List<TaskDependency> getDependencyList() {
        return dependencyList;
    }

    /** @return the candidate start minutes. */
    public List<Integer> getStartMinuteList() {
        return startMinuteList;
    }

    /** @return the resources that the tasks can use. */
    @ValueRangeProvider(id = "resourceRange")
    public List<KitchenResource> getResourceList() {
        var resources = new LinkedHashSet<KitchenResource>();
        for (var task : taskList) {
            resources.addAll(task.getCandidateResources());
        }
        return List.copyOf(resources);
    }

    /** @return the planning score. */
    public HardSoftScore getScore() {
        return score;
    }

    /** @param score the new planning score. */
    public void setScore(HardSoftScore score) {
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
}
