package ai.timefold.solver.examples.banquet.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import ai.timefold.solver.examples.banquet.data.BanquetData;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

/**
 * Re-solves a built-in banquet plan with user-adjusted tasks pinned.
 * <p>
 * A request file uses {@code key=value} lines: {@code scenario}, {@code seconds}, and
 * {@code pin=<taskId>:<startMinute>} for each fixed task.
 */
final class RescheduleApp {

    private static final String BASE_TITLE = "基础排程：6 道菜";
    private static final String RUSH_TITLE = "插单排程：增加丸子汤";

    private RescheduleApp() {
    }

    record Request(int scenario, long seconds, Map<String, Integer> pins) {
    }

    /**
     * @param requestPath the re-solve request file
     * @param output the HTML output path
     * @throws IOException when the request or output cannot be read or written
     */
    static void run(Path requestPath, Path output) throws IOException {
        var request = parse(requestPath);
        var seconds = Duration.ofSeconds(request.seconds());
        var base = BanquetSolver.solve(BanquetData.createBaseSchedule(), seconds, BASE_TITLE);
        var rush = request.scenario() == 1
                ? BanquetSolver.solve(BanquetData.createRushOrderSchedule(), seconds, RUSH_TITLE)
                : null;
        var target = request.scenario() == 0 ? base : rush;
        var label = request.scenario() == 0 ? BASE_TITLE : RUSH_TITLE;
        var pinnedCount = applyPins(target, request.pins());
        var resolved = BanquetSolver.solvePinned(target, seconds, label + "（重排）");
        var scenarios = new ArrayList<GanttReport.Scenario>();
        scenarios.add(new GanttReport.Scenario(BASE_TITLE, request.scenario() == 0 ? resolved : base));
        if (request.scenario() == 1) {
            scenarios.add(new GanttReport.Scenario(RUSH_TITLE, resolved));
        }
        GanttReport.write(scenarios, output);
        System.out.printf("已固定 %d 个任务并重新求解，甘特图已导出：%s%n", pinnedCount, output.toAbsolutePath());
    }

    static Request parse(Path requestPath) throws IOException {
        var scenario = 0;
        var seconds = 3L;
        var pins = new LinkedHashMap<String, Integer>();
        for (var line : Files.readAllLines(requestPath, StandardCharsets.UTF_8)) {
            var trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            var equals = trimmed.indexOf('=');
            if (equals <= 0) {
                throw new IllegalArgumentException(
                        "The request line (%s) must use key=value format.".formatted(trimmed));
            }
            var key = trimmed.substring(0, equals).trim();
            var value = trimmed.substring(equals + 1).trim();
            switch (key) {
                case "scenario" -> scenario = Integer.parseInt(value);
                case "seconds" -> seconds = Long.parseLong(value);
                case "pin" -> {
                    var colon = value.lastIndexOf(':');
                    if (colon <= 0) {
                        throw new IllegalArgumentException(
                                "The pin value (%s) must use taskId:startMinute format.".formatted(value));
                    }
                    pins.put(value.substring(0, colon), Integer.parseInt(value.substring(colon + 1)));
                }
                default -> throw new IllegalArgumentException("The request key (%s) is unknown.".formatted(key));
            }
        }
        if (scenario < 0 || scenario > 1) {
            throw new IllegalArgumentException("The scenario (%d) must be 0 or 1.".formatted(scenario));
        }
        if (seconds < 1) {
            throw new IllegalArgumentException("The seconds (%d) must be positive.".formatted(seconds));
        }
        return new Request(scenario, seconds, pins);
    }

    private static int applyPins(ProductionSchedule schedule, Map<String, Integer> pins) {
        var taskById = new HashMap<String, ProductionTask>();
        for (var task : schedule.getTaskList()) {
            taskById.put(task.getId(), task);
        }
        for (var entry : pins.entrySet()) {
            var task = taskById.get(entry.getKey());
            if (task == null) {
                throw new IllegalArgumentException(
                        "The pinned task (%s) is not in the schedule (%s).".formatted(entry.getKey(), schedule));
            }
            task.setStartMinute(entry.getValue());
            task.setPinned(true);
        }
        return pins.size();
    }
}
