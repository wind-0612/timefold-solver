package ai.timefold.solver.examples.banquet.construction;

import ai.timefold.solver.examples.banquet.common.ScheduleObjective;

/**
 * Best schedule found by a construction heuristic.
 *
 * @param starts the start minute per task index
 * @param resources the resource index per task
 * @param makespan the latest end minute, or {@link Integer#MAX_VALUE} when no feasible schedule exists
 * @param improvementCount the number of improvements reported during construction
 * @param objective the lexicographic objective of the best schedule
 */
record ConstructionResult(int[] starts, int[] resources, int makespan, int improvementCount,
        ScheduleObjective objective) {

    /** Creates a makespan-only result. */
    ConstructionResult(int[] starts, int[] resources, int makespan, int improvementCount) {
        this(starts, resources, makespan, improvementCount, new ScheduleObjective(0, makespan));
    }
}
