package ai.timefold.solver.examples.banquet.app;

import java.nio.file.Path;
import java.time.Duration;

import ai.timefold.solver.examples.banquet.data.JobShopData;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

/** Runs one OR-Library or headerless job shop instance and prints its schedule. */
final class JobShopApp {

    private JobShopApp() {
    }

    /**
     * @param source the OR-Library file or the instance directory
     * @param instanceName the instance name or file name
     * @param seconds the solve time
     * @throws Exception when the instance cannot be read or solved
     */
    static void run(Path source, String instanceName, long seconds) throws Exception {
        var problem = JobShopData.createSchedule(source, instanceName);
        var solution = BanquetSolver.solve(problem, Duration.ofSeconds(seconds), instanceName);
        BanquetApp.printSolution("Job Shop " + instanceName, solution);
    }
}
