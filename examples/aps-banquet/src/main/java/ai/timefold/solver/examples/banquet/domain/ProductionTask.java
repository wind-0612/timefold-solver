package ai.timefold.solver.examples.banquet.domain;

import java.util.Arrays;
import java.util.List;

import ai.timefold.solver.core.api.domain.common.PlanningId;
import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.entity.PlanningPin;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;
import ai.timefold.solver.core.api.domain.variable.ShadowSources;
import ai.timefold.solver.core.api.domain.variable.ShadowVariable;

/**
 * One production task (operation) with planning variables for its resource and start minute. A zero duration is an
 * instantaneous operation.
 */
@PlanningEntity
public final class ProductionTask {

    @PlanningId
    private String id;
    private String itemName;
    private String operationName;
    @PlanningVariable(valueRangeProviderRefs = "resourceRange")
    private ProductionResource resource;
    private List<ProductionResource> candidateResources;
    private int[] candidateDurations;
    private ProductionOrder order;
    @ShadowVariable(supplierName = "updateDurationMinutes")
    private int durationMinutes;

    @PlanningVariable(valueRangeProviderRefs = "startMinuteRange")
    private Integer startMinute;

    @PlanningPin
    private boolean pinned;

    /** Required for planning cloning. */
    public ProductionTask() {
    }

    /**
     * @param id the unique task identifier
     * @param itemName the item name
     * @param operationName the operation name
     * @param resource the assigned resource
     * @param durationMinutes the processing time on the assigned resource
     */
    public ProductionTask(String id, String itemName, String operationName, ProductionResource resource, int durationMinutes) {
        this(id, itemName, operationName, resource, durationMinutes, List.of(resource), null);
    }

    /**
     * @param id the unique task identifier
     * @param itemName the item name
     * @param operationName the operation name
     * @param resource the assigned resource
     * @param durationMinutes the processing time on the assigned resource
     * @param startMinute the start minute, or null before initialization
     */
    public ProductionTask(String id, String itemName, String operationName, ProductionResource resource, int durationMinutes,
            Integer startMinute) {
        this(id, itemName, operationName, resource, durationMinutes, List.of(resource), startMinute);
    }

    /**
     * @param id the unique task identifier
     * @param itemName the item name
     * @param operationName the operation name
     * @param resource the assigned resource
     * @param durationMinutes the processing time on every candidate resource
     * @param candidateResources the resources that can run this task
     * @param startMinute the start minute, or null before initialization
     */
    public ProductionTask(String id, String itemName, String operationName, ProductionResource resource, int durationMinutes,
            List<ProductionResource> candidateResources, Integer startMinute) {
        this(id, itemName, operationName, resource, candidateResources,
                uniformDurations(id, resource, durationMinutes, candidateResources), startMinute);
    }

    /**
     * @param id the unique task identifier
     * @param itemName the item name
     * @param operationName the operation name
     * @param resource the assigned resource, which must be one of the candidate resources
     * @param candidateResources the resources that can run this task
     * @param candidateDurations the processing time on each candidate resource, in candidate order
     * @param startMinute the start minute, or null before initialization
     */
    public ProductionTask(String id, String itemName, String operationName, ProductionResource resource,
            List<ProductionResource> candidateResources, int[] candidateDurations, Integer startMinute) {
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
        this.itemName = itemName;
        this.operationName = operationName;
        this.resource = resource;
        this.candidateResources = List.copyOf(candidateResources);
        this.candidateDurations = candidateDurations.clone();
        this.durationMinutes = this.candidateDurations[candidateResources.indexOf(resource)];
        this.startMinute = startMinute;
    }

    private static int[] uniformDurations(String id, ProductionResource resource, int durationMinutes,
            List<ProductionResource> candidateResources) {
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

    /** @return the item name. */
    public String getItemName() {
        return itemName;
    }

    /** @return the operation name. */
    public String getOperationName() {
        return operationName;
    }

    /** @return the assigned resource. */
    public ProductionResource getResource() {
        return resource;
    }

    /** @param resource the new assigned resource. */
    public void setResource(ProductionResource resource) {
        this.resource = resource;
    }

    /** @return the resources that can run this task. */
    public List<ProductionResource> getCandidateResources() {
        return candidateResources;
    }

    /** @return the processing time on each candidate resource, in candidate order. */
    public int[] getCandidateDurations() {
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

    /** @return the order that owns this task, or null when the task has no delivery commitment. */
    public ProductionOrder getOrder() {
        return order;
    }

    /** @param order the order that owns this task, or null when the task has no delivery commitment. */
    public void setOrder(ProductionOrder order) {
        this.order = order;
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

    /** @return true when the solver must keep this task's planning variables unchanged. */
    public boolean isPinned() {
        return pinned;
    }

    /** @param pinned true to fix this task's planning variables during solving. */
    public void setPinned(boolean pinned) {
        this.pinned = pinned;
    }

    /** @return the end minute, or null before initialization. */
    public Integer getEndMinute() {
        return startMinute == null ? null : startMinute + durationMinutes;
    }

    /**
     * @param first the first task
     * @param second the second task
     * @return the overlapping minutes of both tasks, or zero when either task is unassigned
     */
    public static int overlapMinutes(ProductionTask first, ProductionTask second) {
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
