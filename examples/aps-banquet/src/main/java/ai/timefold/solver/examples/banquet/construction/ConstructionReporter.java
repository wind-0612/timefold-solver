package ai.timefold.solver.examples.banquet.construction;

import ai.timefold.solver.examples.banquet.common.ScheduleObjective;

/** Prints construction progress when a non-empty label is configured. */
final class ConstructionReporter {

    private final String prefix;
    private final boolean enabled;

    /**
     * @param label the instance label, or an empty string to disable the log
     */
    ConstructionReporter(String label) {
        prefix = label.isEmpty() ? "" : "[" + label + "] ";
        enabled = !label.isEmpty();
    }

    /**
     * @param count the improvement number
     * @param makespan the improved makespan
     */
    void improvement(int count, int makespan) {
        if (enabled) {
            System.out.printf("%s构造改进 #%d：总工期 %d 分钟%n", prefix, count, makespan);
        }
    }

    /**
     * @param count the total number of improvements
     * @param makespan the best makespan
     */
    void finished(int count, int makespan) {
        finished(count, new ScheduleObjective(0, makespan));
    }

    /**
     * @param count the total number of improvements
     * @param objective the best objective
     */
    void finished(int count, ScheduleObjective objective) {
        if (enabled) {
            System.out.printf("%s构造阶段结束：共 %d 次改进，加权逾期 %d，总工期 %d 分钟%n", prefix, count,
                    objective.weightedTardiness(), objective.makespan());
        }
    }
}
