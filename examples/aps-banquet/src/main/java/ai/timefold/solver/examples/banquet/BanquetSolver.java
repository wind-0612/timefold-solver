package ai.timefold.solver.examples.banquet;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.localsearch.LocalSearchPhaseConfig;
import ai.timefold.solver.core.config.phase.custom.CustomPhaseConfig;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;

final class BanquetSolver {

    private BanquetSolver() {
    }

    static BanquetSchedule solve(BanquetSchedule problem, Duration spentLimit) {
        return solve(problem, spentLimit, "");
    }

    static BanquetSchedule solve(BanquetSchedule problem, Duration spentLimit, String label) {
        var solverConfig = new SolverConfig()
                .withSolutionClass(BanquetSchedule.class)
                .withEntityClasses(CookingTask.class)
                .withConstraintProviderClass(BanquetConstraintProvider.class)
                .withRandomSeed(0L)
                .withPhases(
                        new CustomPhaseConfig().withCustomPhaseCommands(new BanquetConstructionCommand(label)),
                        new LocalSearchPhaseConfig())
                .withTerminationConfig(new TerminationConfig()
                        .withSpentLimit(spentLimit));
        var solver = SolverFactory.<BanquetSchedule> create(solverConfig)
                .buildSolver();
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
        System.out.printf("%s求解结束：共 %d 次改进，最终分数 %s%n",
                prefix, improvementCount.get(), solution.getScore());
        return solution;
    }
}
