package ai.timefold.solver.examples.banquet.solver;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;
import ai.timefold.solver.core.api.score.stream.Joiners;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.domain.ResourceCalendar;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

/**
 * Hard constraints for resources, timing and working windows, a medium constraint for delivery
 * due dates, and a soft constraint for makespan.
 */
public final class BanquetConstraintProvider implements ConstraintProvider {

    @Override
    public Constraint[] defineConstraints(ConstraintFactory constraintFactory) {
        return new Constraint[] {
                resourceConflict(constraintFactory),
                resourceEligibility(constraintFactory),
                taskTiming(constraintFactory),
                windowFit(constraintFactory),
                orderTardiness(constraintFactory),
                makespan(constraintFactory)
        };
    }

    static Constraint resourceEligibility(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(ProductionTask.class)
                .filter(task -> !task.getCandidateResources().contains(task.getResource()))
                .penalize(HardMediumSoftScore.ONE_HARD)
                .asConstraint("Resource eligibility");
    }

    static Constraint resourceConflict(ConstraintFactory constraintFactory) {
        return constraintFactory.forEachUniquePair(ProductionTask.class,
                Joiners.equal(ProductionTask::getResource))
                .filter((first, second) -> ProductionTask.overlapMinutes(first, second) > 0)
                .penalize(HardMediumSoftScore.ONE_HARD, ProductionTask::overlapMinutes)
                .asConstraint("Resource conflict");
    }

    static Constraint taskTiming(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(TaskDependency.class)
                .join(ProductionTask.class,
                        Joiners.equal(TaskDependency::predecessorId, ProductionTask::getId))
                .join(ProductionTask.class,
                        Joiners.equal((dependency, predecessor) -> dependency.successorId(), ProductionTask::getId))
                .filter((dependency, predecessor, successor) -> dependency.violationMinutes(predecessor, successor) > 0)
                .penalize(HardMediumSoftScore.ONE_HARD, TaskDependency::violationMinutes)
                .asConstraint("Task timing");
    }

    static Constraint windowFit(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(ProductionTask.class)
                .join(ResourceCalendar.class, Joiners.equal(ProductionTask::getResource, ResourceCalendar::resource))
                .filter((task, calendar) -> task.getStartMinute() != null
                        && !calendar.timeGrid().fits(task.getStartMinute(), task.getDurationMinutes()))
                .penalize(HardMediumSoftScore.ONE_HARD,
                        (task, calendar) -> calendar.violationMinutes(task.getStartMinute(), task.getDurationMinutes()))
                .asConstraint("Window fit");
    }

    static Constraint orderTardiness(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(ProductionTask.class)
                .filter(task -> task.getOrder() != null && task.getStartMinute() != null)
                .groupBy(ProductionTask::getOrder, ConstraintCollectors.max(ProductionTask::getEndMinute))
                .filter((order, completion) -> completion > order.dueMinute())
                .penalize(HardMediumSoftScore.ONE_MEDIUM,
                        (order, completion) -> (completion - order.dueMinute()) * order.weight())
                .asConstraint("Order tardiness");
    }

    static Constraint makespan(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(ProductionTask.class)
                .filter(task -> task.getStartMinute() != null)
                .groupBy(ConstraintCollectors.max(ProductionTask::getEndMinute))
                .penalize(HardMediumSoftScore.ONE_SOFT, makespan -> makespan)
                .asConstraint("Makespan");
    }
}
