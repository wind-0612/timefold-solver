package ai.timefold.solver.examples.banquet.app;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import ai.timefold.solver.examples.banquet.data.BanquetData;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

/** Solves the built-in banquet plans and exports an HTML resource Gantt chart. */
final class GanttApp {

    private GanttApp() {
    }

    /**
     * @param seconds the solve time per plan
     * @param output the HTML output path
     * @throws IOException when the chart cannot be written
     */
    static void run(long seconds, Path output) throws IOException {
        var baseTitle = "基础排程：6 道菜";
        var base = BanquetSolver.solve(BanquetData.createBaseSchedule(), Duration.ofSeconds(seconds), baseTitle);
        var rushTitle = "插单排程：增加丸子汤";
        var rush = BanquetSolver.solve(BanquetData.createRushOrderSchedule(), Duration.ofSeconds(seconds), rushTitle);
        GanttReport.write(List.of(new GanttReport.Scenario(baseTitle, base),
                new GanttReport.Scenario(rushTitle, rush)), output);
        System.out.printf("甘特图已导出：%s%n", output.toAbsolutePath());
    }
}
