package ai.timefold.solver.examples.banquet;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;

/** Runs the base banquet plan and the rush-order plan, then prints both schedules. */
public final class BanquetApp {

    private static final LocalTime DINNER_START = LocalTime.of(18, 0);

    private BanquetApp() {
    }

    /** @param args command-line arguments, ignored. */
    public static void main(String[] args) {
        var baseTitle = "基础排程：6 道菜";
        var baseSolution = BanquetSolver.solve(BanquetData.createBaseSchedule(), Duration.ofSeconds(5), baseTitle);
        printSolution(baseTitle, baseSolution);

        var rushTitle = "插单排程：增加丸子汤";
        var rushSolution = BanquetSolver.solve(BanquetData.createRushOrderSchedule(), Duration.ofSeconds(5), rushTitle);
        printSolution(rushTitle, rushSolution);

        System.out.printf("插单增加完工时间：%d 分钟。%n", rushSolution.getMakespan() - baseSolution.getMakespan());
    }

    static void printSolution(String title, BanquetSchedule solution) {
        System.out.printf("%n=== %s ===%n", title);
        System.out.printf("得分：%s；总工期：%d 分钟（%s 全部完成）。%n",
                solution.getScore(), solution.getMakespan(), formatMinute(solution.getMakespan()));
        var resourceList = new ArrayList<KitchenResource>();
        for (var task : solution.getTaskList()) {
            if (!resourceList.contains(task.getResource())) {
                resourceList.add(task.getResource());
            }
        }
        for (var resource : resourceList) {
            System.out.printf("%n[%s]%n", resource.getDisplayName());
            solution.getTaskList().stream()
                    .filter(task -> resource.equals(task.getResource()))
                    .sorted(Comparator.comparing(CookingTask::getStartMinute))
                    .forEach(task -> System.out.printf("%s-%s  %-8s %-8s %s%n",
                            formatMinute(task.getStartMinute()), formatMinute(task.getEndMinute()),
                            task.getDishName(), task.getOperationName(), task.getId()));
        }
    }

    private static String formatMinute(int minute) {
        return DINNER_START.plusMinutes(minute).toString();
    }
}
