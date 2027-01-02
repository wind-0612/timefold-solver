package ai.timefold.solver.examples.banquet.data;

import ai.timefold.solver.examples.banquet.domain.DependencyAnchor;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

/** Naming and dependency conventions shared by the instance parsers. */
final class InstanceSupport {

    private InstanceSupport() {
    }

    static String taskId(int job, int operation) {
        return "J%d-O%d".formatted(job, operation);
    }

    static String jobName(int job) {
        return "作业 J" + job;
    }

    static String operationName(int operation) {
        return "工序 " + operation;
    }

    static ProductionResource machine(int machineIndex) {
        return ProductionResource.of("M" + machineIndex);
    }

    static TaskDependency jobChainDependency(String previousTaskId, String taskId) {
        return new TaskDependency(taskId + "-after", previousTaskId, DependencyAnchor.END, taskId, 0,
                Integer.MAX_VALUE);
    }
}
