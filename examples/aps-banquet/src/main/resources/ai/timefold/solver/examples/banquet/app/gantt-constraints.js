/* Pure scheduling constraints: checks, legal snapping, and local repair. No DOM access. */
const GanttConstraints = (function () {
  "use strict";

  const INF = 2147483647;

  function resourceName(s, id) {
    const r = s.resources.find(x => x.id === id);
    return r ? r.name : id;
  }
  function windowsOf(s, resourceId) {
    const calendar = s.calendars.find(c => c.resource === resourceId);
    return calendar ? calendar.windows : null;
  }
  function fitsWindow(windows, start, duration) {
    return !windows || windows.some(([a, b]) => start >= a && start + duration <= b);
  }
  function delayLabel(delay, minDelay, maxDelay) {
    return delay + " 超出 [" + minDelay + (maxDelay < INF ? "," + maxDelay : ",∞") + "]";
  }

  function check(s) {
    const overlap = [], windowErrors = [], depErrors = [], conflicts = new Set();
    for (const res of s.resources) {
      const list = s.tasks.filter(t => t.resource === res.id).sort((a, b) => a.start - b.start);
      for (let i = 1; i < list.length; i++) {
        if (list[i - 1].end > list[i].start) {
          overlap.push(list[i - 1].id + " 与 " + list[i].id + " 在 " + res.name + " 重叠");
          conflicts.add(list[i - 1].id);
          conflicts.add(list[i].id);
        }
      }
    }
    for (const t of s.tasks) {
      const windows = windowsOf(s, t.resource);
      if (windows && !fitsWindow(windows, t.start, t.duration)) {
        windowErrors.push(t.id + " [" + t.start + "," + t.end + ") 超出工作窗口");
        conflicts.add(t.id);
      }
    }
    const byId = new Map(s.tasks.map(t => [t.id, t]));
    for (const d of s.dependencies) {
      const from = byId.get(d.from), to = byId.get(d.to);
      if (!from || !to) continue;
      const anchor = d.anchor === "START" ? from.start : from.end;
      const delay = to.start - anchor;
      if (delay < d.minDelay || (d.maxDelay < INF && delay > d.maxDelay)) {
        depErrors.push(d.id + " 延迟 " + delayLabel(delay, d.minDelay, d.maxDelay));
        conflicts.add(from.id);
        conflicts.add(to.id);
      }
    }
    return { overlap, windowErrors, depErrors, conflicts };
  }

  function violations(s, task, start, duration) {
    const reasons = [];
    const end = start + duration;
    if (start < 0 || end > s.horizon) {
      reasons.push("超出时间轴范围");
    }
    if (!fitsWindow(windowsOf(s, task.resource), start, duration)) {
      reasons.push("超出工作窗口");
    }
    for (const other of s.tasks) {
      if (other.id === task.id || other.resource !== task.resource) continue;
      if (start < other.end && other.start < end) {
        reasons.push("与 " + other.id + " 在 " + resourceName(s, task.resource) + " 重叠");
        break;
      }
    }
    const byId = new Map(s.tasks.map(t => [t.id, t]));
    for (const d of s.dependencies) {
      if (d.from !== task.id && d.to !== task.id) continue;
      const from = byId.get(d.from), to = byId.get(d.to);
      if (!from || !to) continue;
      const fromStart = d.from === task.id ? start : from.start;
      const fromEnd = d.from === task.id ? end : from.end;
      const anchor = d.anchor === "START" ? fromStart : fromEnd;
      const toStart = d.to === task.id ? start : to.start;
      const delay = toStart - anchor;
      if (delay < d.minDelay || (d.maxDelay < INF && delay > d.maxDelay)) {
        reasons.push("依赖 " + d.id + " 延迟 " + delayLabel(delay, d.minDelay, d.maxDelay));
      }
    }
    return reasons;
  }

  function snapStart(s, task, desiredStart, duration) {
    const target = Math.max(0, Math.min(s.horizon - duration, desiredStart));
    const reasons = violations(s, task, target, duration);
    if (reasons.length === 0) return { start: target, reasons: [] };
    for (let offset = 1; offset <= s.horizon; offset++) {
      for (const candidate of [target - offset, target + offset]) {
        if (candidate < 0 || candidate + duration > s.horizon) continue;
        if (violations(s, task, candidate, duration).length === 0) {
          return { start: candidate, reasons: [] };
        }
      }
    }
    return { start: null, reasons };
  }

  function snapDuration(s, task, start, desiredDuration) {
    const max = s.horizon - start;
    const target = Math.max(1, Math.min(max, desiredDuration));
    const reasons = violations(s, task, start, target);
    if (reasons.length === 0) return { duration: target, reasons: [] };
    for (let offset = 1; offset <= max; offset++) {
      for (const candidate of [target - offset, target + offset]) {
        if (candidate < 1 || candidate > max) continue;
        if (violations(s, task, start, candidate).length === 0) {
          return { duration: candidate, reasons: [] };
        }
      }
    }
    return { duration: null, reasons };
  }

  function topologicalOrder(s) {
    const byId = new Map(s.tasks.map(t => [t.id, t]));
    const indegree = new Map(s.tasks.map(t => [t.id, 0]));
    const outgoing = new Map(s.tasks.map(t => [t.id, []]));
    for (const d of s.dependencies) {
      if (!indegree.has(d.from) || !indegree.has(d.to)) continue;
      indegree.set(d.to, indegree.get(d.to) + 1);
      outgoing.get(d.from).push(d.to);
    }
    const queue = s.tasks.filter(t => indegree.get(t.id) === 0).sort((a, b) => a.start - b.start);
    const result = [];
    while (queue.length) {
      const task = queue.shift();
      result.push(task);
      for (const next of outgoing.get(task.id)) {
        indegree.set(next, indegree.get(next) - 1);
        if (indegree.get(next) === 0) {
          queue.push(byId.get(next));
          queue.sort((a, b) => a.start - b.start);
        }
      }
    }
    for (const task of s.tasks) {
      if (!result.includes(task)) result.push(task);
    }
    return result;
  }

  function rebuild(s, pinned) {
    const fixed = pinned || new Set();
    const byId = new Map(s.tasks.map(t => [t.id, t]));
    const placed = new Map();
    let changed = 0;
    for (const task of topologicalOrder(s)) {
      if (fixed.has(task.id)) {
        placed.set(task.id, task.start);
        continue;
      }
      let minStart = 0, maxStart = s.horizon - task.duration;
      for (const d of s.dependencies) {
        if (d.to !== task.id || !placed.has(d.from)) continue;
        const pred = byId.get(d.from);
        const anchor = d.anchor === "START" ? placed.get(d.from) : placed.get(d.from) + pred.duration;
        minStart = Math.max(minStart, anchor + d.minDelay);
        if (d.maxDelay < INF) maxStart = Math.min(maxStart, anchor + d.maxDelay);
      }
      const busy = s.tasks.filter(t => t.resource === task.resource && placed.has(t.id))
        .map(t => [placed.get(t.id), placed.get(t.id) + t.duration])
        .sort((a, b) => a[0] - b[0]);
      const windows = windowsOf(s, task.resource);
      const original = task.start;
      let chosen = null;
      for (let offset = 0; offset <= s.horizon && chosen === null; offset++) {
        for (const start of [original - offset, original + offset]) {
          if (start < minStart || start > maxStart) continue;
          if (!fitsWindow(windows, start, task.duration)) continue;
          const end = start + task.duration;
          if (busy.some(([a, b]) => start < b && a < end)) continue;
          chosen = start;
          break;
        }
      }
      if (chosen !== null && chosen !== task.start) {
        task.start = chosen;
        task.end = chosen + task.duration;
        changed++;
      }
      placed.set(task.id, task.start);
    }
    return changed;
  }

  function repair(s, pinned) {
    const fixed = pinned || new Set();
    const order = topologicalOrder(s);
    let changed = 0;
    for (let round = 0; round < s.tasks.length + 2; round++) {
      let roundChanged = false;
      for (const task of order) {
        if (fixed.has(task.id)) continue;
        if (violations(s, task, task.start, task.duration).length === 0) continue;
        const snap = snapStart(s, task, task.start, task.duration);
        if (snap.start !== null && snap.start !== task.start) {
          task.start = snap.start;
          task.end = snap.start + task.duration;
          changed++;
          roundChanged = true;
        }
      }
      if (!roundChanged) break;
    }
    if (check(s).conflicts.size > 0) {
      changed += rebuild(s, fixed);
    }
    return { changed, remaining: check(s).conflicts.size };
  }

  return { check, violations, snapStart, snapDuration, repair };
})();
