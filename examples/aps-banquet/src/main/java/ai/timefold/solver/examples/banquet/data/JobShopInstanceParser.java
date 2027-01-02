package ai.timefold.solver.examples.banquet.data;

import java.util.ArrayList;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.StartTimes;
import ai.timefold.solver.examples.banquet.common.TextNumbers;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

/** Parses OR-Library and headerless job shop instance text into the APS domain model. */
final class JobShopInstanceParser {

    private final List<String> lines;

    JobShopInstanceParser(List<String> lines) {
        this.lines = lines;
    }

    boolean isHeaderless() {
        for (var line : lines) {
            var trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                return TextNumbers.isDimensionLine(trimmed);
            }
        }
        return false;
    }

    ProductionSchedule parseFrom(int startIndex, String instanceName) {
        var index = startIndex;
        while (index < lines.size() && !lines.get(index).trim().startsWith("+++")) {
            index++;
        }
        return parseDimensions(findDimensions(index + 1), instanceName);
    }

    ProductionSchedule parseHeaderless(String instanceName) {
        return parseDimensions(findDimensions(0), instanceName);
    }

    private ProductionSchedule parseDimensions(Dimensions dimensions, String instanceName) {
        var taskList = new ArrayList<ProductionTask>();
        var dependencyList = new ArrayList<TaskDependency>();
        var totalDuration = 0;
        var lineIndex = dimensions.dataStartLine();
        for (var job = 1; job <= dimensions.jobCount(); job++) {
            var numbers = TextNumbers.parse(lines.get(lineIndex++));
            if (numbers.size() != dimensions.machineCount() * 2) {
                throw new IllegalStateException(
                        "Job (%d) of instance (%s) has (%d) numbers, expected (%d)."
                                .formatted(job, instanceName, numbers.size(), dimensions.machineCount() * 2));
            }
            String previousTaskId = null;
            for (var operation = 1; operation <= dimensions.machineCount(); operation++) {
                var machine = numbers.get((operation - 1) * 2);
                var duration = numbers.get((operation - 1) * 2 + 1);
                var taskId = InstanceSupport.taskId(job, operation);
                taskList.add(new ProductionTask(taskId, InstanceSupport.jobName(job),
                        InstanceSupport.operationName(operation), InstanceSupport.machine(machine), duration));
                totalDuration += duration;
                if (previousTaskId != null) {
                    dependencyList.add(InstanceSupport.jobChainDependency(previousTaskId, taskId));
                }
                previousTaskId = taskId;
            }
        }
        return new ProductionSchedule(taskList, dependencyList, StartTimes.upTo(totalDuration));
    }

    private Dimensions findDimensions(int fromIndex) {
        for (var i = fromIndex; i < lines.size(); i++) {
            var trimmed = lines.get(i).trim();
            if (TextNumbers.isDimensionLine(trimmed)) {
                var numbers = TextNumbers.parse(trimmed);
                return new Dimensions(numbers.get(0), numbers.get(1), i + 1);
            }
        }
        throw new IllegalStateException("No job/machine dimension line found.");
    }

    private record Dimensions(int jobCount, int machineCount, int dataStartLine) {
    }
}
