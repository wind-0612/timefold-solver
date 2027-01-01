package ai.timefold.solver.examples.banquet.construction;

/**
 * Best schedule found by a construction heuristic.
 *
 * @param starts the start minute per task index
 * @param resources the resource index per task
 * @param makespan the latest end minute, or {@link Integer#MAX_VALUE} when no feasible schedule exists
 * @param improvementCount the number of improvements reported during construction
 */
record ConstructionResult(int[] starts, int[] resources, int makespan, int improvementCount) {
}
