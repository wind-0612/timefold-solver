package ai.timefold.solver.examples.banquet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Reads OR-Library job shop instances (jobshop1.txt) into the banquet domain model. */
public final class JobShopData {

    private JobShopData() {
    }

    /** @return all instance names in the OR-Library job shop file, in file order. */
    public static List<String> listInstances(Path file) throws IOException {
        var names = new ArrayList<String>();
        for (var line : Files.readAllLines(file)) {
            var trimmed = line.trim();
            if (trimmed.startsWith("instance ")) {
                names.add(trimmed.substring("instance ".length()).trim());
            }
        }
        return names;
    }

    /** @return a planning problem for the named instance, such as "ft06". */
    public static BanquetSchedule createSchedule(Path file, String instanceName) throws IOException {
        var lines = Files.readAllLines(file);
        var parser = new Parser(lines);
        for (var i = 0; i < lines.size(); i++) {
            var trimmed = lines.get(i).trim();
            if (trimmed.startsWith("instance ")) {
                if (trimmed.substring("instance ".length()).trim().equals(instanceName)) {
                    return parser.parseFrom(i + 1, instanceName);
                }
            }
        }
        throw new IllegalArgumentException("Instance (%s) not found in (%s).".formatted(instanceName, file));
    }

    private static final class Parser {

        private final List<String> lines;

        private Parser(List<String> lines) {
            this.lines = lines;
        }

        private BanquetSchedule parseFrom(int startIndex, String instanceName) {
            var index = startIndex;
            while (index < lines.size() && !lines.get(index).trim().startsWith("+++")) {
                index++;
            }
            var dimensions = findDimensions(index + 1);
            var jobCount = dimensions[0];
            var machineCount = dimensions[1];
            var indexAfterDimensions = dimensions[2];

            var taskList = new ArrayList<CookingTask>();
            var dependencyList = new ArrayList<TaskDependency>();
            var totalDuration = 0;
            var lineIndex = indexAfterDimensions;
            for (var job = 1; job <= jobCount; job++) {
                var numbers = parseNumbers(lines.get(lineIndex++));
                if (numbers.size() != machineCount * 2) {
                    throw new IllegalStateException(
                            "Job (%d) of instance (%s) has (%d) numbers, expected (%d)."
                                    .formatted(job, instanceName, numbers.size(), machineCount * 2));
                }
                String previousTaskId = null;
                for (var operation = 1; operation <= machineCount; operation++) {
                    var machine = numbers.get((operation - 1) * 2);
                    var duration = numbers.get((operation - 1) * 2 + 1);
                    var taskId = "J%d-O%d".formatted(job, operation);
                    var resource = KitchenResource.of("M" + machine);
                    taskList.add(new CookingTask(taskId, "作业 J" + job, "工序 " + operation, resource, duration));
                    totalDuration += duration;
                    if (previousTaskId != null) {
                        dependencyList.add(new TaskDependency(taskId + "-after", previousTaskId,
                                DependencyAnchor.END, taskId, 0, Integer.MAX_VALUE));
                    }
                    previousTaskId = taskId;
                }
            }
            var startMinuteList = IntStream.rangeClosed(0, totalDuration).boxed().toList();
            return new BanquetSchedule(taskList, dependencyList, startMinuteList);
        }

        private int[] findDimensions(int fromIndex) {
            for (var i = fromIndex; i < lines.size(); i++) {
                var trimmed = lines.get(i).trim();
                if (trimmed.matches("\\d+\\s+\\d+")) {
                    var numbers = parseNumbers(trimmed);
                    if (numbers.get(0) > 0 && numbers.get(1) > 0) {
                        return new int[] {numbers.get(0), numbers.get(1), i + 1};
                    }
                }
            }
            throw new IllegalStateException("No job/machine dimension line found.");
        }

        private static List<Integer> parseNumbers(String line) {
            var result = new ArrayList<Integer>();
            for (var token : line.trim().split("\\s+")) {
                if (!token.isEmpty()) {
                    result.add(Integer.parseInt(token));
                }
            }
            return result;
        }
    }
}
