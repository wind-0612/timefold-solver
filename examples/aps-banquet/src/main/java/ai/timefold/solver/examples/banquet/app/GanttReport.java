package ai.timefold.solver.examples.banquet.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import ai.timefold.solver.examples.banquet.domain.BanquetSchedule;
import ai.timefold.solver.examples.banquet.domain.CookingTask;
import ai.timefold.solver.examples.banquet.domain.KitchenResource;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ResourceCalendar;

/**
 * Exports solved banquet schedules as a self-contained HTML resource Gantt chart with a
 * built-in JavaScript consistency check, plus a machine-readable JSON companion file.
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
    public record Scenario(String title, BanquetSchedule schedule) {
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

    /** @return the self-contained HTML chart for the given scenarios. */
    public static String renderHtml(List<Scenario> scenarios) {
        var html = new StringBuilder();
        html.append("<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head>\n<meta charset=\"utf-8\">\n");
        html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n");
        html.append("<title>APS 资源甘特图 · 排产结果</title>\n<style>\n");
        html.append("""
                :root {
                  --bg: #f6f8fa; --surface: #ffffff; --border: #d0d7de;
                  --fg: #1f2328; --muted: #5f6c82; --accent: #0969da;
                  --pass-bg: #dafbe1; --pass-fg: #1a7f37;
                  --fail-bg: #ffebe9; --fail-fg: #cf222e;
                  --window-bg: #ddf4ff; --track-bg: #f0f3f6;
                  --lane-w: 148px; --bar-h: 30px;
                }
                * { box-sizing: border-box; }
                body { margin: 0; padding: 24px; background: var(--bg); color: var(--fg);
                  font: 14px/1.5 system-ui, -apple-system, "Microsoft YaHei", sans-serif; }
                h1 { font-size: 22px; margin: 0 0 4px; }
                h2 { font-size: 16px; margin: 0 0 12px; }
                .sub { color: var(--muted); font-size: 13px; }
                .card { background: var(--surface); border: 1px solid var(--border);
                  border-radius: 8px; padding: 16px 20px; margin-bottom: 16px; }
                .tabs { display: flex; gap: 8px; margin-bottom: 16px; }
                .tab { border: 1px solid var(--border); background: var(--surface); color: var(--fg);
                  padding: 7px 16px; border-radius: 6px; cursor: pointer; font: inherit; font-weight: 600; }
                .tab[aria-selected="true"] { background: var(--accent); color: #ffffff; border-color: var(--accent); }
                .scenario { display: none; }
                .scenario.active { display: block; }
                .kpi { display: flex; flex-wrap: wrap; gap: 24px; margin: 8px 0 16px; }
                .kpi-item { font-size: 13px; color: var(--muted); }
                .kpi-item strong { display: block; font-size: 20px; color: var(--fg); font-weight: 700; }
                .gantt { border: 1px solid var(--border); border-radius: 6px; overflow: hidden; }
                .row { display: flex; border-bottom: 1px solid var(--border); }
                .row:last-child { border-bottom: 0; }
                .lane-label { width: var(--lane-w); min-width: var(--lane-w); padding: 0 12px;
                  display: flex; align-items: center; background: var(--surface);
                  border-right: 1px solid var(--border); font-weight: 600; font-size: 13px; }
                .axis-row { height: 34px; background: var(--surface); }
                .lane-track { position: relative; flex: 1; height: 46px; background: var(--track-bg); }
                .axis { position: relative; flex: 1; }
                .tick { position: absolute; top: 0; bottom: 0; border-left: 1px solid var(--border); }
                .tick-label { position: absolute; top: 8px; transform: translateX(3px);
                  font-size: 11px; color: var(--muted); white-space: nowrap; }
                .window-band { position: absolute; top: 0; bottom: 0; background: var(--window-bg); }
                .bar { position: absolute; top: 8px; height: var(--bar-h); border-radius: 4px;
                  color: #ffffff; font-size: 11px; font-weight: 600; padding: 0 6px;
                  display: flex; align-items: center; overflow: hidden; white-space: nowrap;
                  text-overflow: ellipsis; border: 1px solid rgba(0,0,0,0.12); }
                .due-line { position: absolute; top: 0; bottom: 0; border-left: 2px dashed var(--fail-fg); }
                .due-tag { position: absolute; top: 2px; transform: translateX(-100%);
                  padding: 0 4px; font-size: 10px; color: var(--fail-fg); background: var(--surface);
                  white-space: nowrap; }
                .table-title { font-size: 14px; font-weight: 700; margin: 18px 0 8px; }
                table { width: 100%; border-collapse: collapse; font-size: 13px; }
                th, td { text-align: left; padding: 7px 10px; border-bottom: 1px solid var(--border); }
                th { color: var(--muted); font-weight: 600; background: var(--bg); }
                .badge { display: inline-block; padding: 1px 8px; border-radius: 10px; font-size: 12px; font-weight: 600; }
                .badge.pass { background: var(--pass-bg); color: var(--pass-fg); }
                .badge.fail { background: var(--fail-bg); color: var(--fail-fg); }
                .check-row { display: flex; align-items: center; gap: 10px; padding: 4px 0; font-size: 13px; }
                .check-name { min-width: 230px; }
                .check-detail { color: var(--muted); font-size: 12px; }
                """);
        html.append("</style>\n</head>\n<body>\n");
        html.append("<h1>APS 资源甘特图 · 排产结果</h1>\n");
        html.append("<p class=\"sub\">按资源泳道展示每道工序的开始/结束时刻、订单交期与工作窗口；页面加载时自动校验图表与数据一致性。</p>\n");
        html.append("<section class=\"card\"><h2>自动校验结果</h2><div id=\"validation\"></div></section>\n");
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
        html.append("<script id=\"schedule-data\" type=\"application/json\">")
                .append(renderJson(scenarios)).append("</script>\n");
        html.append("<script>\n");
        html.append("""
                const DATA = JSON.parse(document.getElementById('schedule-data').textContent);
                const esc = s => String(s).replace(/[&<"]/g, c => ({'&':'&amp;','<':'&lt;','"':'&quot;'}[c]));
                const badge = ok => `<span class="badge ${ok ? 'pass' : 'fail'}">${ok ? '通过' : '失败'}</span>`;
                const checkRow = (name, errors) => `<div class="check-row">${badge(errors.length === 0)}` +
                  `<span class="check-name">${esc(name)}</span>` +
                  `<span class="check-detail">${errors.length ? esc(errors.slice(0, 3).join('；')) : '无异常'}</span></div>`;

                function validate(scenario) {
                  const tasks = scenario.tasks, byId = new Map(tasks.map(t => [t.id, t]));
                  const overlap = [], windowErrors = [], depErrors = [], barErrors = [];
                  for (const res of scenario.resources) {
                    const list = tasks.filter(t => t.resource === res.id).sort((a, b) => a.start - b.start);
                    for (let i = 1; i < list.length; i++) {
                      if (list[i - 1].end > list[i].start) {
                        overlap.push(`${list[i - 1].id} 与 ${list[i].id} 在 ${res.name} 重叠`);
                      }
                    }
                  }
                  const windows = new Map(scenario.calendars.map(c => [c.resource, c.windows]));
                  for (const t of tasks) {
                    const ws = windows.get(t.resource);
                    if (!ws) continue;
                    const fits = ws.some(([s, e]) => t.start >= s && t.end <= e);
                    if (!fits) windowErrors.push(`${t.id} [${t.start},${t.end}) 超出工作窗口`);
                    const el = document.querySelector(`[data-bar="${CSS.escape(t.id)}"][data-scenario="${scenario.index}"]`);
                    if (!el) { barErrors.push(`缺少条形 ${t.id}`); continue; }
                    const left = parseFloat(el.style.left), width = parseFloat(el.style.width);
                    const expectedLeft = t.start / scenario.horizon * 100;
                    const expectedWidth = (t.end - t.start) / scenario.horizon * 100;
                    if (Math.abs(left - expectedLeft) > 0.05 || Math.abs(width - expectedWidth) > 0.05) {
                      barErrors.push(`${t.id} 坐标与数据不符`);
                    }
                  }
                  for (const d of scenario.dependencies) {
                    const from = byId.get(d.from), to = byId.get(d.to);
                    if (!from || !to) continue;
                    const anchor = d.anchor === 'START' ? from.start : from.end;
                    const delay = to.start - anchor;
                    if (delay < d.minDelay || (d.maxDelay < 2147483647 && delay > d.maxDelay)) {
                      depErrors.push(`${d.id} 延迟 ${delay} 超出 [${d.minDelay},${d.maxDelay}]`);
                    }
                  }
                  let tardiness = 0;
                  for (const o of scenario.orders) {
                    const ends = tasks.filter(t => t.order === o.id).map(t => t.end);
                    const completion = ends.length ? Math.max(...ends) : 0;
                    tardiness += Math.max(0, completion - o.due) * o.weight;
                  }
                  const tardinessOk = tardiness === scenario.totalWeightedTardiness;
                  return [
                    checkRow('同资源任务无重叠', overlap),
                    checkRow('任务落在工作窗口内', windowErrors),
                    checkRow('工序依赖延迟满足', depErrors),
                    checkRow('条形坐标与数据一致', barErrors),
                    checkRow(`交期逾期统计一致（加权逾期 ${tardiness}）`, tardinessOk ? [] : ['逾期统计与数据不符'])
                  ].join('');
                }
                document.getElementById('validation').innerHTML = DATA.scenarios.map(s =>
                  `<div style="margin-bottom:10px"><strong>${esc(s.title)}</strong></div>` + validate(s)).join('');
                document.querySelectorAll('.tab').forEach(tab => tab.addEventListener('click', () => {
                  document.querySelectorAll('.tab').forEach(t => t.setAttribute('aria-selected', 'false'));
                  tab.setAttribute('aria-selected', 'true');
                  document.querySelectorAll('.scenario').forEach(s => s.classList.remove('active'));
                  document.getElementById('scenario-' + tab.dataset.index).classList.add('active');
                }));
                """);
        html.append("</script>\n</body>\n</html>\n");
        return html.toString();
    }

    private static void appendScenario(StringBuilder html, Scenario scenario, int index) {
        var schedule = scenario.schedule();
        var tasks = schedule.getTaskList();
        var resources = new LinkedHashMap<KitchenResource, List<CookingTask>>();
        for (var task : tasks) {
            resources.computeIfAbsent(task.getResource(), ignored -> new ArrayList<>()).add(task);
        }
        var orderedResources = new ArrayList<>(resources.keySet());
        orderedResources.sort(Comparator.comparing(KitchenResource::getDisplayName));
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
        appendKpi(html, "总工期", schedule.getMakespan() + " 分钟");
        appendKpi(html, "准时订单", onTime + " / " + deliveries.size());
        appendKpi(html, "加权逾期", schedule.getTotalWeightedTardiness() + " 分钟");
        html.append("</div>\n<div class=\"gantt\">\n");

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
                var tooltip = "%s · %s [%d, %d)".formatted(task.getDishName(), task.getOperationName(),
                        start, start + duration);
                html.append("<div class=\"bar\" data-bar=\"").append(escape(task.getId()))
                        .append("\" data-scenario=\"").append(index).append("\" title=\"")
                        .append(escape(tooltip)).append("\" style=\"left:")
                        .append(percent(start, horizon)).append("%;width:")
                        .append(percent(duration, horizon)).append("%;background:")
                        .append(color).append("\">")
                        .append(escape(task.getDishName())).append(" / ").append(escape(task.getOperationName()))
                        .append("</div>");
            }
            html.append("</div></div>\n");
        }
        html.append("</div>\n");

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

    private static void appendKpi(StringBuilder html, String label, String value) {
        html.append("<div class=\"kpi-item\">").append(escape(label))
                .append("<strong>").append(escape(value)).append("</strong></div>");
    }

    private static int[][] calendarWindows(BanquetSchedule schedule, KitchenResource resource) {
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
            var resources = new LinkedHashMap<KitchenResource, List<CookingTask>>();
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
                        .append(",\"dish\":").append(quote(task.getDishName()))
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
