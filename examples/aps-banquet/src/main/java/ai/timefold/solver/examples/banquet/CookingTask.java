package ai.timefold.solver.examples.banquet;

import java.util.Arrays;
import java.util.List;

import ai.timefold.solver.core.api.domain.common.PlanningId;
import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;
import ai.timefold.solver.core.api.domain.variable.ShadowSources;
import ai.timefold.solver.core.api.domain.variable.ShadowVariable;

/** One cooking operation with a planning variable for its start minute. A zero duration is an instantaneous operation. */
@PlanningEntity
public final class CookingTask {

    @PlanningId
    private String id;
    private String dishName;
    private String operationName;
    @PlanningVariable(valueRangeProviderRefs = "resourceRange")
    private KitchenResource resource;
    private List<KitchenResource> candidateResources;
    private int[] candidateDurations;
    @ShadowVariable(supplierName = "updateDurationMinutes")
    private int durationMinutes;

    @PlanningVariable(valueRangeProviderRefs = "startMinuteRange")
    private Integer startMinute;

    /** Required for planning cloning. */
    public CookingTask() {
    }

    CookingTask(String id, String dishName, String operationName, KitchenResource resource, int durationMinutes) {
        this(id, dishName, operationName, resource, durationMinutes, List.of(resource), null);
    }

    CookingTask(String id, String dishName, String operationName, KitchenResource resource, int durationMinutes,
            Integer startMinute) {
        this(id, dishName, operationName, resource, durationMinutes, List.of(resource), startMinute);
    }

    CookingTask(String id, String dishName, String operationName, KitchenResource resource, int durationMinutes,
            List<KitchenResource> candidateResources, Integer startMinute) {
        this(id, dishName, operationName, resource, candidateResources,
                uniformDurations(id, resource, durationMinutes, candidateResources), startMinute);
    }

    CookingTask(String id, String dishName, String operationName, KitchenResource resource,
            List<KitchenResource> candidateResources, int[] candidateDurations, Integer startMinute) {
        if (candidateResources == null || candidateResources.isEmpty() || !candidateResources.contains(resource)) {
            throw new IllegalArgumentException(
                    "The resource (%s) of task (%s) must be one of its candidateResources (%s)."
                            .formatted(resource, id, candidateResources));
        }
        if (candidateDurations == null || candidateDurations.length != candidateResources.size()) {
            throw new IllegalArgumentException(
                    "The candidateDurations (%s) of task (%s) must have one duration per candidateResources (%s)."
                            .formatted(Arrays.toString(candidateDurations), id, candidateResources));
        }
        for (var duration : candidateDurations) {
            if (duration < 0) {
                throw new IllegalArgumentException(
                        "The candidateDurations (%s) of task (%s) must not be negative."
                                .formatted(Arrays.toString(candidateDurations), id));
            }
        }
        this.id = id;
        this.dishName = dishName;
        this.operationName = operationName;
        this.resource = resource;
        this.candidateResources = List.copyOf(candidateResources);
        this.candidateDurations = candidateDurations.clone();
        this.durationMinutes = this.candidateDurations[candidateResources.indexOf(resource)];
        this.startMinute = startMinute;
    }

    private static int[] uniformDurations(String id, KitchenResource resource, int durationMinutes,
            List<KitchenResource> candidateResources) {
        if (durationMinutes < 0) {
            throw new IllegalArgumentException(
                    "The durationMinutes (%d) of task (%s) must not be negative.".formatted(durationMinutes, id));
        }
        if (candidateResources == null || candidateResources.isEmpty() || !candidateResources.contains(resource)) {
            throw new IllegalArgumentException(
                    "The resource (%s) of task (%s) must be one of its candidateResources (%s)."
                            .formatted(resource, id, candidateResources));
        }
        var candidateDurations = new int[candidateResources.size()];
        Arrays.fill(candidateDurations, durationMinutes);
        return candidateDurations;
    }

    /** @return the unique task identifier. */
    public String getId() {
        return id;
    }

    String getDishName() {
        return dishName;
    }

    String getOperationName() {
        return operationName;
    }

    /** @return the assigned resource. */
    public KitchenResource getResource() {
        return resource;
    }

    /** @param resource the new assigned resource. */
    public void setResource(KitchenResource resource) {
        this.resource = resource;
    }

    /** @return the resources that can run this task. */
    List<KitchenResource> getCandidateResources() {
        return candidateResources;
    }

    /** @return the processing time on each candidate resource, in candidate order. */
    int[] getCandidateDurations() {
        return candidateDurations.clone();
    }

    /** @return the processing time on the assigned resource. */
    public int getDurationMinutes() {
        return durationMinutes;
    }

    /** @param durationMinutes the computed processing time on the assigned resource. */
    public void setDurationMinutes(int durationMinutes) {
        this.durationMinutes = durationMinutes;
    }

    /** @return the processing time of the assigned resource. */
    @ShadowSources("resource")
    public int updateDurationMinutes() {
        if (resource == null) {
            return 0;
        }
        var index = candidateResources.indexOf(resource);
        return index < 0 ? 0 : candidateDurations[index];
    }

    /** @return the start minute, or null before initialization. */
    public Integer getStartMinute() {
        return startMinute;
    }

    /** @param startMinute the new start minute, or null before initialization. */
    public void setStartMinute(Integer startMinute) {
        this.startMinute = startMinute;
    }

    Integer getEndMinute() {
        return startMinute == null ? null : startMinute + durationMinutes;
    }

    static int overlapMinutes(CookingTask first, CookingTask second) {
        if (first.startMinute == null || second.startMinute == null) {
            return 0;
        }
        return Math.max(0, Math.min(first.getEndMinute(), second.getEndMinute())
                - Math.max(first.startMinute, second.startMinute));
    }

    @Override
    public String toString() {
        return id;
    }
}
