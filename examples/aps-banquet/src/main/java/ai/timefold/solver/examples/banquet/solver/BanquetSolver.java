package ai.timefold.solver.examples.banquet.solver;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import ai.timefold.solver.core.api.solver.Solver;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.localsearch.LocalSearchPhaseConfig;
import ai.timefold.solver.core.config.phase.PhaseConfig;
import ai.timefold.solver.core.config.phase.custom.CustomPhaseConfig;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import ai.timefold.solver.examples.banquet.construction.BanquetConstructionCommand;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;

/** Builds and runs the Timefold solver for one banana schedule problem. */
public final class BanquetSolver {

    private BanquetSolver() {
    }

    /**
     * @param problem the planning problem
     * @param spentLimit the maximum solving time
     * @return the best solution found within the time limit
     */
    public static ProductionSchedule solve(ProductionSchedule problem, Duration spentLimit) {
        return solve(problem, spentLimit, "");
    }

    /**
     * @param problem the planning problem
     * @param spentLimit the maximum solving time
     * @param label the improvement listener prefix, or an empty string for no improvement log
     * @return the best solution found within the time limit
     */
    public static ProductionSchedule solve(ProductionSchedule problem, Duration spentLimit, String label) {
        return solveProblem(problem, buildSolver(spentLimit, label, true), label);
    }

    /**
     * @param problem an initialized planning problem with pinned tasks
     * @param spentLimit the maximum solving time
     * @return the best solution found within the time limit
     */
    public static ProductionSchedule solvePinned(ProductionSchedule problem, Duration spentLimit) {
        return solvePinned(problem, spentLimit, "");
    }

    /**
     * Re-optimizes an initialized solution while keeping pinned tasks fixed.
     *
     * @param problem an initialized planning problem with pinned tasks
     * @param spentLimit the maximum solving time
     * @param label the improvement listener prefix, or an empty string for no improvement log
     * @return the best solution found within the time limit
     */
    public static ProductionSchedule solvePinned(ProductionSchedule problem, Duration spentLimit, String label) {
        return solveProblem(problem, buildSolver(spentLimit, label, false), label);
    }

    private static Solver<ProductionSchedule> buildSolver(Duration spentLimit, String label, boolean withConstruction) {
        var phases = withConstruction
                ? new PhaseConfig[] {
                        new CustomPhaseConfig().withCustomPhaseCommands(new BanquetConstructionCommand(label)),
                        new LocalSearchPhaseConfig() }
                : new PhaseConfig[] {
                        new LocalSearchPhaseConfig() };
        var solverConfig = new SolverConfig()
                .withSolutionClass(ProductionSchedule.class)
                .withEntityClasses(ProductionTask.class)
                .withConstraintProviderClass(BanquetConstraintProvider.class)
                .withRandomSeed(0L)
                .withPhases(phases)
                .withTerminationConfig(new TerminationConfig()
                        .withSpentLimit(spentLimit));
        return SolverFactory.<ProductionSchedule> create(solverConfig)
                .buildSolver();
    }

    private static ProductionSchedule solveProblem(ProductionSchedule problem, Solver<ProductionSchedule> solver,
            String label) {
        var prefix = label.isEmpty() ? "" : "[" + label + "] ";
        var improvementCount = new AtomicInteger();
        solver.addEventListener(event -> {
            if (!event.isNewBestSolutionInitialized()) {
                return;
            }
            var count = improvementCount.incrementAndGet();
            System.out.printf("%s改进 #%d：%s，总工期 %d 分钟，耗时 %d ms%n",
                    prefix, count, event.getNewBestScore(), event.getNewBestSolution().getMakespan(),
                    event.getTimeMillisSpent());
        });
        var solution = solver.solve(problem);
        System.out.printf("%s求解结束：共 %d 次改进，最终分数 %s%n", prefix, improvementCount.get(), solution.getScore());
        return solution;
    }
}
