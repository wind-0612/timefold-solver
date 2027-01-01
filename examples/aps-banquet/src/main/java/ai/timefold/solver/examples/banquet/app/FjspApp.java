package ai.timefold.solver.examples.banquet.app;

import java.nio.file.Path;
import java.time.Duration;

import ai.timefold.solver.examples.banquet.data.FjspData;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

/** Runs one FJSP instance and prints its schedule. */
final class FjspApp {

    private FjspApp() {
    }

    /**
     * @param root the instance root directory
     * @param instanceName the relative instance path
     * @param seconds the solve time
     * @throws Exception when the instance cannot be read or solved
     */
    static void run(Path root, String instanceName, long seconds) throws Exception {
        var problem = FjspData.createSchedule(root, instanceName);
        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(seconds), instanceName);
        BanquetApp.printSolution("FJSP " + instanceName, solution);
    }
}
