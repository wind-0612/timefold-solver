package ai.timefold.solver.examples.banquet.construction;

import java.util.ArrayList;

import ai.timefold.solver.core.api.solver.phase.PhaseCommand;
import ai.timefold.solver.core.api.solver.phase.PhaseCommandContext;
import ai.timefold.solver.core.preview.api.move.Move;
import ai.timefold.solver.core.preview.api.move.builtin.Moves;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;

/**
 * Constructs a compact schedule by searching resource task orders
 * and propagating dependency and resource timing bounds.
 * <p>
 * A solution is encoded as one task sequence per resource.
 * A pure job shop starts from Giffler-Thompson active schedules and improves them with
 * critical-block tabu search. Other models use steepest-descent 2-opt with iterated local search.
 */
public final class BanquetConstructionCommand implements PhaseCommand<ProductionSchedule> {

    private final String label;

    public BanquetConstructionCommand() {
        this("");
    }

    /**
     * @param label the instance label for progress logs, or an empty string for no log
     */
    public BanquetConstructionCommand(String label) {
        this.label = label;
    }

    @Override
    public void changeWorkingSolution(PhaseCommandContext<ProductionSchedule> context) {
        var solution = context.getWorkingSolution();
        var model = ConstructionModel.from(solution);
        var reporter = new ConstructionReporter(label);
        var result = model.jobChains != null
                ? JobShopConstruction.run(model, reporter, context::isPhaseTerminated)
                : IteratedLocalSearchConstruction.run(model, reporter, context::isPhaseTerminated);
        reporter.finished(result.improvementCount(), result.objective());
        if (result.makespan() == Integer.MAX_VALUE) {
            throw new IllegalStateException("No feasible resource order found.");
        }
        applyResult(context, model, result);
    }

    private static void applyResult(PhaseCommandContext<ProductionSchedule> context, ConstructionModel model,
            ConstructionResult result) {
        var tasks = context.getWorkingSolution().getTaskList();
        var taskMetaModel = context.getSolutionMetaModel().genuineEntity(ProductionTask.class);
        var startMinuteVariableMetaModel = taskMetaModel.basicVariable("startMinute", Integer.class);
        var resourceVariableMetaModel = taskMetaModel.basicVariable("resource", ProductionResource.class);
        var moves = new ArrayList<Move<ProductionSchedule>>();
        for (var i = 0; i < model.taskCount; i++) {
            if (!Integer.valueOf(result.starts()[i]).equals(tasks.get(i).getStartMinute())) {
                moves.add(Moves.change(startMinuteVariableMetaModel, tasks.get(i), result.starts()[i]));
            }
            if (result.resources()[i] != model.resources[i]) {
                moves.add(Moves.change(resourceVariableMetaModel, tasks.get(i),
                        model.resourceAt(result.resources()[i])));
            }
        }
        context.execute(Moves.compose(moves));
    }
}
