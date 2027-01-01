package ai.timefold.solver.examples.banquet.solver;

import ai.timefold.solver.core.api.score.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;
import ai.timefold.solver.core.api.score.stream.Joiners;
import ai.timefold.solver.examples.banquet.domain.CookingTask;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

/** Hard constraints for resources and timing; soft constraint for makespan. */
public final class BanquetConstraintProvider implements ConstraintProvider {

    @Override
    public Constraint[] defineConstraints(ConstraintFactory constraintFactory) {
        return new Constraint[] {
                resourceConflict(constraintFactory),
                resourceEligibility(constraintFactory),
                taskTiming(constraintFactory),
                makespan(constraintFactory)
        };
    }

    static Constraint resourceEligibility(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(CookingTask.class)
                .filter(task -> !task.getCandidateResources().contains(task.getResource()))
                .penalize(HardSoftScore.ONE_HARD)
                .asConstraint("Resource eligibility");
    }

    static Constraint resourceConflict(ConstraintFactory constraintFactory) {
        return constraintFactory.forEachUniquePair(CookingTask.class,
                Joiners.equal(CookingTask::getResource))
                .filter((first, second) -> CookingTask.overlapMinutes(first, second) > 0)
                .penalize(HardSoftScore.ONE_HARD, CookingTask::overlapMinutes)
                .asConstraint("Resource conflict");
    }

    static Constraint taskTiming(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(TaskDependency.class)
                .join(CookingTask.class,
                        Joiners.equal(TaskDependency::predecessorId, CookingTask::getId))
                .join(CookingTask.class,
                        Joiners.equal((dependency, predecessor) -> dependency.successorId(), CookingTask::getId))
                .filter((dependency, predecessor, successor) -> dependency.violationMinutes(predecessor, successor) > 0)
                .penalize(HardSoftScore.ONE_HARD, TaskDependency::violationMinutes)
                .asConstraint("Task timing");
    }

    static Constraint makespan(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(CookingTask.class)
                .filter(task -> task.getStartMinute() != null)
                .groupBy(ConstraintCollectors.max(CookingTask::getEndMinute))
                .penalize(HardSoftScore.ONE_SOFT, makespan -> makespan)
                .asConstraint("Makespan");
    }
}
