package ai.timefold.solver.examples.banquet.data;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.InstanceFiles;
import ai.timefold.solver.examples.banquet.common.TextNumbers;

/** Parses flexible job shop instance files into {@link FjspInstance} values. */
final class FjspInstanceParser {

    private static final int HEADER_COLUMN_COUNT = 2;

    private FjspInstanceParser() {
    }

    static FjspInstance parse(Path file) throws IOException {
        var lines = InstanceFiles.readNonEmptyLines(file);
        if (lines.isEmpty()) {
            throw new IllegalStateException("The instance file (%s) is empty.".formatted(file));
        }
        var header = TextNumbers.parse(lines.get(0));
        if (header.size() != HEADER_COLUMN_COUNT || header.get(0) <= 0 || header.get(1) <= 0) {
            throw new IllegalStateException(
                    "The header (%s) of instance file (%s) must contain the positive job and machine counts."
                            .formatted(lines.get(0), file));
        }
        var jobCount = header.get(0);
        var machineCount = header.get(1);
        if (lines.size() != jobCount + 1) {
            throw new IllegalStateException("The instance file (%s) has (%d) job lines, expected (%d)."
                    .formatted(file, lines.size() - 1, jobCount));
        }

        var operationList = new ArrayList<FjspOperation>();
        for (var job = 1; job <= jobCount; job++) {
            var cursor = new Cursor(TextNumbers.parse(lines.get(job)), file, "job J" + job);
            var operationCount = cursor.next("operation count");
            for (var operation = 1; operation <= operationCount; operation++) {
                var taskId = InstanceSupport.taskId(job, operation);
                var candidateCount = cursor.next("candidate machine count of task " + taskId);
                if (candidateCount <= 0) {
                    throw new IllegalStateException(
                            "The candidate machine count (%d) of task (%s) must be positive."
                                    .formatted(candidateCount, taskId));
                }
                var candidateMachines = new int[candidateCount];
                var processingTimes = new int[candidateCount];
                for (var candidate = 0; candidate < candidateCount; candidate++) {
                    var machine = cursor.next("machine of task " + taskId);
                    if (machine < 0 || machine >= machineCount) {
                        throw new IllegalArgumentException(
                                "The machine (%d) of task (%s) is outside the machine range (0..%d)."
                                        .formatted(machine, taskId, machineCount - 1));
                    }
                    var processingTime = cursor.next("processing time of task " + taskId);
                    if (processingTime < 0) {
                        throw new IllegalArgumentException(
                                "The processing time (%d) of task (%s) must not be negative."
                                        .formatted(processingTime, taskId));
                    }
                    candidateMachines[candidate] = machine;
                    processingTimes[candidate] = processingTime;
                }
                operationList.add(new FjspOperation(job, operation, candidateMachines, processingTimes));
            }
            if (!cursor.isAtEnd()) {
                throw new IllegalStateException(
                        "The line of job J%d has (%d) trailing numbers.".formatted(job, cursor.remaining()));
            }
        }
        return new FjspInstance(jobCount, machineCount, List.copyOf(operationList));
    }

    private static final class Cursor {

        private final List<Integer> numbers;
        private final Path file;
        private final String lineDescription;
        private int index;

        private Cursor(List<Integer> numbers, Path file, String lineDescription) {
            this.numbers = numbers;
            this.file = file;
            this.lineDescription = lineDescription;
        }

        private int next(String description) {
            if (index >= numbers.size()) {
                throw new IllegalStateException("The instance file (%s) ends early at the %s of the %s."
                        .formatted(file, description, lineDescription));
            }
            return numbers.get(index++);
        }

        private boolean isAtEnd() {
            return index == numbers.size();
        }

        private int remaining() {
            return numbers.size() - index;
        }
    }
}
