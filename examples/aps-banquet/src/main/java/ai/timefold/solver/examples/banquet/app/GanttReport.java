package ai.timefold.solver.examples.banquet.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;
import ai.timefold.solver.examples.banquet.domain.ResourceCalendar;

/**
 * Exports solved production schedules as a self-contained interactive HTML resource Gantt chart,
 * plus a machine-readable JSON companion file.
 * <p>
 * The chart supports drag-to-reschedule, timeline zoom, filtering, grouping, task details,
 * and a live JavaScript consistency check.
 */
public final class GanttReport {

    private static final String[] BAR_COLORS = {
            "#0969da", "#1a7f37", "#cf222e", "#8250df", "#bf3989", "#9a6700", "#0e7490", "#57606a"
    };

    private GanttReport() {
    }

    /**
     * @param title the scenario title
     * @param schedule the solved schedule
     */
    public record Scenario(String title, ProductionSchedule schedule) {
    }

    /**
     * @param scenarios the scenarios to render
     * @param output the HTML output path
     * @throws IOException when the output cannot be written
     */
    public static void write(List<Scenario> scenarios, Path output) throws IOException {
        var parent = output.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(output, renderHtml(scenarios), StandardCharsets.UTF_8);
        var jsonName = output.getFileName().toString().replaceFirst("\\.html?$", "") + "-data.json";
        var jsonPath = output.resolveSibling(jsonName);
        Files.writeString(jsonPath, renderJson(scenarios), StandardCharsets.UTF_8);
    }

    /** @return the self-contained interactive HTML chart for the given scenarios. */
    public static String renderHtml(List<Scenario> scenarios) {
        var html = new StringBuilder();
        html.append("<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head>\n<meta charset=\"utf-8\">\n");
        html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n");
        html.append("<title>APS 资源甘特图 · 交互排程</title>\n<style>\n");
        html.append(readResource("gantt-interactive.css"));
        html.append("</style>\n</head>\n<body>\n");
        html.append("<h1>APS 资源甘特图 · 交互排程</h1>\n");
        html.append("<p class=\"sub\">按资源泳道展示每道工序的开始/结束时刻、订单交期与工作窗口；支持拖拽调整、时间轴缩放、筛选分组与实时约束校验。</p>\n");
        html.append("<section class=\"card check-card\"><div class=\"check-head\"><h2>自动校验结果</h2>");
        html.append("<span class=\"badge pass\" id=\"validation-summary\">校验中</span>");
        html.append("<button class=\"btn\" type=\"button\" id=\"validation-toggle\" aria-expanded=\"false\">展开详情</button>");
        html.append("</div><div id=\"validation\" hidden></div></section>\n");
        html.append("<nav class=\"tabs\" role=\"tablist\">\n");
        for (var i = 0; i < scenarios.size(); i++) {
            html.append("<button class=\"tab\" role=\"tab\" data-index=\"").append(i)
                    .append("\" aria-selected=\"").append(i == 0 ? "true" : "false").append("\">")
                    .append(escape(scenarios.get(i).title())).append("</button>\n");
        }
        html.append("</nav>\n");

        for (var i = 0; i < scenarios.size(); i++) {
            appendScenario(html, scenarios.get(i), i);
        }
        html.append("<div class=\"detail-backdrop\" id=\"detail-backdrop\"></div>\n");
        html.append(
                "<aside class=\"detail\" id=\"detail\" role=\"dialog\" aria-modal=\"true\" aria-label=\"任务详情\" aria-hidden=\"true\">\n");
        html.append(
                "<div class=\"detail-head\"><div><h3 id=\"detail-title\"></h3><div class=\"sub\" id=\"detail-sub\"></div></div>");
        html.append("<button class=\"btn icon\" id=\"detail-close\" aria-label=\"关闭详情\">×</button></div>\n");
        html.append("<div class=\"detail-body\" id=\"detail-body\"></div>\n");
        html.append("<div class=\"detail-actions\" id=\"detail-actions\"></div>\n</aside>\n");
        html.append("<div class=\"tooltip\" id=\"tooltip\" role=\"tooltip\"></div>\n");
        html.append("<div class=\"toast\" id=\"toast\" role=\"status\" aria-live=\"polite\"></div>\n");
        html.append("<div class=\"detail-backdrop\" id=\"resolve-backdrop\"></div>\n");
        html.append(
                "<div class=\"resolve-dialog\" id=\"resolve-dialog\" role=\"dialog\" aria-label=\"提交重求解\" aria-hidden=\"true\">\n");
        html.append("<div class=\"detail-head\"><div><h3>提交求解器重排</h3>");
        html.append("<div class=\"sub\">固定已调整任务，其余任务由 Timefold 重新优化</div></div>");
        html.append("<button class=\"btn icon\" id=\"resolve-close\" aria-label=\"关闭\">×</button></div>\n");
        html.append("<div class=\"detail-body\"><p class=\"sub\" id=\"resolve-summary\"></p>");
        html.append("<pre class=\"command\" id=\"resolve-command\"></pre>");
        html.append("<p class=\"check-note\">下载请求文件后，在项目根目录执行以上命令；新甘特图会写入指定输出文件。</p></div>\n");
        html.append("<div class=\"detail-actions\"><button class=\"btn primary\" id=\"resolve-download\">下载请求文件</button>");
        html.append("<button class=\"btn\" id=\"resolve-copy\">复制命令</button></div>\n</div>\n");
        html.append("<script id=\"schedule-data\" type=\"application/json\">")
                .append(renderJson(scenarios)).append("</script>\n");
        html.append("<script>\n").append(readResource("gantt-constraints.js")).append("\n</script>\n");
        html.append("<script>\n").append(readResource("gantt-interactive.js")).append("\n</script>\n</body>\n</html>\n");
        return html.toString();
    }

    private static String readResource(String name) {
        try (var stream = GanttReport.class.getResourceAsStream(name)) {
            if (stream == null) {
                throw new IllegalStateException("Missing Gantt resource: " + name);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read Gantt resource: " + name, e);
        }
    }

    private static void appendScenario(StringBuilder html, Scenario scenario, int index) {
        var schedule = scenario.schedule();
        var tasks = schedule.getTaskList();
        var resources = new LinkedHashMap<ProductionResource, List<ProductionTask>>();
        for (var task : tasks) {
            resources.computeIfAbsent(task.getResource(), ignored -> new ArrayList<>()).add(task);
        }
        var orderedResources = new ArrayList<>(resources.keySet());
        orderedResources.sort(Comparator.comparing(ProductionResource::getDisplayName));
        var maxEnd = Math.max(10, schedule.getMakespan());
        var horizon = maxEnd + 5;
        var step = horizon <= 60 ? 10 : horizon <= 120 ? 20 : 30;
        var colorByOrder = new LinkedHashMap<String, String>();
        var colorIndex = 0;
        for (var order : schedule.getOrderList()) {
            colorByOrder.put(order.id(), BAR_COLORS[colorIndex++ % BAR_COLORS.length]);
        }

        html.append("<section class=\"scenario").append(index == 0 ? " active" : "")
                .append("\" id=\"scenario-").append(index).append("\">\n");
        html.append("<div class=\"card\">\n<h2>").append(escape(scenario.title())).append("</h2>\n");
        var deliveries = schedule.getOrderDeliveries();
        var onTime = deliveries.stream().filter(d -> d.tardinessMinutes() == 0).count();
        html.append("<div class=\"kpi\">");
        appendKpi(html, "求解分数", schedule.getScore() == null ? "-" : schedule.getScore().toString());
        appendKpi(html, "makespan", "总工期", schedule.getMakespan() + " 分钟");
        appendKpi(html, "onTime", "准时订单", onTime + " / " + deliveries.size());
        appendKpi(html, "tardiness", "加权逾期", schedule.getTotalWeightedTardiness() + " 分钟");
        html.append("</div>\n");
        appendToolbar(html, index);
        html.append("<div class=\"gantt-scroll\">\n<div class=\"gantt\">\n");

        html.append("<div class=\"row axis-row\"><div class=\"lane-label\">资源 / 分钟</div><div class=\"axis\">");
        for (var minute = 0; minute <= horizon; minute += step) {
            var left = percent(minute, horizon);
            html.append("<div class=\"tick\" style=\"left:").append(left).append("%\"></div>");
            html.append("<div class=\"tick-label\" style=\"left:").append(left).append("%\">")
                    .append(minute).append("</div>");
        }
        html.append("</div></div>\n");

        for (var resource : orderedResources) {
            html.append("<div class=\"row\"><div class=\"lane-label\">").append(escape(resource.getDisplayName()))
                    .append("</div><div class=\"lane-track\">");
            var windows = calendarWindows(schedule, resource);
            if (windows != null) {
                for (var window : windows) {
                    var start = Math.min(horizon, window[0]);
                    var end = Math.min(horizon, window[1]);
                    if (end > start) {
                        html.append("<div class=\"window-band\" style=\"left:").append(percent(start, horizon))
                                .append("%;width:").append(percent(end - start, horizon)).append("%\"></div>");
                    }
                }
            }
            for (var task : resources.get(resource)) {
                var start = task.getStartMinute() == null ? 0 : task.getStartMinute();
                var duration = task.getDurationMinutes();
                var color = colorByOrder.getOrDefault(task.getOrder() == null ? "" : task.getOrder().id(),
                        "#57606a");
                var tooltip = "%s · %s [%d, %d)".formatted(task.getItemName(), task.getOperationName(),
                        start, start + duration);
                html.append("<div class=\"bar\" data-bar=\"").append(escape(task.getId()))
                        .append("\" data-scenario=\"").append(index).append("\" tabindex=\"0\" title=\"")
                        .append(escape(tooltip)).append("\" style=\"left:")
                        .append(percent(start, horizon)).append("%;width:")
                        .append(percent(duration, horizon)).append("%;background:")
                        .append(color).append("\"><div class=\"bar-resize\" title=\"拖动右边缘调整工期\"></div>")
                        .append("<span class=\"bar-text\">")
                        .append(escape(task.getItemName())).append(" / ").append(escape(task.getOperationName()))
                        .append("</span></div>");
            }
            html.append("</div></div>\n");
        }
        html.append("</div>\n</div>\n");

        var earliestDue = schedule.getOrderList().stream().mapToInt(ProductionOrder::dueMinute).min().orElse(-1);
        if (earliestDue >= 0 && earliestDue <= horizon) {
            html.append("<p class=\"sub\">最早交期：").append(earliestDue)
                    .append(" 分钟（虚线；无日历时所有资源 24x7 可用）</p>\n");
        }
        html.append("<div class=\"table-title\">订单交付</div>\n");
        html.append("<table><thead><tr><th>订单</th><th>完成时刻</th><th>交期</th><th>状态</th></tr></thead><tbody>\n");
        for (var delivery : deliveries) {
            var status = delivery.tardinessMinutes() == 0 ? "准时"
                    : "逾期 " + delivery.tardinessMinutes() + " 分钟";
            html.append("<tr><td>").append(escape(delivery.order().displayName())).append("</td><td>")
                    .append(delivery.completionMinute()).append(" 分钟</td><td>")
                    .append(delivery.order().dueMinute()).append(" 分钟</td><td>")
                    .append(escape(status)).append("</td></tr>\n");
        }
        html.append("</tbody></table>\n</div></section>\n");
    }

    private static void appendToolbar(StringBuilder html, int index) {
        html.append("<div class=\"toolbar\" data-toolbar>\n");
        html.append("<div class=\"tool-group\"><span class=\"tool-label\">分组</span>");
        html.append("<button class=\"btn\" type=\"button\" data-group=\"resource\" aria-pressed=\"true\">按资源</button>");
        html.append("<button class=\"btn\" type=\"button\" data-group=\"order\" aria-pressed=\"false\">按订单</button></div>\n");
        html.append("<div class=\"tool-group\"><label class=\"tool-label\" for=\"filter-order-").append(index)
                .append("\">订单</label><select class=\"select\" id=\"filter-order-").append(index)
                .append("\" data-filter-order><option value=\"\">全部订单</option></select></div>\n");
        html.append("<div class=\"tool-group\"><label class=\"tool-label\" for=\"filter-status-").append(index)
                .append("\">状态</label><select class=\"select\" id=\"filter-status-").append(index)
                .append("\" data-filter-status><option value=\"all\">全部任务</option>")
                .append("<option value=\"ontime\">准时任务</option>")
                .append("<option value=\"late\">逾期任务</option>")
                .append("<option value=\"conflict\">存在冲突</option></select></div>\n");
        html.append("<div class=\"tool-group\"><span class=\"tool-label\">缩放</span>");
        html.append("<button class=\"btn icon\" type=\"button\" data-zoom-out aria-label=\"缩小时间轴\">−</button>");
        html.append("<input class=\"zoom-range\" type=\"range\" min=\"1\" max=\"4\" step=\"0.25\" value=\"1\" ")
                .append("data-zoom-range aria-label=\"时间轴缩放比例\">");
        html.append("<button class=\"btn icon\" type=\"button\" data-zoom-in aria-label=\"放大时间轴\">+</button>");
        html.append("<span class=\"zoom-value\" data-zoom-value>100%</span></div>\n");
        html.append(
                "<div class=\"tool-group\"><button class=\"btn\" type=\"button\" data-snap-toggle aria-pressed=\"true\">约束吸附：开</button>");
        html.append("<button class=\"btn\" type=\"button\" data-repair>一键修复冲突</button>");
        html.append("<button class=\"btn\" type=\"button\" data-reset>恢复求解结果</button>");
        html.append("<button class=\"btn\" type=\"button\" data-export>导出调整数据</button>");
        html.append("<button class=\"btn primary\" type=\"button\" data-resolve>提交重求解</button></div>\n");
        html.append("</div>\n");
        html.append("<p class=\"hint\"><strong>交互提示：</strong>默认开启约束吸附，拖到冲突位置会自动吸附到最近可行时刻；")
                .append("关闭吸附可试算冲突并「一键修复」；点击任务查看详情与固定状态；支持键盘方向键与触屏双指缩放。</p>\n");
    }

    private static void appendKpi(StringBuilder html, String label, String value) {
        appendKpi(html, null, label, value);
    }

    private static void appendKpi(StringBuilder html, String key, String label, String value) {
        html.append("<div class=\"kpi-item\">").append(escape(label)).append("<strong");
        if (key != null) {
            html.append(" data-kpi=\"").append(escape(key)).append("\"");
        }
        html.append(">").append(escape(value)).append("</strong></div>");
    }

    private static int[][] calendarWindows(ProductionSchedule schedule, ProductionResource resource) {
        for (var calendar : schedule.getCalendarList()) {
            if (calendar.resource().equals(resource)) {
                return calendar.windows();
            }
        }
        return null;
    }

    private static String percent(int minute, int horizon) {
        return "%.3f".formatted(100.0 * minute / horizon);
    }

    /** @return the machine-readable JSON payload of all scenarios. */
    public static String renderJson(List<Scenario> scenarios) {
        var json = new StringBuilder("{\"scenarios\":[\n");
        for (var index = 0; index < scenarios.size(); index++) {
            var scenario = scenarios.get(index);
            var schedule = scenario.schedule();
            var tasks = schedule.getTaskList();
            var horizon = Math.max(10, schedule.getMakespan()) + 5;
            var resources = new LinkedHashMap<ProductionResource, List<ProductionTask>>();
            for (var task : tasks) {
                resources.computeIfAbsent(task.getResource(), ignored -> new ArrayList<>()).add(task);
            }
            if (index > 0) {
                json.append(",\n");
            }
            json.append("{\"index\":").append(index).append(",\"title\":")
                    .append(quote(scenario.title())).append(",\"horizon\":").append(horizon)
                    .append(",\"makespan\":").append(schedule.getMakespan())
                    .append(",\"totalWeightedTardiness\":").append(schedule.getTotalWeightedTardiness())
                    .append(",\"resources\":[");
            var firstResource = true;
            for (var resource : resources.keySet()) {
                if (!firstResource) {
                    json.append(',');
                }
                firstResource = false;
                json.append("{\"id\":").append(quote(resource.id()))
                        .append(",\"name\":").append(quote(resource.getDisplayName())).append('}');
            }
            json.append("],\"orders\":[");
            var firstOrder = true;
            for (var order : schedule.getOrderList()) {
                if (!firstOrder) {
                    json.append(',');
                }
                firstOrder = false;
                json.append("{\"id\":").append(quote(order.id()))
                        .append(",\"name\":").append(quote(order.displayName()))
                        .append(",\"due\":").append(order.dueMinute())
                        .append(",\"weight\":").append(order.weight()).append('}');
            }
            json.append("],\"tasks\":[");
            for (var i = 0; i < tasks.size(); i++) {
                var task = tasks.get(i);
                if (i > 0) {
                    json.append(',');
                }
                var start = task.getStartMinute() == null ? 0 : task.getStartMinute();
                json.append("{\"id\":").append(quote(task.getId()))
                        .append(",\"dish\":").append(quote(task.getItemName()))
                        .append(",\"operation\":").append(quote(task.getOperationName()))
                        .append(",\"resource\":").append(quote(task.getResource().id()))
                        .append(",\"start\":").append(start)
                        .append(",\"end\":").append(start + task.getDurationMinutes())
                        .append(",\"duration\":").append(task.getDurationMinutes())
                        .append(",\"order\":").append(task.getOrder() == null ? "null" : quote(task.getOrder().id()))
                        .append('}');
            }
            json.append("],\"dependencies\":[");
            var dependencies = schedule.getDependencyList();
            for (var i = 0; i < dependencies.size(); i++) {
                var dependency = dependencies.get(i);
                if (i > 0) {
                    json.append(',');
                }
                json.append("{\"id\":").append(quote(dependency.id()))
                        .append(",\"from\":").append(quote(dependency.predecessorId()))
                        .append(",\"to\":").append(quote(dependency.successorId()))
                        .append(",\"anchor\":").append(quote(dependency.predecessorAnchor().name()))
                        .append(",\"minDelay\":").append(dependency.minimumDelay())
                        .append(",\"maxDelay\":").append(dependency.maximumDelay()).append('}');
            }
            json.append("],\"calendars\":[");
            var calendars = schedule.getCalendarList();
            for (var i = 0; i < calendars.size(); i++) {
                if (i > 0) {
                    json.append(',');
                }
                appendCalendar(json, calendars.get(i));
            }
            json.append("]}");
        }
        return json.append("\n]}\n").toString();
    }

    private static void appendCalendar(StringBuilder json, ResourceCalendar calendar) {
        json.append("{\"resource\":").append(quote(calendar.resource().id())).append(",\"windows\":[");
        var windows = calendar.windows();
        for (var i = 0; i < windows.length; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('[').append(windows[i][0]).append(',').append(windows[i][1]).append(']');
        }
        json.append("]}");
    }

    private static String quote(String value) {
        var builder = new StringBuilder("\"");
        for (var i = 0; i < value.length(); i++) {
            var ch = value.charAt(i);
            switch (ch) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        builder.append("\\u%04x".formatted((int) ch));
                    } else {
                        builder.append(ch);
                    }
                }
            }
        }
        return builder.append('"').toString();
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
