package ai.timefold.solver.examples.banquet.app;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;

import ai.timefold.solver.examples.banquet.data.BanquetData;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

/** Runs the base banquet plan and the rush-order plan, then prints both schedules. */
final class BanquetApp {

    private static final LocalTime DINNER_START = LocalTime.of(18, 0);

    private BanquetApp() {
    }

    /**
     * @param seconds the solve time per plan
     */
    static void run(long seconds) {
        var baseTitle = "基础排程：6 道菜";
        var baseSolution = BanquetSolver.solve(BanquetData.createBaseSchedule(), Duration.ofSeconds(seconds), baseTitle);
        printSolution(baseTitle, baseSolution);

        var rushTitle = "插单排程：增加丸子汤";
        var rushSolution = BanquetSolver.solve(BanquetData.createRushOrderSchedule(), Duration.ofSeconds(seconds),
                rushTitle);
        printSolution(rushTitle, rushSolution);

        System.out.printf("插单增加完工时间：%d 分钟。%n", rushSolution.getMakespan() - baseSolution.getMakespan());
    }

    static void printSolution(String title, ProductionSchedule solution) {
        System.out.printf("%n=== %s ===%n", title);
        System.out.printf("得分：%s；总工期：%d 分钟（%s 全部完成）。%n",
                solution.getScore(), solution.getMakespan(), formatMinute(solution.getMakespan()));
        var resourceList = new ArrayList<ProductionResource>();
        for (var task : solution.getTaskList()) {
            if (!resourceList.contains(task.getResource())) {
                resourceList.add(task.getResource());
            }
        }
        for (var resource : resourceList) {
            System.out.printf("%n[%s]%n", resource.getDisplayName());
            solution.getTaskList().stream()
                    .filter(task -> resource.equals(task.getResource()))
                    .sorted(Comparator.comparing(ProductionTask::getStartMinute))
                    .forEach(task -> System.out.printf("%s-%s  %-8s %-8s %s%n",
                            formatMinute(task.getStartMinute()), formatMinute(task.getEndMinute()),
                            task.getItemName(), task.getOperationName(), task.getId()));
        }
        printDeliveries(solution);
    }

    private static void printDeliveries(ProductionSchedule solution) {
        var deliveries = solution.getOrderDeliveries();
        if (deliveries.isEmpty()) {
            return;
        }
        var onTimeCount = deliveries.stream().filter(delivery -> delivery.tardinessMinutes() == 0).count();
        System.out.printf("%n[交付]%n");
        for (var delivery : deliveries) {
            var status = delivery.tardinessMinutes() == 0 ? "准时"
                    : "逾期 %d 分钟".formatted(delivery.tardinessMinutes());
            System.out.printf("%-8s 完成 %s，%s%n", delivery.order().displayName(),
                    formatMinute(delivery.completionMinute()), status);
        }
        System.out.printf("准时率：%d/%d。%n", onTimeCount, deliveries.size());
    }

    private static String formatMinute(int minute) {
        return DINNER_START.plusMinutes(minute).toString();
    }
}
