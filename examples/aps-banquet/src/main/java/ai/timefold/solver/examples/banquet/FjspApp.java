package ai.timefold.solver.examples.banquet;

import java.nio.file.Path;
import java.time.Duration;

/** Runs one FJSP instance and prints its schedule. */
public final class FjspApp {

    private static final Path DEFAULT_ROOT =
            Path.of("D:/morewis/应用产品部/产品管理资料/研发/VPS/算例/fjsp-instances-main");

    private FjspApp() {
    }

    /** @param args [instance root directory] [instance path, default hurink/edata/la01.txt] [seconds, default 10] */
    public static void main(String[] args) throws Exception {
        var root = args.length > 0 && !args[0].isBlank() ? Path.of(args[0]) : DEFAULT_ROOT;
        var instanceName = args.length > 1 && !args[1].isBlank() ? args[1] : "hurink/edata/la01.txt";
        var seconds = args.length > 2 ? Long.parseLong(args[2]) : 10L;

        var problem = FjspData.createSchedule(root, instanceName);
        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(seconds), instanceName);
        BanquetApp.printSolution("FJSP " + instanceName, solution);
    }
}
