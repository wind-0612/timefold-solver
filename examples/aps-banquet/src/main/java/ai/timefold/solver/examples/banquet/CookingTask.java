package ai.timefold.solver.examples.banquet;

import ai.timefold.solver.core.api.domain.common.PlanningId;
import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;

/** One cooking operation with a planning variable for its start minute. A zero duration is an instantaneous operation. */
@PlanningEntity
public final class CookingTask {

    @PlanningId
    private String id;
    private String dishName;
    private String operationName;
    private KitchenResource resource;
    private int durationMinutes;

    @PlanningVariable(valueRangeProviderRefs = "startMinuteRange")
    private Integer startMinute;

    /** Required for planning cloning. */
    public CookingTask() {
    }

    CookingTask(String id, String dishName, String operationName, KitchenResource resource, int durationMinutes) {
        this(id, dishName, operationName, resource, durationMinutes, null);
    }

    CookingTask(String id, String dishName, String operationName, KitchenResource resource, int durationMinutes,
            Integer startMinute) {
        if (durationMinutes < 0) {
            throw new IllegalArgumentException(
                    "The durationMinutes (%d) of task (%s) must not be negative.".formatted(durationMinutes, id));
        }
        this.id = id;
        this.dishName = dishName;
        this.operationName = operationName;
        this.resource = resource;
        this.durationMinutes = durationMinutes;
        this.startMinute = startMinute;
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

    KitchenResource getResource() {
        return resource;
    }

    int getDurationMinutes() {
        return durationMinutes;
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
