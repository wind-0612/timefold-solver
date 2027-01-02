(function () {
  "use strict";

  const DATA = JSON.parse(document.getElementById("schedule-data").textContent);
  const BAR_COLORS = ["#0969da", "#1a7f37", "#cf222e", "#8250df", "#bf3989", "#9a6700", "#0e7490", "#57606a"];
  const UNASSIGNED = "__none__";
  let cachedTip = null;
  const esc = s => String(s).replace(/[&<"]/g, c => ({ "&": "&amp;", "<": "&lt;", '"': "&quot;" }[c]));
  const clone = o => JSON.parse(JSON.stringify(o));
  const pct = (minute, horizon) => (100 * minute / horizon).toFixed(3);
  const cssEscape = id => (window.CSS && CSS.escape ? CSS.escape(id) : String(id).replace(/"/g, '\\"'));

  const state = {
    scenarios: DATA.scenarios.map(s => {
      const copy = clone(s);
      const original = new Map(copy.tasks.map(t => [t.id,
        { start: t.start, end: t.end, duration: t.duration, resource: t.resource }]));
      const initialTardiness = computeTardiness(copy.tasks, copy.orders);
      const initialOnTime = countOnTime(copy.tasks, copy.orders);
      return { ...copy, original, initialTardiness, initialOnTime,
        view: { zoom: 1, group: "resource", orderFilter: "", statusFilter: "all",
          renderedGroup: "resource", snap: true, pinnedIds: new Set() } };
    }),
    active: 0,
    selectedId: null,
    drag: null,
    toastTimer: null
  };

  function sectionOf(index) { return document.getElementById("scenario-" + index); }
  function activeScenario() { return state.scenarios[state.active]; }
  function resourceName(s, id) {
    const r = s.resources.find(x => x.id === id);
    return r ? r.name : id;
  }
  function orderDue(s, orderId) {
    if (!orderId) return null;
    const o = s.orders.find(x => x.id === orderId);
    return o ? o.due : null;
  }
  function isLate(s, t) {
    const due = orderDue(s, t.order);
    return due !== null && t.end > due;
  }
  function computeTardiness(tasks, orders) {
    let total = 0;
    for (const o of orders) {
      const ends = tasks.filter(t => t.order === o.id).map(t => t.end);
      if (ends.length) total += Math.max(0, Math.max(...ends) - o.due) * o.weight;
    }
    return total;
  }
  function countOnTime(tasks, orders) {
    let count = 0;
    for (const o of orders) {
      const ends = tasks.filter(t => t.order === o.id).map(t => t.end);
      if (ends.length && Math.max(...ends) <= o.due) count++;
    }
    return count;
  }

  function analyze(s) {
    const tasks = s.tasks;
    const constraintResult = GanttConstraints.check(s);
    const barErrors = [];
    const section = sectionOf(s.index);
    for (const t of tasks) {
      const el = section && section.querySelector('[data-bar="' + cssEscape(t.id) +
        '"][data-scenario="' + s.index + '"]');
      if (!el) {
        barErrors.push("缺少条形 " + t.id);
        continue;
      }
      const left = parseFloat(el.style.left), width = parseFloat(el.style.width);
      const expectedLeft = t.start / s.horizon * 100;
      const expectedWidth = (t.end - t.start) / s.horizon * 100;
      if (Math.abs(left - expectedLeft) > 0.05 || Math.abs(width - expectedWidth) > 0.05) {
        barErrors.push(t.id + " 坐标与数据不符");
      }
    }
    const tardiness = computeTardiness(tasks, s.orders);
    const onTime = countOnTime(tasks, s.orders);
    const makespan = tasks.reduce((m, t) => Math.max(m, t.end), 0);
    return { ...constraintResult, barErrors, tardiness,
      tardinessOk: tardiness === s.totalWeightedTardiness, makespan, onTime,
      orderCount: s.orders.length };
  }

  function isAdjusted(s) {
    for (const t of s.tasks) {
      const orig = s.original.get(t.id);
      if (!orig || orig.start !== t.start || orig.duration !== t.duration) return true;
    }
    return false;
  }

  const badge = ok => '<span class="badge ' + (ok ? "pass" : "fail") + '">' + (ok ? "通过" : "失败") + "</span>";
  const checkRow = (name, errors) => '<div class="check-row">' + badge(errors.length === 0) +
    '<span class="check-name">' + esc(name) + "</span>" +
    '<span class="check-detail">' + (errors.length ? esc(errors.slice(0, 3).join("；")) : "无异常") + "</span></div>";

  function renderValidation() {
    let failures = 0;
    document.getElementById("validation").innerHTML = state.scenarios.map(s => {
      const a = analyze(s);
      const rows = [
        checkRow("同资源任务无重叠", a.overlap),
        checkRow("任务落在工作窗口内", a.windowErrors),
        checkRow("工序依赖延迟满足", a.depErrors),
        checkRow("条形坐标与数据一致", a.barErrors),
        checkRow("交期逾期统计一致（加权逾期 " + a.tardiness + "）",
          a.tardinessOk ? [] : ["逾期统计与数据不符"])
      ];
      failures += a.overlap.length + a.windowErrors.length + a.depErrors.length +
        a.barErrors.length + (a.tardinessOk ? 0 : 1);
      return '<div class="validation-block" data-validation="' + s.index + '">' +
        '<div style="margin-bottom:6px"><strong>' + esc(s.title) + "</strong>" +
        (isAdjusted(s) ? ' <span class="badge warn">已交互调整</span>' : "") + "</div>" +
        rows.join("") +
        '<p class="check-note">拖拽调整仅用于交互预览与冲突校验，不回写求解分数；点击「恢复求解结果」可还原。</p>' +
        "</div>";
    }).join("");
    const summary = document.getElementById("validation-summary");
    summary.textContent = failures === 0
      ? state.scenarios.length + " 个方案全部通过"
      : failures + " 项约束异常";
    summary.className = "badge " + (failures === 0 ? "pass" : "fail");
  }
  document.getElementById("validation-toggle").addEventListener("click", e => {
    const panel = document.getElementById("validation");
    const open = panel.hidden;
    panel.hidden = !open;
    e.currentTarget.setAttribute("aria-expanded", String(open));
    e.currentTarget.textContent = open ? "收起详情" : "展开详情";
  });

  function updateKpis(s, a) {
    const section = sectionOf(s.index);
    if (!section) return;
    const set = (key, value, changed) => {
      const el = section.querySelector('[data-kpi="' + key + '"]');
      if (!el) return;
      el.textContent = value;
      el.classList.toggle("changed", !!changed);
    };
    set("makespan", a.makespan + " 分钟", a.makespan !== s.makespan);
    set("onTime", a.onTime + " / " + a.orderCount, a.onTime !== s.initialOnTime);
    set("tardiness", a.tardiness + " 分钟", a.tardiness !== s.initialTardiness);
  }

  function createBar(s, t, color) {
    const bar = document.createElement("div");
    bar.className = "bar";
    bar.dataset.bar = t.id;
    bar.dataset.scenario = String(s.index);
    bar.tabIndex = 0;
    bar.title = t.dish + " · " + t.operation + " [" + t.start + ", " + t.end + ")";
    bar.style.cssText = "left:" + pct(t.start, s.horizon) + "%;width:" +
      pct(t.duration, s.horizon) + "%;background:" + color;
    const handle = document.createElement("div");
    handle.className = "bar-resize";
    handle.title = "拖动右边缘调整工期";
    const text = document.createElement("span");
    text.className = "bar-text";
    text.textContent = t.dish + " / " + t.operation;
    bar.append(handle, text);
    return bar;
  }

  function rebuildLanes(s) {
    const section = sectionOf(s.index);
    const gantt = section.querySelector(".gantt");
    Array.from(gantt.querySelectorAll(".row:not(.axis-row)")).forEach(el => el.remove());
    const colorByOrder = new Map(s.orders.map((o, i) => [o.id, BAR_COLORS[i % BAR_COLORS.length]]));
    const groups = s.view.group === "resource"
      ? s.resources.map(r => ({ key: r.id, label: r.name, kind: "resource" }))
      : [ ...s.orders.map(o => ({ key: o.id, label: o.name, kind: "order" })),
          ...(s.tasks.some(t => !t.order) ? [{ key: UNASSIGNED, label: "未分配订单", kind: "order" }] : []) ];

    for (const info of groups) {
      const row = document.createElement("div");
      row.className = "row";
      row.dataset.lane = info.key;
      const label = document.createElement("div");
      label.className = "lane-label";
      label.textContent = info.label;
      const track = document.createElement("div");
      track.className = "lane-track";
      if (info.kind === "resource") {
        const calendar = s.calendars.find(c => c.resource === info.key);
        for (const w of (calendar ? calendar.windows : [])) {
          const start = Math.min(s.horizon, w[0]), end = Math.min(s.horizon, w[1]);
          if (end > start) {
            const band = document.createElement("div");
            band.className = "window-band";
            band.style.left = pct(start, s.horizon) + "%";
            band.style.width = pct(end - start, s.horizon) + "%";
            track.appendChild(band);
          }
        }
      }
      for (const t of s.tasks) {
        if (info.kind === "resource" && t.resource !== info.key) continue;
        if (info.kind === "order" && (t.order || UNASSIGNED) !== info.key) continue;
        track.appendChild(createBar(s, t, colorByOrder.get(t.order) || "#57606a"));
      }
      row.append(label, track);
      gantt.appendChild(row);
    }
  }

  function applyFilters(s) {
    const section = sectionOf(s.index);
    const a = analyze(s);
    const { orderFilter, statusFilter } = s.view;
    cachedTip = null;
    for (const bar of section.querySelectorAll(".bar")) {
      const t = s.tasks.find(x => x.id === bar.dataset.bar);
      let visible = !!t;
      if (t && orderFilter && (t.order || UNASSIGNED) !== orderFilter) visible = false;
      if (t && statusFilter === "late" && !isLate(s, t)) visible = false;
      if (t && statusFilter === "ontime" && isLate(s, t)) visible = false;
      if (t && statusFilter === "conflict" && !a.conflicts.has(t.id)) visible = false;
      bar.classList.toggle("is-hidden", !visible);
      bar.classList.toggle("conflict", a.conflicts.has(bar.dataset.bar));
      bar.classList.toggle("selected", state.selectedId === bar.dataset.bar);
      bar.classList.toggle("pinned", s.view.pinnedIds.has(bar.dataset.bar));
    }
    for (const row of section.querySelectorAll(".row:not(.axis-row)")) {
      const visible = Array.from(row.querySelectorAll(".bar")).some(b => !b.classList.contains("is-hidden"));
      row.classList.toggle("is-hidden", !visible);
    }
    section.querySelector("[data-repair]").disabled = a.conflicts.size === 0;
  }

  function setZoom(s, value) {
    const v = Math.max(1, Math.min(4, Math.round(value * 4) / 4));
    s.view.zoom = v;
    const section = sectionOf(s.index);
    section.querySelector(".gantt").style.setProperty("--zoom", String(v));
    section.querySelector("[data-zoom-range]").value = String(v);
    section.querySelector("[data-zoom-value]").textContent = Math.round(v * 100) + "%";
    section.querySelector("[data-zoom-out]").disabled = v <= 1;
    section.querySelector("[data-zoom-in]").disabled = v >= 4;
  }

  function refresh(s) {
    if (s.view.renderedGroup !== s.view.group) {
      rebuildLanes(s);
      s.view.renderedGroup = s.view.group;
    }
    setZoom(s, s.view.zoom);
    applyFilters(s);
    updateKpis(s, analyze(s));
    renderValidation();
    if (state.selectedId) refreshDetail(state.selectedId);
  }

  /* 悬停提示与轻量反馈 */
  const tooltip = document.getElementById("tooltip");
  const toastEl = document.getElementById("toast");
  function hideTooltip() { tooltip.classList.remove("show"); }
  function showTooltip(e, html) {
    tooltip.innerHTML = html;
    tooltip.classList.add("show");
    const w = tooltip.offsetWidth, h = tooltip.offsetHeight;
    const x = Math.min(e.clientX + 14, window.innerWidth - w - 12);
    const y = Math.min(e.clientY + 14, window.innerHeight - h - 12);
    tooltip.style.left = Math.max(8, x) + "px";
    tooltip.style.top = Math.max(8, y) + "px";
  }
  function toast(message) {
    toastEl.textContent = message;
    toastEl.classList.add("show");
    if (state.toastTimer) clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => toastEl.classList.remove("show"), 2600);
  }
  function tooltipHtml(s, t) {
    const a = analyze(s);
    const order = s.orders.find(o => o.id === t.order);
    const status = a.conflicts.has(t.id)
      ? '<span class="badge fail">存在冲突</span>'
      : (isLate(s, t) ? '<span class="badge warn">已逾期</span>' : '<span class="badge pass">正常</span>');
    return "<strong>" + esc(t.dish) + " / " + esc(t.operation) + "</strong>" +
      '<div class="tt-row">任务 <b>' + esc(t.id) + "</b> · " + status + "</div>" +
      '<div class="tt-row">资源 <b>' + esc(resourceName(s, t.resource)) + "</b></div>" +
      '<div class="tt-row">时间 <b>' + t.start + " → " + t.end + "</b>（" + t.duration + " 分钟）</div>" +
      (order ? '<div class="tt-row">订单 <b>' + esc(order.name) + "</b> · 交期 " + order.due +
        " 分钟 · 权重 " + order.weight + "</div>" : "");
  }

  /* 任务详情抽屉 */
  const detail = document.getElementById("detail");
  const backdrop = document.getElementById("detail-backdrop");
  function closeDetail() {
    state.selectedId = null;
    detail.classList.remove("open");
    backdrop.classList.remove("open");
    detail.setAttribute("aria-hidden", "true");
    for (const s of state.scenarios) applyFilters(s);
  }
  function refreshDetail(id) {
    const s = activeScenario();
    const t = s.tasks.find(x => x.id === id);
    if (!t) return;
    const a = analyze(s);
    const order = s.orders.find(o => o.id === t.order);
    const deps = s.dependencies.filter(d => d.from === id || d.to === id);
    const windows = (s.calendars.find(c => c.resource === t.resource) || {}).windows;
    const fits = !windows || windows.some(([a0, b0]) => t.start >= a0 && t.end <= b0);
    const status = a.conflicts.has(id) ? '<span class="badge fail">存在约束冲突</span>'
      : (fits ? '<span class="badge pass">窗口正常</span>' : '<span class="badge fail">超出窗口</span>');

    document.getElementById("detail-title").textContent = t.dish + " / " + t.operation;
    document.getElementById("detail-sub").textContent = t.id + " · " + resourceName(s, t.resource);
    const depHtml = deps.length
      ? '<ul class="detail-list">' + deps.map(d => {
          const from = s.tasks.find(x => x.id === d.from), to = s.tasks.find(x => x.id === d.to);
          const anchor = d.anchor === "START" ? from.start : from.end;
          const delay = to.start - anchor;
          const ok = delay >= d.minDelay && (d.maxDelay >= 2147483647 || delay <= d.maxDelay);
          const range = "[" + d.minDelay + "," + (d.maxDelay < 2147483647 ? d.maxDelay : "∞") + "]";
          return "<li>" + esc(d.id) + "：" + esc(d.from) + (d.anchor === "START" ? "开始" : "结束") +
            " → " + esc(d.to) + "，实际延迟 " + delay + " / 要求 " + range +
            (ok ? "" : ' <span class="badge fail">违规</span>') + "</li>";
        }).join("") + "</ul>"
      : '<p class="sub">无关联依赖</p>';
    const windowText = windows && windows.length
      ? windows.map(w => "[" + w[0] + ", " + w[1] + ")").join("、")
      : "24×7 全天可用";

    document.getElementById("detail-body").innerHTML =
      '<dl class="detail-grid">' +
      "<dt>任务编号</dt><dd>" + esc(t.id) + "</dd>" +
      "<dt>所属订单</dt><dd>" + (order ? esc(order.name) + "（交期 " + order.due + "，权重 " + order.weight + "）" : "无") + "</dd>" +
      "<dt>资源</dt><dd>" + esc(resourceName(s, t.resource)) + "</dd>" +
      "<dt>开始 / 结束</dt><dd>" + t.start + " → " + t.end + " 分钟</dd>" +
      "<dt>工期</dt><dd>" + t.duration + " 分钟</dd>" +
      "<dt>校验状态</dt><dd>" + status + "</dd>" +
      "<dt>固定状态</dt><dd>" + (s.view.pinnedIds.has(t.id) ? '<span class="badge warn">已固定</span>' : "可调整") + "</dd>" +
      "</dl>" +
      '<div class="detail-section"><h4>关联依赖（' + deps.length + "）</h4>" + depHtml + "</div>" +
      '<div class="detail-section"><h4>工作窗口</h4><p class="sub">' + esc(windowText) + "</p></div>";
    document.getElementById("detail-actions").innerHTML =
      '<button class="btn" data-detail-shift="-1">左移 1 分钟</button>' +
      '<button class="btn" data-detail-shift="1">右移 1 分钟</button>' +
      '<button class="btn" data-detail-pin>' + (s.view.pinnedIds.has(t.id) ? "取消固定" : "固定此任务") + '</button>' +
      '<button class="btn" data-detail-reset>恢复此任务</button>';
  }
  function openDetail(id) {
    state.selectedId = id;
    refreshDetail(id);
    detail.classList.add("open");
    backdrop.classList.add("open");
    detail.setAttribute("aria-hidden", "false");
    for (const s of state.scenarios) applyFilters(s);
  }
  function shiftTask(s, t, delta) {
    t.start = Math.max(0, Math.min(s.horizon - t.duration, t.start + delta));
    t.end = t.start + t.duration;
    const bar = sectionOf(s.index).querySelector('[data-bar="' + cssEscape(t.id) + '"]');
    if (bar) {
      bar.style.left = pct(t.start, s.horizon) + "%";
      bar.style.width = pct(t.duration, s.horizon) + "%";
      bar.title = t.dish + " · " + t.operation + " [" + t.start + ", " + t.end + ")";
    }
    refresh(s);
  }
  function resetTask(s, t) {
    const orig = s.original.get(t.id);
    if (!orig) return;
    t.start = orig.start;
    t.end = orig.end;
    t.duration = orig.duration;
    t.resource = orig.resource;
    s.view.pinnedIds.delete(t.id);
    refresh(s);
    toast("已恢复 " + t.id + " 的原始时间");
  }
  backdrop.addEventListener("click", closeDetail);
  document.getElementById("detail-close").addEventListener("click", closeDetail);
  document.getElementById("detail-actions").addEventListener("click", e => {
    const s = activeScenario();
    if (!state.selectedId) return;
    const t = s.tasks.find(x => x.id === state.selectedId);
    if (!t) return;
    const shift = e.target.closest("[data-detail-shift]");
    if (shift) {
      const nextStart = Math.max(0, Math.min(s.horizon - t.duration, t.start + Number(shift.dataset.detailShift)));
      if (s.view.snap) {
        const reasons = GanttConstraints.violations(s, t, nextStart, t.duration);
        if (reasons.length) { toast("无法移动：" + reasons.slice(0, 2).join("；")); return; }
      }
      shiftTask(s, t, nextStart - t.start);
      if (s.view.snap) s.view.pinnedIds.add(t.id);
      refreshDetail(t.id);
      return;
    }
    if (e.target.closest("[data-detail-pin]")) {
      if (s.view.pinnedIds.has(t.id)) s.view.pinnedIds.delete(t.id);
      else s.view.pinnedIds.add(t.id);
      refresh(s);
      toast(s.view.pinnedIds.has(t.id) ? "已固定 " + t.id : "已取消固定 " + t.id);
    }
    if (e.target.closest("[data-detail-reset]")) resetTask(s, t);
  });
  /* 求解器重求解指令 */
  const resolveDialog = document.getElementById("resolve-dialog");
  const resolveBackdrop = document.getElementById("resolve-backdrop");
  let resolveRequestText = "";

  function closeResolve() {
    resolveDialog.classList.remove("open");
    resolveBackdrop.classList.remove("open");
    resolveDialog.setAttribute("aria-hidden", "true");
  }
  function openResolveDialog(s) {
    const lines = ["scenario=" + s.index, "seconds=3"];
    for (const t of s.tasks) {
      if (s.view.pinnedIds.has(t.id)) lines.push("pin=" + t.id + ":" + t.start);
    }
    resolveRequestText = lines.join("\n") + "\n";
    document.getElementById("resolve-summary").textContent =
      "当前方案「" + s.title + "」固定 " + s.view.pinnedIds.size + " 个任务；其余任务由 Timefold 重新优化。";
    document.getElementById("resolve-command").textContent =
      './mvnw -pl examples/aps-banquet exec:java -Dexec.args="resolve reschedule-request.txt examples/aps-banquet/output/gantt.html"';
    resolveDialog.classList.add("open");
    resolveBackdrop.classList.add("open");
    resolveDialog.setAttribute("aria-hidden", "false");
  }
  resolveBackdrop.addEventListener("click", closeResolve);
  document.getElementById("resolve-close").addEventListener("click", closeResolve);
  document.getElementById("resolve-download").addEventListener("click", () => {
    const blob = new Blob([resolveRequestText], { type: "text/plain;charset=utf-8" });
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = "reschedule-request.txt";
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 1000);
    toast("已下载 reschedule-request.txt");
  });
  document.getElementById("resolve-copy").addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(document.getElementById("resolve-command").textContent);
      toast("命令已复制");
    } catch (ignored) {
      toast("请手动复制上方命令");
    }
  });
  document.addEventListener("keydown", e => {
    if (e.key !== "Escape") return;
    if (resolveDialog.classList.contains("open")) closeResolve();
    if (state.selectedId) closeDetail();
  });

  /* 交互绑定 */
  function attachInteractions(section, s) {
    const gantt = section.querySelector(".gantt");
    const scroll = section.querySelector(".gantt-scroll");
    const pill = document.createElement("div");
    pill.className = "drag-pill";
    const guide = document.createElement("div");
    guide.className = "snap-guide";
    gantt.append(pill, guide);

    function positionFeedback(d) {
      const rect = d.gantt.getBoundingClientRect();
      const leftPx = d.task.start / d.scenario.horizon * rect.width;
      const widthPx = d.task.duration / d.scenario.horizon * rect.width;
      pill.style.left = (leftPx + widthPx / 2) + "px";
      pill.style.top = "34px";
      guide.style.left = (d.mode === "move" ? leftPx : leftPx + widthPx) + "px";
    }

    function applyTaskPosition(d) {
      d.task.end = d.task.start + d.task.duration;
      d.bar.style.left = pct(d.task.start, d.scenario.horizon) + "%";
      d.bar.style.width = pct(d.task.duration, d.scenario.horizon) + "%";
      d.bar.title = d.task.dish + " · " + d.task.operation + " [" + d.task.start + ", " + d.task.end + ")";
    }

    function revertDrag(d) {
      d.task.start = d.origStart;
      d.task.duration = d.origDuration;
      applyTaskPosition(d);
    }

    gantt.addEventListener("pointerdown", e => {
      const bar = e.target.closest(".bar");
      if (!bar || (e.pointerType === "mouse" && e.button !== 0)) return;
      const t = s.tasks.find(x => x.id === bar.dataset.bar);
      if (!t) return;
      e.preventDefault();
      hideTooltip();
      try { bar.setPointerCapture(e.pointerId); } catch (ignored) { /* synthetic pointer */ }
      bar.classList.add("dragging");
      state.drag = {
        bar, task: t, scenario: s, pointerId: e.pointerId,
        mode: e.target.closest(".bar-resize") ? "resize" : "move",
        startX: e.clientX, origStart: t.start, origDuration: t.duration,
        moved: false, blockedReason: "", gantt
      };
      pill.textContent = "0 分钟";
      pill.classList.add("show");
      guide.classList.add("show");
      positionFeedback(state.drag);
    });

    gantt.addEventListener("pointermove", e => {
      if (!state.drag || state.drag.pointerId !== e.pointerId) return;
      const d = state.drag;
      const ppMin = d.gantt.clientWidth / d.scenario.horizon;
      if (ppMin <= 0) return;
      if (Math.abs(e.clientX - d.startX) > 3) d.moved = true;
      const delta = Math.round((e.clientX - d.startX) / ppMin);
      if (d.mode === "move") {
        d.task.duration = d.origDuration;
        const desired = Math.max(0, Math.min(d.scenario.horizon - d.origDuration, d.origStart + delta));
        if (s.view.snap) {
          const snap = GanttConstraints.snapStart(d.scenario, d.task, desired, d.origDuration);
          if (snap.start !== null) {
            d.task.start = snap.start;
            d.blockedReason = "";
          } else {
            d.task.start = d.origStart;
            d.blockedReason = snap.reasons.slice(0, 2).join("；");
          }
        } else {
          d.task.start = desired;
          d.blockedReason = "";
        }
      } else {
        d.task.start = d.origStart;
        const desiredDuration = Math.max(1, Math.min(d.scenario.horizon - d.origStart, d.origDuration + delta));
        if (s.view.snap) {
          const snap = GanttConstraints.snapDuration(d.scenario, d.task, d.origStart, desiredDuration);
          if (snap.duration !== null) {
            d.task.duration = snap.duration;
            d.blockedReason = "";
          } else {
            d.task.duration = d.origDuration;
            d.blockedReason = snap.reasons.slice(0, 2).join("；");
          }
        } else {
          d.task.duration = desiredDuration;
          d.blockedReason = "";
        }
      }
      applyTaskPosition(d);
      const diff = d.mode === "move" ? d.task.start - d.origStart : d.task.duration - d.origDuration;
      if (d.blockedReason) {
        pill.textContent = "无可行位置 · " + d.blockedReason;
        guide.classList.remove("show");
      } else {
        pill.textContent = (diff >= 0 ? "+" : "") + diff + " 分钟"
          + (s.view.snap ? " · 合法 " : " · ") + d.task.start + " → " + d.task.end;
        guide.classList.add("show");
      }
      positionFeedback(d);
      applyFilters(d.scenario);
      updateKpis(d.scenario, analyze(d.scenario));
      renderValidation();
      if (state.selectedId === d.task.id) refreshDetail(d.task.id);
    });

    const finishDrag = (e, cancelled) => {
      if (!state.drag || state.drag.pointerId !== e.pointerId) return;
      const d = state.drag;
      d.bar.classList.remove("dragging");
      pill.classList.remove("show");
      guide.classList.remove("show");
      state.drag = null;
      if (cancelled) {
        revertDrag(d);
        toast("已取消拖拽");
      } else if (!d.moved) {
        openDetail(d.task.id);
      } else if (d.blockedReason) {
        revertDrag(d);
        toast("无法放置：" + d.blockedReason);
      } else {
        const diff = d.mode === "move" ? d.task.start - d.origStart : d.task.duration - d.origDuration;
        if (diff !== 0) {
          if (s.view.snap) {
            d.scenario.view.pinnedIds.add(d.task.id);
            toast("已调整 " + d.task.id + "：" + (diff >= 0 ? "+" : "") + diff + " 分钟并固定（可提交重求解）");
          } else {
            toast("已试算 " + d.task.id + "：" + (diff >= 0 ? "+" : "") + diff + " 分钟（可一键修复冲突）");
          }
        }
      }
      applyFilters(d.scenario);
      updateKpis(d.scenario, analyze(d.scenario));
      renderValidation();
      if (state.selectedId === d.task.id) refreshDetail(d.task.id);
    };
    gantt.addEventListener("pointerup", e => finishDrag(e, false));
    gantt.addEventListener("pointercancel", e => finishDrag(e, true));

    gantt.addEventListener("pointerover", e => {
      if (e.pointerType !== "mouse" || state.drag) return;
      const bar = e.target.closest(".bar");
      if (!bar) return;
      const t = s.tasks.find(x => x.id === bar.dataset.bar);
      if (t) {
        cachedTip = tooltipHtml(s, t);
        showTooltip(e, cachedTip);
      }
    });
    gantt.addEventListener("pointermove", e => {
      if (e.pointerType !== "mouse" || state.drag) return;
      if (tooltip.classList.contains("show")) {
        const bar = e.target.closest(".bar");
        if (bar && cachedTip) showTooltip(e, cachedTip);
        else hideTooltip();
      }
    });
    gantt.addEventListener("pointerout", e => {
      if (e.pointerType === "mouse" && !e.relatedTarget?.closest?.(".bar")) hideTooltip();
    });
    scroll.addEventListener("scroll", hideTooltip);

    gantt.addEventListener("keydown", e => {
      const bar = e.target.closest(".bar");
      if (!bar) return;
      const t = s.tasks.find(x => x.id === bar.dataset.bar);
      if (!t) return;
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        openDetail(t.id);
        return;
      }
      if (e.key !== "ArrowLeft" && e.key !== "ArrowRight") return;
      e.preventDefault();
      const dir = e.key === "ArrowRight" ? 1 : -1;
      const delta = dir * (e.shiftKey ? 5 : 1);
      if (e.altKey) {
        t.duration = Math.max(1, Math.min(s.horizon - t.start, t.duration + delta));
        t.end = t.start + t.duration;
        bar.style.width = pct(t.duration, s.horizon) + "%";
        bar.title = t.dish + " · " + t.operation + " [" + t.start + ", " + t.end + ")";
      } else {
        shiftTask(s, t, delta);
        return;
      }
      refresh(s);
    });

    const pointers = new Map();
    scroll.addEventListener("pointerdown", e => {
      if (!e.target.closest(".bar")) pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
    });
    scroll.addEventListener("pointermove", e => {
      if (!pointers.has(e.pointerId) || pointers.size < 2) return;
      const before = Array.from(pointers.values());
      pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
      const after = Array.from(pointers.values());
      const d0 = Math.hypot(before[0].x - before[1].x, before[0].y - before[1].y);
      const d1 = Math.hypot(after[0].x - after[1].x, after[0].y - after[1].y);
      if (d0 > 0 && d1 > 0) setZoom(s, s.view.zoom * d1 / d0);
    });
    const dropPointer = e => pointers.delete(e.pointerId);
    scroll.addEventListener("pointerup", dropPointer);
    scroll.addEventListener("pointercancel", dropPointer);
    scroll.addEventListener("wheel", e => {
      if (!e.ctrlKey) return;
      e.preventDefault();
      setZoom(s, s.view.zoom + (e.deltaY < 0 ? 0.25 : -0.25));
    }, { passive: false });
  }

  /* 工具栏事件 */
  function syncToolbar(s, section) {
    section.querySelectorAll("[data-group]").forEach(btn =>
      btn.setAttribute("aria-pressed", String(btn.dataset.group === s.view.group)));
    section.querySelector("[data-filter-order]").value = s.view.orderFilter;
    section.querySelector("[data-filter-status]").value = s.view.statusFilter;
    const snapBtn = section.querySelector("[data-snap-toggle]");
    snapBtn.setAttribute("aria-pressed", String(s.view.snap));
    snapBtn.textContent = s.view.snap ? "约束吸附：开" : "约束吸附：关";
    section.querySelector("[data-repair]").disabled = analyze(s).conflicts.size === 0;
    setZoom(s, s.view.zoom);
  }

  function attachToolbar(section, s) {
    section.querySelectorAll("[data-group]").forEach(btn =>
      btn.addEventListener("click", () => { s.view.group = btn.dataset.group; refresh(s); }));
    section.querySelector("[data-filter-order]").addEventListener("change", e => {
      s.view.orderFilter = e.target.value; refresh(s);
    });
    section.querySelector("[data-filter-status]").addEventListener("change", e => {
      s.view.statusFilter = e.target.value; refresh(s);
    });
    section.querySelector("[data-zoom-out]").addEventListener("click", () => setZoom(s, s.view.zoom - 0.25));
    section.querySelector("[data-zoom-in]").addEventListener("click", () => setZoom(s, s.view.zoom + 0.25));
    section.querySelector("[data-zoom-range]").addEventListener("input", e => setZoom(s, Number(e.target.value)));
    section.querySelector("[data-snap-toggle]").addEventListener("click", () => {
      s.view.snap = !s.view.snap;
      syncToolbar(s, section);
      toast(s.view.snap ? "已开启约束吸附：拖拽自动避开冲突" : "已关闭吸附：可自由试算并一键修复");
    });
    section.querySelector("[data-repair]").addEventListener("click", () => {
      const outcome = GanttConstraints.repair(s, s.view.pinnedIds);
      for (const t of s.tasks) {
        const bar = section.querySelector('[data-bar="' + cssEscape(t.id) + '"]');
        if (bar) {
          bar.style.left = pct(t.start, s.horizon) + "%";
          bar.style.width = pct(t.duration, s.horizon) + "%";
          bar.title = t.dish + " · " + t.operation + " [" + t.start + ", " + t.end + ")";
        }
      }
      refresh(s);
      toast(outcome.remaining === 0
        ? "已修复 " + outcome.changed + " 处调整，当前无冲突"
        : "已修复 " + outcome.changed + " 处调整，仍有 " + outcome.remaining + " 个任务存在冲突");
    });
    section.querySelector("[data-resolve]").addEventListener("click", () => openResolveDialog(s));
    section.querySelector("[data-reset]").addEventListener("click", () => {
      for (const t of s.tasks) {
        const orig = s.original.get(t.id);
        if (orig) Object.assign(t, orig);
      }
      s.view.group = "resource";
      s.view.orderFilter = "";
      s.view.statusFilter = "all";
      s.view.zoom = 1;
      s.view.snap = true;
      s.view.pinnedIds.clear();
      rebuildLanes(s);
      s.view.renderedGroup = "resource";
      syncToolbar(s, section);
      refresh(s);
      if (state.selectedId) refreshDetail(state.selectedId);
      toast("已恢复求解结果");
    });
    section.querySelector("[data-export]").addEventListener("click", () => {
      const payload = clone(DATA);
      const target = payload.scenarios[s.index];
      target.tasks = clone(s.tasks);
      target.makespan = s.tasks.reduce((m, t) => Math.max(m, t.end), 0);
      target.totalWeightedTardiness = computeTardiness(s.tasks, s.orders);
      const blob = new Blob([JSON.stringify(payload, null, 2)], { type: "application/json" });
      const link = document.createElement("a");
      link.href = URL.createObjectURL(blob);
      link.download = "gantt-adjusted-" + s.index + ".json";
      link.click();
      setTimeout(() => URL.revokeObjectURL(link.href), 1000);
      toast("已导出调整后的排程数据");
    });
  }

  state.scenarios.forEach((s, i) => {
    const section = sectionOf(i);
    if (!section) return;
    const orderSelect = section.querySelector("[data-filter-order]");
    for (const o of s.orders) {
      const opt = document.createElement("option");
      opt.value = o.id;
      opt.textContent = o.name;
      orderSelect.appendChild(opt);
    }
    if (s.tasks.some(t => !t.order)) {
      const opt = document.createElement("option");
      opt.value = UNASSIGNED;
      opt.textContent = "未分配订单";
      orderSelect.appendChild(opt);
    }
    attachInteractions(section, s);
    attachToolbar(section, s);
    syncToolbar(s, section);
  });

  document.querySelectorAll(".tab").forEach(tab => tab.addEventListener("click", () => {
    document.querySelectorAll(".tab").forEach(t => t.setAttribute("aria-selected", "false"));
    tab.setAttribute("aria-selected", "true");
    document.querySelectorAll(".scenario").forEach(s => s.classList.remove("active"));
    sectionOf(Number(tab.dataset.index)).classList.add("active");
    state.active = Number(tab.dataset.index);
    closeDetail();
    refresh(activeScenario());
  }));

  renderValidation();
})();
