package ai.timefold.solver.examples.banquet.data;

import java.util.List;

/** Domain-independent content of a parsed flexible job shop instance. */
record FjspInstance(int jobCount, int machineCount, List<FjspOperation> operationList) {
}
