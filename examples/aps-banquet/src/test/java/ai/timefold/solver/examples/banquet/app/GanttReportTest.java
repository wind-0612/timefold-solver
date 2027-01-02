package ai.timefold.solver.examples.banquet.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.StartTimes;
import ai.timefold.solver.examples.banquet.domain.DependencyAnchor;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.domain.ResourceCalendar;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GanttReportTest {

    @TempDir
    Path tempDir;

    @Test
    void exportsChartWithCalendarBandsAndConsistentData() throws Exception {
        var calendar = new ResourceCalendar(ProductionResource.FRYER, new int[][] { { 0, 10 }, { 100, 110 } });
        var order = new ProductionOrder("ORDER-R", "加急单", 105, 2);
        var first = new ProductionTask("T1", "加急单", "工序 1", ProductionResource.FRYER, 8, 0);
        var second = new ProductionTask("T2", "加急单", "工序 2", ProductionResource.FRYER, 8, 100);
        first.setOrder(order);
        second.setOrder(order);
        var dependency = new TaskDependency("T1-T2", "T1", DependencyAnchor.END, "T2", 0, Integer.MAX_VALUE);
        var schedule = new ProductionSchedule(List.of(first, second), List.of(dependency), StartTimes.upTo(100),
                List.of(calendar));

        var output = tempDir.resolve("charts/gantt.html");
        GanttReport.write(List.of(new GanttReport.Scenario("测试排程", schedule)), output);

        var html = Files.readString(output);
        var json = Files.readString(tempDir.resolve("charts/gantt-data.json"));
        assertThat(html).contains("<!DOCTYPE html>", "测试排程", "data-bar=\"T1\"", "data-bar=\"T2\"",
                "window-band", "自动校验结果", "schedule-data",
                "data-toolbar", "data-group=\"order\"", "data-filter-order", "data-filter-status",
                "data-zoom-range", "data-snap-toggle", "data-repair", "data-resolve",
                "data-reset", "data-export", "id=\"detail\"", "id=\"tooltip\"", "id=\"resolve-dialog\"",
                "pointerdown", "bar-resize", "GanttConstraints");
        assertThat(json).contains("\"start\":0", "\"end\":8", "\"start\":100", "\"end\":108",
                "\"windows\":[[0,10],[100,110]]", "\"totalWeightedTardiness\":6");
        assertThat(html).doesNotContain("NaN");
    }

    @Test
    void handlesTasksWithoutOrderInInteractiveControls() throws Exception {
        var task = new ProductionTask("T1", "菜品", "工序", ProductionResource.WOK, 5, 0);
        var schedule = new ProductionSchedule(List.of(task), List.of(), StartTimes.upTo(10));
        var output = tempDir.resolve("no-order.html");

        GanttReport.write(List.of(new GanttReport.Scenario("无订单任务", schedule)), output);

        var html = Files.readString(output);
        assertThat(html).contains("data-bar=\"T1\"", "未分配订单");
    }

    @Test
    void rendersMultipleScenariosWithTabs() throws Exception {
        var task = new ProductionTask("T1", "菜品", "工序", ProductionResource.WOK, 5, 0);
        var schedule = new ProductionSchedule(List.of(task), List.of(), StartTimes.upTo(10));
        var output = tempDir.resolve("multi.html");

        GanttReport.write(List.of(new GanttReport.Scenario("方案 A", schedule),
                new GanttReport.Scenario("方案 B", schedule)), output);

        var html = Files.readString(output);
        assertThat(html).contains("data-index=\"0\"", "data-index=\"1\"", "id=\"scenario-0\"", "id=\"scenario-1\"",
                "方案 A", "方案 B");
    }
}
