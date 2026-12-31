package ai.timefold.solver.examples.banquet;

import java.nio.file.Path;
import java.time.Duration;

/** Runs one OR-Library job shop instance and prints its schedule. */
public final class JobShopApp {

    private static final Path DEFAULT_FILE =
            Path.of("D:/morewis/应用产品部/产品管理资料/研发/VPS/算例/jobshop1.txt");

    private JobShopApp() {
    }

    /** @param args [jobshop1.txt path] [instance name, default ft06] [seconds, default 10] */
    public static void main(String[] args) throws Exception {
        var file = args.length > 0 && !args[0].isBlank() ? Path.of(args[0]) : DEFAULT_FILE;
        var instanceName = args.length > 1 && !args[1].isBlank() ? args[1] : "ft06";
        var seconds = args.length > 2 ? Long.parseLong(args[2]) : 10L;

        var problem = JobShopData.createSchedule(file, instanceName);
        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(seconds), instanceName);
        BanquetApp.printSolution("Job Shop " + instanceName, solution);
    }
}
