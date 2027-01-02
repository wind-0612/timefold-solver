"""Verify the exported Gantt HTML against its JSON payload and scheduling constraints."""

import json
import re
import sys
from pathlib import Path

root = Path(__file__).resolve().parent
data = json.loads((root / "gantt-data.json").read_text(encoding="utf-8"))
html = (root / "gantt.html").read_text(encoding="utf-8")

failures = []
for scenario in data["scenarios"]:
    name = scenario["title"]
    tasks = {t["id"]: t for t in scenario["tasks"]}
    horizon = scenario["horizon"]
    calendars = {c["resource"]: c["windows"] for c in scenario["calendars"]}

    for t in tasks.values():
        if t["end"] != t["start"] + t["duration"] or t["start"] < 0:
            failures.append(f"{name}: {t['id']} 时间区间不一致")
        if f'data-bar="{t["id"]}"' not in html:
            failures.append(f"{name}: HTML 缺少任务条 {t['id']}")
        match = re.search(
            r'data-bar="' + re.escape(t["id"]) + r'" data-scenario="' + str(scenario["index"])
            + r'"[^>]*style="left:([0-9.]+)%;width:([0-9.]+)%', html
        )
        if not match:
            failures.append(f"{name}: 无法读取 {t['id']} 的条形坐标")
        else:
            left, width = float(match.group(1)), float(match.group(2))
            if abs(left - 100 * t["start"] / horizon) > 0.05 or abs(width - 100 * t["duration"] / horizon) > 0.05:
                failures.append(f"{name}: {t['id']} 条形坐标与数据不符")

    by_resource = {}
    for t in tasks.values():
        by_resource.setdefault(t["resource"], []).append(t)
    for resource, items in by_resource.items():
        items.sort(key=lambda x: x["start"])
        for prev, cur in zip(items, items[1:]):
            if prev["end"] > cur["start"]:
                failures.append(f"{name}: {resource} 上 {prev['id']} 与 {cur['id']} 重叠")
        windows = calendars.get(resource)
        if windows:
            for t in items:
                if not any(t["start"] >= w[0] and t["end"] <= w[1] for w in windows):
                    failures.append(f"{name}: {t['id']} 超出工作窗口")

    for dep in scenario["dependencies"]:
        src, dst = tasks[dep["from"]], tasks[dep["to"]]
        anchor = src["start"] if dep["anchor"] == "START" else src["end"]
        delay = dst["start"] - anchor
        if delay < dep["minDelay"] or (dep["maxDelay"] < 2147483647 and delay > dep["maxDelay"]):
            failures.append(f"{name}: 依赖 {dep['id']} 延迟 {delay} 违规")

    tardiness = 0
    for order in scenario["orders"]:
        ends = [t["end"] for t in tasks.values() if t["order"] == order["id"]]
        if ends:
            tardiness += max(0, max(ends) - order["due"]) * order["weight"]
    if tardiness != scenario["totalWeightedTardiness"]:
        failures.append(f"{name}: 加权逾期统计不一致")

    print(
        f"[{name}] 任务 {len(tasks)} / 资源 {len(scenario['resources'])} / "
        f"依赖 {len(scenario['dependencies'])} / 总工期 {scenario['makespan']} / 加权逾期 {tardiness}"
    )

if "NaN" in html or "undefined" in html:
    failures.append("HTML 包含 NaN 或 undefined")
if "自动校验结果" not in html or "schedule-data" not in html:
    failures.append("HTML 缺少内置校验面板或内嵌数据")

if failures:
    print("\n验证失败：")
    for item in failures:
        print("  -", item)
    sys.exit(1)
print("\n全部校验通过：数据约束、条形坐标与 HTML 结构一致。")
