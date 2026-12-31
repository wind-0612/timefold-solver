package ai.timefold.solver.examples.banquet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Reads flexible job shop instances in the fjsp-instances format into the banquet domain model.
 * <p>
 * Every operation has one processing time per candidate machine.
 * Each operation is assigned to the candidate machine with the lowest completion load,
 * longest operations first.
 */
public final class FjspData {

    private FjspData() {
    }

    /** @return the relative paths of all instance files below the root directory, sorted. */
    public static List<String> listInstances(Path root) throws IOException {
        try (var paths = Files.walk(root)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".txt"))
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }

    /** @return a planning problem for the named instance below the root directory. */
    public static BanquetSchedule createSchedule(Path root, String instanceName) throws IOException {
        return createSchedule(root.resolve(instanceName));
    }

    /** @return a planning problem for the given instance file. */
    public static BanquetSchedule createSchedule(Path file) throws IOException {
        var lines = new ArrayList<String>();
        for (var line : Files.readAllLines(file)) {
            var trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                lines.add(trimmed);
            }
        }
        if (lines.isEmpty()) {
            throw new IllegalStateException("The instance file (%s) is empty.".formatted(file));
        }
        var header = parseNumbers(lines.get(0));
        if (header.size() != 2 || header.get(0) <= 0 || header.get(1) <= 0) {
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

        var taskIds = new ArrayList<String>();
        var dishNames = new ArrayList<String>();
        var operationNames = new ArrayList<String>();
        var candidateDurations = new ArrayList<int[]>();
        var candidateMachineIds = new ArrayList<int[]>();
        var dependencyList = new ArrayList<TaskDependency>();
        for (var job = 1; job <= jobCount; job++) {
            var numbers = parseNumbers(lines.get(job));
            var cursor = new Cursor(numbers, file, "job J" + job);
            var operationCount = cursor.next("operation count");
            String previousTaskId = null;
            for (var operation = 1; operation <= operationCount; operation++) {
                var taskId = "J%d-O%d".formatted(job, operation);
                var candidateCount = cursor.next("candidate machine count of task " + taskId);
                if (candidateCount <= 0) {
                    throw new IllegalStateException(
                            "The candidate machine count (%d) of task (%s) must be positive."
                                    .formatted(candidateCount, taskId));
                }
                var candidates = new int[candidateCount];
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
                    candidates[candidate] = machine;
                    processingTimes[candidate] = processingTime;
                }
                taskIds.add(taskId);
                dishNames.add("作业 J" + job);
                operationNames.add("工序 " + operation);
                candidateDurations.add(processingTimes);
                candidateMachineIds.add(candidates);
                if (previousTaskId != null) {
                    dependencyList.add(new TaskDependency(taskId + "-after", previousTaskId,
                            DependencyAnchor.END, taskId, 0, Integer.MAX_VALUE));
                }
                previousTaskId = taskId;
            }
            if (!cursor.isAtEnd()) {
                throw new IllegalStateException(
                        "The line of job J%d has (%d) trailing numbers.".formatted(job, cursor.remaining()));
            }
        }

        var taskCount = taskIds.size();
        var loads = new int[machineCount];
        var assignedMachineIds = new int[taskCount];
        var flexibleTasks = new ArrayList<Integer>();
        for (var task = 0; task < taskCount; task++) {
            var candidates = candidateMachineIds.get(task);
            if (candidates.length == 1) {
                assignedMachineIds[task] = candidates[0];
                loads[candidates[0]] += candidateDurations.get(task)[0];
            } else {
                flexibleTasks.add(task);
            }
        }
        flexibleTasks.sort(Comparator.comparingInt((Integer task) -> minimumDuration(candidateDurations.get(task)))
                .reversed());
        for (var task : flexibleTasks) {
            var candidates = candidateMachineIds.get(task);
            var processingTimes = candidateDurations.get(task);
            var bestMachine = candidates[0];
            var bestCompletion = loads[bestMachine] + processingTimes[0];
            for (var candidate = 1; candidate < candidates.length; candidate++) {
                var completion = loads[candidates[candidate]] + processingTimes[candidate];
                if (completion < bestCompletion) {
                    bestMachine = candidates[candidate];
                    bestCompletion = completion;
                }
            }
            assignedMachineIds[task] = bestMachine;
            loads[bestMachine] += durationFor(candidates, processingTimes, bestMachine);
        }

        var machines = new KitchenResource[machineCount];
        for (var machine = 0; machine < machineCount; machine++) {
            machines[machine] = KitchenResource.of("M" + machine);
        }
        var taskList = new ArrayList<CookingTask>(taskCount);
        var maxDurationSum = 0;
        for (var task = 0; task < taskCount; task++) {
            var candidates = candidateMachineIds.get(task);
            var processingTimes = candidateDurations.get(task);
            var candidateResources = new ArrayList<KitchenResource>(candidates.length);
            for (var machine : candidates) {
                candidateResources.add(machines[machine]);
            }
            taskList.add(new CookingTask(taskIds.get(task), dishNames.get(task), operationNames.get(task),
                    machines[assignedMachineIds[task]], candidateResources, processingTimes, null));
            maxDurationSum += Arrays.stream(processingTimes).max().orElse(0);
        }
        var startMinuteList = IntStream.rangeClosed(0, maxDurationSum).boxed().toList();
        return new BanquetSchedule(taskList, dependencyList, startMinuteList);
    }

    private static int minimumDuration(int[] processingTimes) {
        var minimum = Integer.MAX_VALUE;
        for (var processingTime : processingTimes) {
            minimum = Math.min(minimum, processingTime);
        }
        return minimum;
    }

    private static int durationFor(int[] candidates, int[] processingTimes, int machine) {
        for (var candidate = 0; candidate < candidates.length; candidate++) {
            if (candidates[candidate] == machine) {
                return processingTimes[candidate];
            }
        }
        throw new IllegalArgumentException("The machine (%d) is not a candidate machine (%s)."
                .formatted(machine, Arrays.toString(candidates)));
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
