import { readFileSync, statSync, readdirSync, realpathSync, lstatSync } from "node:fs";
import { basename, join, resolve, sep } from "node:path";
import { summarizeTranscript } from "./transcript.mjs";
import { isValidSessionId } from "./ids.mjs";

const PERMISSION_MODES = new Set(["default", "acceptEdits", "plan", "bypassPermissions", "dontAsk"]);

function isExistingDirectory(path) {
  if (typeof path !== "string" || !path) return false;
  try {
    return statSync(path).isDirectory();
  } catch {
    return false;
  }
}

function isFiniteNumber(v) {
  return typeof v === "number" && Number.isFinite(v) && v >= 0;
}

function projectName(cwd) {
  const base = basename(cwd || "");
  return base === "." || base === ".." ? "" : base;
}

function sanitizeAgent(a) {
  if (!a || typeof a !== "object" || Array.isArray(a)) return null;
  if (!isValidSessionId(a.sessionId)) return null;
  const str = (v) => (typeof v === "string" ? v : undefined);
  return {
    sessionId: a.sessionId,
    pid: typeof a.pid === "number" && Number.isFinite(a.pid) ? a.pid : undefined,
    cwd: str(a.cwd),
    status: str(a.status) ?? "idle",
    waitingFor: str(a.waitingFor) ?? null,
    kind: str(a.kind),
    name: str(a.name),
    startedAt: typeof a.startedAt === "number" && Number.isFinite(a.startedAt) ? a.startedAt : undefined,
  };
}

function sortTime(ts) {
  const ms = Date.parse(ts ?? "");
  return Number.isFinite(ms) ? ms : -Infinity;
}

export class Registry {
  constructor({
    projectsDir,
    agents,
    actions,
    queue,
    isPhoneTurn = () => false,
    phoneTurnIds = () => [],
    now = Date.now,
    windowMs = 30 * 60_000,
    cacheTtlMs = 60 * 60_000,
    maxCacheEntries = 256,
    hookTtlMs = 6 * 60 * 60_000,
    maxHooks = 256,
    maxArchiveCacheEntries = 128,
  }) {
    this.projectsDir = projectsDir;
    this.agents = agents;
    this.actions = actions;
    this.queue = queue;
    this.isPhoneTurn = isPhoneTurn;
    this.phoneTurnIds = phoneTurnIds;
    this.now = now;
    this.windowMs = windowMs;
    this.cacheTtlMs = cacheTtlMs;
    this.maxCacheEntries = maxCacheEntries;
    this.hookTtlMs = hookTtlMs;
    this.maxHooks = maxHooks;
    this.maxArchiveCacheEntries = maxArchiveCacheEntries;
    this.agentList = [];
    this.agentsFresh = false;
    this.hooks = new Map();
    this.cache = new Map();
    this.archiveCache = new Map();
    this.scanCache = null;
  }

  isTranscriptPathAllowed(candidate) {
    if (typeof candidate !== "string" || !candidate) return false;
    const root = resolve(this.projectsDir);
    const full = resolve(candidate);
    const inside = (child, parent) => child === parent || child.startsWith(parent + sep);
    if (!inside(full, root) || full === root) return false;
    try {
      const realRoot = realpathSync(root);
      const realFull = realpathSync(full);
      return inside(realFull, realRoot) && realFull !== realRoot;
    } catch {
      // Nonexistent paths may be registered before Claude writes them; existing links must resolve inside too.
      try {
        lstatSync(full);
        return false;
      } catch (e) {
        return e?.code === "ENOENT";
      }
    }
  }

  registerHook(sessionId, stdin = {}) {
    if (!isValidSessionId(sessionId) || !stdin || typeof stdin !== "object" || Array.isArray(stdin)) return;
    const h = this.hooks.get(sessionId) ?? { permissionMode: "default" };
    if (typeof stdin.transcript_path === "string" && this.isTranscriptPathAllowed(stdin.transcript_path)) {
      h.transcriptPath = stdin.transcript_path;
    }
    if (typeof stdin.cwd === "string" && isExistingDirectory(stdin.cwd)) h.cwd = stdin.cwd;
    if (stdin.context_window) {
      const cw = stdin.context_window;
      const value = typeof cw === "number" ? cw : (cw && typeof cw === "object" ? cw.context_window_size : null);
      if (isFiniteNumber(value)) h.contextWindow = value;
    }
    if (typeof stdin.permission_mode === "string" && PERMISSION_MODES.has(stdin.permission_mode)) {
      h.permissionMode = stdin.permission_mode;
    }
    if (typeof stdin.model === "string" && stdin.model) h.model = stdin.model;
    h.updatedAt = this.now();
    this.hooks.set(sessionId, h);
    if (this.hooks.size > this.maxHooks) {
      const entries = [...this.hooks.entries()].sort((a, b) => (a[1].updatedAt ?? 0) - (b[1].updatedAt ?? 0));
      for (let i = 0, remove = this.hooks.size - this.maxHooks; i < remove; i++) this.hooks.delete(entries[i][0]);
    }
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

  scanTranscripts() {
    if (this.scanCache) return this.scanCache;
    const byId = new Map();
    let dirs = [];
    try {
      dirs = readdirSync(this.projectsDir);
    } catch {
      dirs = [];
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
        if (!isValidSessionId(id)) continue;
        const file = join(this.projectsDir, d, f);
        let st;
        try {
          st = statSync(file);
        } catch {
          continue;
        }
        const entry = { id, file, mtimeMs: st.mtimeMs, size: st.size, dir: d };
        const prev = byId.get(id);
        if (!prev || entry.mtimeMs > prev.mtimeMs) byId.set(id, entry);
      }
    }
    const entries = [...byId.values()].sort((a, b) => b.mtimeMs - a.mtimeMs);
    this.scanCache = { byId, entries };
    return this.scanCache;
  }

  recentTranscriptIds() {
    const cutoff = this.now() - this.windowMs;
    return this.scanTranscripts().entries.filter((e) => e.mtimeMs >= cutoff).map((e) => e.id);
  }

  async refresh() {
    // One projects-dir scan per tick, shared by refresh and snapshot.
    this.scanCache = null;
    let nextAgents = null;
    try {
      nextAgents = await this.agents();
    } catch {
      nextAgents = null;
    }
    if (Array.isArray(nextAgents)) {
      this.agentList = nextAgents.map(sanitizeAgent).filter(Boolean);
      this.agentsFresh = true;
    } else {
      // Keep the last known list; null means the probe failed, not that no sessions exist.
      this.agentsFresh = false;
    }
    const recent = new Set(this.recentTranscriptIds());
    for (const [id, h] of this.hooks) {
      if (!h.transcriptPath) continue;
      try {
        if (this.now() - statSync(h.transcriptPath).mtimeMs <= this.windowMs) recent.add(id);
      } catch {}
    }
    const active = new Set([
      ...this.agentList.map((a) => a.sessionId),
      ...this.actions.list().map((a) => a.sessionId),
      ...(this.queue.keys?.() ?? []),
      ...(this.phoneTurnIds?.() ?? []),
    ]);
    // Hook-only sessions with no active state and no recent transcript are discarded by snapshot;
    // do not spend a transcript read summarizing them.
    const toSummarize = new Set([...active, ...recent]);
    this.summaries = new Map();
    for (const id of toSummarize) {
      const s = await this.summary(id);
      if (s) this.summaries.set(id, s);
    }
    this.pruneIdle(active, recent);
  }

  pruneIdle(active, recent) {
    const now = this.now();
    for (const [id, h] of this.hooks) {
      if (active.has(id)) continue;
      if (now - (h.updatedAt ?? 0) > this.hookTtlMs) this.hooks.delete(id);
    }
    if (this.hooks.size > this.maxHooks) {
      const entries = [...this.hooks.entries()].sort((a, b) => {
        const aa = active.has(a[0]) ? 1 : 0;
        const ba = active.has(b[0]) ? 1 : 0;
        if (aa !== ba) return aa - ba;
        return (a[1].updatedAt ?? 0) - (b[1].updatedAt ?? 0);
      });
      let toRemove = this.hooks.size - this.maxHooks;
      for (const [id] of entries) {
        if (toRemove <= 0) break;
        this.hooks.delete(id);
        toRemove--;
      }
    }
    for (const [id, entry] of this.cache) {
      if (active.has(id) || recent.has(id)) continue;
      if (now - (entry.lastSeen ?? 0) > this.cacheTtlMs) this.cache.delete(id);
    }
    if (this.cache.size > this.maxCacheEntries) {
      const entries = [...this.cache.entries()].sort((a, b) => (a[1].lastSeen ?? 0) - (b[1].lastSeen ?? 0));
      let toRemove = this.cache.size - this.maxCacheEntries;
      for (const [id] of entries) {
        if (toRemove <= 0) break;
        this.cache.delete(id);
        toRemove--;
      }
    }
    for (const [id, entry] of this.archiveCache) {
      if (now - (entry.lastSeen ?? 0) > this.cacheTtlMs) this.archiveCache.delete(id);
    }
    if (this.archiveCache.size > this.maxArchiveCacheEntries) {
      const entries = [...this.archiveCache.entries()].sort((a, b) => (a[1].lastSeen ?? 0) - (b[1].lastSeen ?? 0));
      let toRemove = this.archiveCache.size - this.maxArchiveCacheEntries;
      for (const [id] of entries) {
        if (toRemove <= 0) break;
        this.archiveCache.delete(id);
        toRemove--;
      }
    }
  }

  candidateIds() {
    return new Set([
      ...this.agentList.map((a) => a.sessionId),
      ...this.hooks.keys(),
      ...this.actions.list().map((a) => a.sessionId),
      ...(this.queue.keys?.() ?? []),
      ...(this.phoneTurnIds?.() ?? []),
      ...this.recentTranscriptIds(),
    ]);
  }

  async summary(id) {
    const hookFile = this.hooks.get(id)?.transcriptPath;
    const cached = this.cache.get(id);
    const file =
      hookFile ??
      this.summaries?.get(id)?.file ??
      cached?.file ??
      this.scanTranscripts().byId.get(id)?.file ??
      null;
    if (!file) return null;
    let st;
    try {
      st = statSync(file);
    } catch {
      return null;
    }
    if (cached && cached.file === file && cached.mtimeMs === st.mtimeMs && cached.size === st.size) {
      cached.lastSeen = this.now();
      return { ...cached.summary, file };
    }
    let text;
    try {
      text = readFileSync(file, "utf8");
    } catch {
      return null;
    }
    const summary = summarizeTranscript(text);
    const now = this.now();
    this.cache.set(id, { file, mtimeMs: st.mtimeMs, size: st.size, summary, lastSeen: now });
    if (this.cache.size > this.maxCacheEntries) {
      const entries = [...this.cache.entries()].sort((a, b) => (a[1].lastSeen ?? 0) - (b[1].lastSeen ?? 0));
      for (let i = 0, remove = this.cache.size - this.maxCacheEntries; i < remove; i++) this.cache.delete(entries[i][0]);
    }
    this.summaries ??= new Map();
    this.summaries.set(id, { ...summary, file });
    return { ...summary, file };
  }

  archiveSummary(entry) {
    const now = this.now();
    const cached = this.cache.get(entry.id);
    if (cached && cached.file === entry.file && cached.mtimeMs === entry.mtimeMs && cached.size === entry.size) {
      cached.lastSeen = now;
      return cached.summary;
    }
    const hit = this.archiveCache.get(entry.id);
    if (hit && hit.file === entry.file && hit.mtimeMs === entry.mtimeMs && hit.size === entry.size) {
      hit.lastSeen = now;
      return hit.summary;
    }
    let summary;
    try {
      summary = summarizeTranscript(readFileSync(entry.file, "utf8"), { maxActivity: 0 });
    } catch {
      return null;
    }
    this.archiveCache.set(entry.id, {
      file: entry.file,
      mtimeMs: entry.mtimeMs,
      size: entry.size,
      summary,
      lastSeen: now,
    });
    if (this.archiveCache.size > this.maxArchiveCacheEntries) {
      const entries = [...this.archiveCache.entries()].sort((a, b) => (a[1].lastSeen ?? 0) - (b[1].lastSeen ?? 0));
      for (let i = 0, remove = this.archiveCache.size - this.maxArchiveCacheEntries; i < remove; i++) {
        this.archiveCache.delete(entries[i][0]);
      }
    }
    return summary;
  }

  async build(id, activityLimit, { includeOutside = false } = {}) {
    const agent = this.agentList.find((a) => a.sessionId === id);
    const hook = this.hooks.get(id);
    const pending = this.actions.forSession(id);
    const queue = this.queue.list(id);
    const phoneTurn = this.isPhoneTurn(id) || (this.phoneTurnIds?.() ?? []).includes(id);
    let summary = this.summaries?.get(id);
    if (includeOutside) {
      summary ??= await this.summary(id);
    } else if (!summary) {
      // Normal ticks already populated summaries; keep snapshot usable before the first refresh,
      // but never summarize hook-only sessions that build would discard.
      const active = Boolean(agent) || pending.length > 0 || queue.length > 0 || phoneTurn;
      const entry = this.scanTranscripts().byId.get(id);
      const recentByMtime = entry && this.now() - entry.mtimeMs <= this.windowMs;
      if (active || recentByMtime) summary = await this.summary(id);
    }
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
      project: projectName(cwd),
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
    sessions.sort((x, y) => {
      const tx = sortTime(x.lastActivity);
      const ty = sortTime(y.lastActivity);
      if (tx !== ty) return ty - tx;
      return (y.lastActivity ?? "").localeCompare(x.lastActivity ?? "");
    });
    return { sessions };
  }

  async session(id, { activityLimit = 200 } = {}) {
    return this.build(id, activityLimit, { includeOutside: true });
  }

  async archive(limit = 50) {
    const inOffice = new Set((await this.snapshot()).sessions.map((s) => s.id));
    const candidates = this.scanTranscripts()
      .entries.filter((e) => !inOffice.has(e.id))
      .sort((a, b) => b.mtimeMs - a.mtimeMs)
      .slice(0, limit);
    const result = [];
    for (const entry of candidates) {
      const summary = this.archiveSummary(entry);
      if (!summary) continue;
      result.push({
        id: entry.id,
        title: summary.customTitle || summary.title || entry.id.slice(0, 8),
        cwd: summary.cwd,
        project: projectName(summary.cwd || entry.dir),
        lastActivity: summary.lastActivity,
      });
    }
    return result;
  }

  activeCount() {
    return (
      this.agentList.filter((a) => a.status === "busy" || a.status === "waiting").length +
      this.actions.list().length +
      (this.phoneTurnIds?.() ?? []).length
    );
  }
}
