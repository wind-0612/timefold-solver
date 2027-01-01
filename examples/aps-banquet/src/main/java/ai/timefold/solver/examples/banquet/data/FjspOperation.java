package ai.timefold.solver.examples.banquet.data;

/** One operation of a parsed flexible job shop instance. */
record FjspOperation(int job, int operation, int[] candidateMachines, int[] processingTimes) {
}
