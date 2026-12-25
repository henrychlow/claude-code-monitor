import { readFileSync, statSync, readdirSync } from "node:fs";
import { basename, join } from "node:path";
import { summarizeTranscript } from "./transcript.mjs";
import { findTranscript } from "./agents.mjs";

export class Registry {
  constructor({ projectsDir, agents, actions, queue, isPhoneTurn = () => false, now = Date.now, windowMs = 30 * 60_000 }) {
    this.projectsDir = projectsDir;
    this.agents = agents;
    this.actions = actions;
    this.queue = queue;
    this.isPhoneTurn = isPhoneTurn;
    this.now = now;
    this.windowMs = windowMs;
    this.agentList = [];
    this.hooks = new Map();
    this.cache = new Map();
  }

  registerHook(sessionId, stdin = {}) {
    if (!sessionId) return;
    const h = this.hooks.get(sessionId) ?? { permissionMode: "default" };
    if (stdin.transcript_path) h.transcriptPath = stdin.transcript_path;
    if (stdin.cwd) h.cwd = stdin.cwd;
    if (stdin.context_window) {
      const cw = stdin.context_window;
      h.contextWindow = typeof cw === "number" ? cw : (cw.context_window_size ?? null);
    }
    if (stdin.permission_mode) h.permissionMode = stdin.permission_mode;
    if (stdin.model) h.model = stdin.model;
    this.hooks.set(sessionId, h);
  }

  cwd(id) {
    return this.hooks.get(id)?.cwd ?? this.summaries?.get(id)?.cwd ?? this.agentList.find((a) => a.sessionId === id)?.cwd ?? null;
  }

  isBusy(id) {
    const st = this.agentStatus(id);
    return st === "busy" || st === "waiting";
  }

  permissionMode(id) {
    return this.hooks.get(id)?.permissionMode ?? "default";
  }

  agentStatus(id) {
    return this.agentList.find((a) => a.sessionId === id)?.status ?? null;
  }

  async refresh() {
    this.agentList = await this.agents();
    this.summaries = new Map();
    for (const id of this.candidateIds()) {
      const s = await this.summary(id);
      if (s) this.summaries.set(id, s);
    }
  }

  candidateIds() {
    return new Set([
      ...this.agentList.map((a) => a.sessionId),
      ...this.hooks.keys(),
      ...this.actions.list().map((a) => a.sessionId),
      ...this.recentTranscriptIds(),
    ]);
  }

  recentTranscriptIds() {
    const ids = [];
    let dirs = [];
    try {
      dirs = readdirSync(this.projectsDir);
    } catch {
      return ids;
    }
    for (const d of dirs) {
      let files = [];
      try {
        files = readdirSync(join(this.projectsDir, d));
      } catch {
        continue;
      }
      for (const f of files) {
        if (!f.endsWith(".jsonl")) continue;
        try {
          if (this.now() - statSync(join(this.projectsDir, d, f)).mtimeMs <= this.windowMs) ids.push(basename(f, ".jsonl"));
        } catch {}
      }
    }
    return ids;
  }

  async summary(id) {
    const file = this.hooks.get(id)?.transcriptPath ?? this.summaries?.get(id)?.file ?? (await findTranscript(id, this.projectsDir));
    if (!file) return null;
    let st;
    try {
      st = statSync(file);
    } catch {
      return null;
    }
    const hit = this.cache.get(id);
    if (hit && hit.file === file && hit.mtimeMs === st.mtimeMs && hit.size === st.size) return hit.summary;
    let text;
    try {
      text = readFileSync(file, "utf8");
    } catch {
      return null;
    }
    const summary = summarizeTranscript(text);
    this.cache.set(id, { file, mtimeMs: st.mtimeMs, size: st.size, summary });
    this.summaries ??= new Map();
    this.summaries.set(id, summary);
    return { ...summary, file };
  }

  async build(id, activityLimit, { includeOutside = false } = {}) {
    const agent = this.agentList.find((a) => a.sessionId === id);
    const hook = this.hooks.get(id);
    const summary = this.summaries?.get(id) ?? (await this.summary(id));
    const pending = this.actions.forSession(id);
    const queue = this.queue.list(id);
    const phoneTurn = this.isPhoneTurn(id);
    const lastActivity = summary?.lastActivity ?? null;
    const recent = lastActivity && this.now() - Date.parse(lastActivity) <= this.windowMs;
    if (includeOutside) {
      if (!summary && !agent && !hook && !pending.length && !queue.length && !phoneTurn) return null;
    } else if (!agent && !pending.length && !queue.length && !phoneTurn && !recent) {
      return null;
    }
    const status = pending.length
      ? "waiting"
      : agent?.status === "waiting"
        ? "waiting"
        : agent?.status === "busy" || phoneTurn
          ? "working"
          : "idle";
    const cwd = this.cwd(id) ?? "";
    return {
      id,
      title: summary?.customTitle || agent?.name || summary?.title || id.slice(0, 8),
      cwd,
      project: basename(cwd),
      status,
      waitingFor: agent?.waitingFor ?? (pending.length ? (pending[0].kind === "question" ? "question" : "approval") : null),
      activity: (summary?.activity ?? []).slice(-activityLimit),
      usage: summary?.usage ?? { input: 0, output: 0, cacheRead: 0, cacheWrite: 0 },
      context: { tokens: summary?.context?.tokens ?? 0, window: hook?.contextWindow ?? null },
      startedAt: summary?.startedAt ?? null,
      turnStartedAt: summary?.turnStartedAt ?? null,
      lastActivity,
      pending,
      queue,
    };
  }

  async snapshot({ activityLimit = 20 } = {}) {
    const sessions = [];
    for (const id of this.candidateIds()) {
      const s = await this.build(id, activityLimit);
      if (s) sessions.push(s);
    }
    sessions.sort((x, y) => (y.lastActivity ?? "").localeCompare(x.lastActivity ?? ""));
    return { sessions };
  }

  async session(id, { activityLimit = 200 } = {}) {
    return this.build(id, activityLimit, { includeOutside: true });
  }

  async archive(limit = 50) {
    const inOffice = new Set((await this.snapshot()).sessions.map((s) => s.id));
    const entries = [];
    let dirs = [];
    try {
      dirs = readdirSync(this.projectsDir);
    } catch {
      return [];
    }
    for (const d of dirs) {
      let files = [];
      try {
        files = readdirSync(join(this.projectsDir, d));
      } catch {
        continue;
      }
      for (const f of files) {
        if (!f.endsWith(".jsonl")) continue;
        const id = basename(f, ".jsonl");
        if (inOffice.has(id)) continue;
        const file = join(this.projectsDir, d, f);
        let mtimeMs = 0;
        let summary = null;
        try {
          mtimeMs = statSync(file).mtimeMs;
          summary = summarizeTranscript(readFileSync(file, "utf8"), { maxActivity: 0 });
        } catch {
          continue;
        }
        entries.push({
          id,
          title: summary.customTitle || summary.title || id.slice(0, 8),
          cwd: summary.cwd,
          project: basename(summary.cwd || d),
          lastActivity: summary.lastActivity,
          mtimeMs,
        });
      }
    }
    entries.sort((x, y) => y.mtimeMs - x.mtimeMs);
    return entries.slice(0, limit).map(({ mtimeMs, ...rest }) => rest);
  }

  activeCount() {
    return this.agentList.filter((a) => a.status === "busy" || a.status === "waiting").length + this.actions.list().length;
  }
}
