import { createServer as createHttpServer } from "node:http";
import { createHash } from "node:crypto";
import { isAuthorized, isLocalRequest } from "./auth.mjs";
import { isValidSessionId } from "./ids.mjs";
import { validateQuestions } from "./actions.mjs";

const MAX_BODY = 1024 * 1024;
const DEFAULT_BODY_TIMEOUT_MS = 5_000;
const MAX_SSE_BUFFER = 1024 * 1024;
const IDEMPOTENCY_TTL_MS = 5 * 60_000;
const MAX_IDEMPOTENCY_ENTRIES = 256;
const ANSWER_TIMEOUT = "No response from phone within 5 minutes";

export class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

/** One JSON-object parser for every route body; rejects malformed/non-object input as 400. */
export function parseJsonObject(text) {
  if (!text || !text.trim()) return {};
  let value;
  try {
    value = JSON.parse(text);
  } catch {
    throw new HttpError(400, "invalid JSON");
  }
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new HttpError(400, "JSON object required");
  }
  return value;
}

function readBody(req, { maxBytes = MAX_BODY, timeoutMs = DEFAULT_BODY_TIMEOUT_MS } = {}) {
  return new Promise((resolve, reject) => {
    let settled = false;
    let size = 0;
    let tooLarge = false;
    const chunks = [];
    const cleanup = () => {
      clearTimeout(timer);
      req.off("data", onData);
      req.off("end", onEnd);
      req.off("error", onError);
      req.off("aborted", onAborted);
    };
    const finish = (err, value) => {
      if (settled) return;
      settled = true;
      cleanup();
      if (err) reject(err);
      else resolve(value);
    };
    const onData = (chunk) => {
      size += chunk.length;
      if (size > maxBytes) {
        tooLarge = true;
        chunks.length = 0;
        return; // keep draining the request instead of destroying the socket
      }
      if (!tooLarge) chunks.push(chunk);
    };
    const onEnd = () => {
      if (tooLarge) finish(new HttpError(413, "request body too large"));
      else finish(null, Buffer.concat(chunks).toString("utf8"));
    };
    const onError = (err) => finish(err);
    const onAborted = () => finish(new HttpError(400, "request aborted"));
    const timer = setTimeout(() => {
      finish(new HttpError(408, "request body timeout"));
      req.resume();
    }, timeoutMs);
    timer.unref?.();
    req.on("data", onData);
    req.on("end", onEnd);
    req.on("error", onError);
    req.on("aborted", onAborted);
  });
}

function decodeSegment(raw) {
  try {
    return decodeURIComponent(raw);
  } catch {
    throw new HttpError(400, "invalid path encoding");
  }
}

function decodeSessionId(raw) {
  const id = decodeSegment(raw);
  if (!isValidSessionId(id)) throw new HttpError(400, "invalid session id");
  return id;
}

function send(res, status, obj, extraHeaders = {}) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    "content-type": "application/json",
    "content-length": Buffer.byteLength(body),
    "cache-control": "no-store",
    ...extraHeaders,
  });
  res.end(body);
}

function methodNotAllowed(res, allow) {
  send(res, 405, { error: "method not allowed" }, { Allow: allow.join(", ") });
}

export function createServer(deps) {
  const {
    token,
    hostIp,
    registry,
    actions,
    queue,
    spawnResume,
    isPhoneTurn = () => false,
    isShuttingDown = () => false,
    heartbeatMs = 15_000,
    maxBodyBytes = MAX_BODY,
    bodyTimeoutMs = DEFAULT_BODY_TIMEOUT_MS,
    maxSseBufferBytes = MAX_SSE_BUFFER,
    idempotencyTtlMs = IDEMPOTENCY_TTL_MS,
    maxIdempotencyEntries = MAX_IDEMPOTENCY_ENTRIES,
  } = deps;
  const bodyOpts = { maxBytes: maxBodyBytes, timeoutMs: bodyTimeoutMs };
  const readJson = async (req) => parseJsonObject(await readBody(req, bodyOpts));
  const clients = new Map(); // res -> { ready }
  let notifyTimer = null;
  let pushing = false;
  let dirty = false;
  let lastSignature = null;

  function dropClient(res) {
    clients.delete(res);
    try {
      res.destroy();
    } catch {}
  }

  function writeClient(client, chunk) {
    const res = client.res;
    if (res.writableEnded || res.destroyed) return false;
    const before = typeof res.writableLength === "number" ? res.writableLength : 0;
    if (before > maxSseBufferBytes) return false;
    try {
      res.write(chunk);
    } catch {
      return false;
    }
    const after = typeof res.writableLength === "number" ? res.writableLength : 0;
    return after <= maxSseBufferBytes;
  }

  async function pushState() {
    if (clients.size === 0) return;
    let snap;
    try {
      snap = await registry.snapshot();
    } catch {
      return;
    }
    if (clients.size === 0) return;
    const data = JSON.stringify(snap);
    const signature = createHash("sha256").update(data).digest("hex");
    const changed = signature !== lastSignature;
    let hasUnready = false;
    for (const client of clients.values()) {
      if (!client.ready) {
        hasUnready = true;
        break;
      }
    }
    if (!changed && !hasUnready) return;
    const payload = `event: state\ndata: ${data}\n\n`;
    lastSignature = signature;
    for (const [res, client] of [...clients]) {
      if (!changed && client.ready) continue;
      if (!writeClient(client, payload)) {
        dropClient(res);
        continue;
      }
      client.ready = true;
    }
  }

  async function runPushLoop() {
    if (pushing) {
      dirty = true;
      return;
    }
    pushing = true;
    try {
      do {
        dirty = false;
        await pushState();
      } while (dirty && clients.size > 0);
    } finally {
      pushing = false;
    }
  }

  function schedulePush(immediate = false) {
    if (clients.size === 0) return;
    if (pushing) {
      dirty = true;
      return;
    }
    if (notifyTimer) {
      if (!immediate) return;
      clearTimeout(notifyTimer);
      notifyTimer = null;
    }
    notifyTimer = setTimeout(() => {
      notifyTimer = null;
      runPushLoop();
    }, immediate ? 0 : 100);
  }

  function notify() {
    if (clients.size === 0) return;
    schedulePush(false);
  }

  const prevOnChange = actions.onChange;
  actions.onChange = () => {
    prevOnChange?.();
    notify();
  };

  function spawnNow(sessionId, text, { onStarted, onSpawnError } = {}) {
    if (isShuttingDown() || !registry.agentsFresh) return false;
    const cwd = registry.cwd(sessionId);
    if (!cwd) return false;
    const requestedMode = registry.permissionMode(sessionId);
    // Phone turns must not silently auto-bypass approvals; resume them in default mode.
    const mode = requestedMode === "bypassPermissions" ? "default" : requestedMode;
    let started = false;
    let spawnErrorReported = false;
    const markStarted = () => {
      if (started) return;
      started = true;
      try {
        onStarted?.();
      } catch {}
      notify();
    };
    const failSpawn = () => {
      if (spawnErrorReported) return;
      spawnErrorReported = true;
      try {
        onSpawnError?.();
      } catch {}
    };
    try {
      const child = spawnResume({
        sessionId,
        cwd,
        mode,
        text,
        onStart: markStarted,
        onSpawnError: failSpawn,
        onExit: () => {
          notify();
          if (!isShuttingDown() && started) flush(sessionId);
        },
      });
      if (child === null) {
        failSpawn();
        return false;
      }
      if (!child || typeof child.once !== "function") {
        // Lightweight test/embedding stubs do not expose a ChildProcess "spawn" event.
        markStarted();
      }
      return true;
    } catch {
      failSpawn();
      return false;
    }
  }

  const flushing = new Set();
  function flush(sessionId) {
    if (isShuttingDown() || !registry.agentsFresh) return;
    if (isPhoneTurn(sessionId) || registry.isBusy(sessionId) || actions.forSession(sessionId).length) return;
    if (flushing.has(sessionId)) return;
    const item = queue.peek(sessionId);
    if (!item) return;
    const cwd = registry.cwd(sessionId);
    if (!cwd) return; // leave queued until cwd is known
    flushing.add(sessionId);
    let removed = false;
    try {
      const ok = spawnNow(sessionId, item.text, {
        onStarted: () => {
          try {
            removed = queue.remove(sessionId, item.id);
          } catch (e) {
            console.error("queue remove failed:", e.message);
          }
          notify();
        },
        onSpawnError: () => {
          if (removed) {
            try {
              queue.requeueFront(sessionId, item);
              removed = false;
            } catch {}
          }
        },
      });
      if (!ok && removed) {
        try {
          queue.requeueFront(sessionId, item);
          removed = false;
        } catch {}
      }
    } finally {
      flushing.delete(sessionId);
    }
  }

  const idempotency = new Map();

  function pruneIdempotency() {
    const now = Date.now();
    for (const [key, entry] of idempotency) {
      if (entry.expiresAt <= now) idempotency.delete(key);
    }
    while (idempotency.size >= maxIdempotencyEntries) {
      const oldest = idempotency.keys().next().value;
      if (oldest === undefined) break;
      idempotency.delete(oldest);
    }
  }

  function getIdempotencyKey(req, body) {
    const raw = req.headers?.["idempotency-key"] ?? req.headers?.["x-idempotency-key"] ?? body?.idempotencyKey;
    if (typeof raw !== "string") return null;
    const key = raw.trim();
    return key && key.length <= 200 ? key : null;
  }

  function cachedIdempotent(cacheKey) {
    if (!cacheKey) return null;
    const entry = idempotency.get(cacheKey);
    if (!entry) return null;
    if (entry.expiresAt <= Date.now()) {
      idempotency.delete(cacheKey);
      return null;
    }
    return entry;
  }

  function rememberIdempotent(cacheKey, body) {
    if (!cacheKey) return;
    pruneIdempotency();
    idempotency.set(cacheKey, {
      status: 200,
      body,
      expiresAt: Date.now() + idempotencyTtlMs,
    });
  }

  async function route(req, res) {
    let url;
    try {
      url = new URL(req.url ?? "/", "http://x");
    } catch {
      throw new HttpError(400, "invalid URL");
    }
    const path = url.pathname;
    const method = req.method;

    if (path.startsWith("/hook/")) {
      if (!isLocalRequest(req, hostIp)) return send(res, 403, { error: "local only" });
      const headers = req.headers ?? {};
      if ("origin" in headers || "referer" in headers) return send(res, 403, { error: "browser requests not allowed" });
      if (!isAuthorized(req, token)) return send(res, 401, { error: "unauthorized" });
      return hookRoute(method, path, req, res);
    }
    if (!isAuthorized(req, token)) return send(res, 401, { error: "unauthorized" });

    if (path === "/health") {
      if (method === "HEAD") {
        const body = JSON.stringify({ ok: true });
        res.writeHead(200, {
          "content-type": "application/json",
          "content-length": Buffer.byteLength(body),
          "cache-control": "no-store",
        });
        return res.end();
      }
      if (method !== "GET") return methodNotAllowed(res, ["GET", "HEAD"]);
      return send(res, 200, { ok: true });
    }
    if (path === "/api/state") {
      if (method !== "GET") return methodNotAllowed(res, ["GET"]);
      return send(res, 200, await registry.snapshot());
    }
    if (path === "/api/archive") {
      if (method !== "GET") return methodNotAllowed(res, ["GET"]);
      return send(res, 200, { sessions: await registry.archive() });
    }
    if (path === "/api/stream") {
      if (method !== "GET") return methodNotAllowed(res, ["GET"]);
      res.writeHead(200, {
        "content-type": "text/event-stream",
        "cache-control": "no-store",
        connection: "keep-alive",
      });
      res.write("retry: 1000\n\n: connected\n\n");
      const client = { res, ready: false };
      clients.set(res, client);
      res.on("close", () => clients.delete(res));
      res.on("error", () => clients.delete(res));
      schedulePush(true);
      return;
    }

    let m;
    if ((m = path.match(/^\/api\/sessions\/([^/]+)$/))) {
      if (method !== "GET") return methodNotAllowed(res, ["GET"]);
      const s = await registry.session(decodeSessionId(m[1]));
      return s ? send(res, 200, s) : send(res, 404, { error: "not found" });
    }

    if ((m = path.match(/^\/api\/sessions\/([^/]+)\/decision$/))) {
      if (method !== "POST") return methodNotAllowed(res, ["POST"]);
      const sessionId = decodeSessionId(m[1]);
      const body = await readJson(req);
      const pending = actions.list().find((a) => a.id === body.actionId);
      if (!pending || pending.sessionId !== sessionId) return send(res, 404, { error: "no such action" });
      if (!actions.resolve(pending.id, body)) return send(res, 400, { error: "invalid decision" });
      return send(res, 200, { ok: true });
    }

    if ((m = path.match(/^\/api\/sessions\/([^/]+)\/prompt$/))) {
      if (method !== "POST") return methodNotAllowed(res, ["POST"]);
      const sessionId = decodeSessionId(m[1]);
      const body = await readJson(req);
      if (typeof body.text !== "string" || !body.text.trim()) return send(res, 400, { error: "text required" });
      const idemKey = getIdempotencyKey(req, body);
      const cacheKey = idemKey ? `${sessionId}\u0000${idemKey}` : null;
      const cached = cachedIdempotent(cacheKey);
      if (cached) return send(res, cached.status, cached.body);

      const s = await registry.session(sessionId);
      if (!s) return send(res, 404, { error: "session not found" });
      const busy =
        !registry.agentsFresh ||
        registry.isBusy(sessionId) ||
        isPhoneTurn(sessionId) ||
        s.pending.length > 0 ||
        queue.size(sessionId) > 0;
      if (busy) {
        let item;
        try {
          item = queue.enqueue(sessionId, body.text);
        } catch (e) {
          if (e?.code === "QUEUE_FULL") throw new HttpError(429, e.message);
          throw new HttpError(500, "couldn't save prompt queue");
        }
        notify();
        const response = { queued: true, id: item.id };
        rememberIdempotent(cacheKey, response);
        return send(res, 200, response);
      }
      if (!registry.cwd(sessionId)) return send(res, 409, { error: "session cwd unknown" });
      if (!spawnNow(sessionId, body.text)) return send(res, 500, { error: "failed to start session" });
      const response = { queued: false };
      rememberIdempotent(cacheKey, response);
      return send(res, 200, response);
    }

    if ((m = path.match(/^\/api\/sessions\/([^/]+)\/queue\/([^/]+)$/))) {
      if (method !== "DELETE") return methodNotAllowed(res, ["DELETE"]);
      const sessionId = decodeSessionId(m[1]);
      const qid = decodeSegment(m[2]);
      let ok;
      try {
        ok = queue.cancel(sessionId, qid);
      } catch {
        throw new HttpError(500, "couldn't save prompt queue");
      }
      if (!ok) return send(res, 404, { error: "not queued" });
      notify();
      res.writeHead(204, { "cache-control": "no-store" });
      return res.end();
    }

    return send(res, 404, { error: "not found" });
  }

  async function hookRoute(method, path, req, res) {
    const known = path === "/hook/event" || path === "/hook/permission-request" || path === "/hook/question";
    if (!known) return send(res, 404, { error: "not found" });
    if (method !== "POST") return methodNotAllowed(res, ["POST"]);
    const body = await readJson(req);
    if (path === "/hook/event") {
      if (body.session_id !== undefined && !isValidSessionId(body.session_id)) {
        return send(res, 400, { error: "invalid session_id" });
      }
      if (body.session_id) registry.registerHook(body.session_id, body);
      if (body.hook_event_name === "Stop" && body.session_id) flush(body.session_id);
      notify();
      res.writeHead(204, { "cache-control": "no-store" });
      return res.end();
    }

    const sessionId = body.session_id;
    if (!sessionId || typeof sessionId !== "string") return send(res, 400, { error: "session_id required" });
    if (!isValidSessionId(sessionId)) return send(res, 400, { error: "invalid session_id" });

    const kind = path === "/hook/question" ? "question" : "permission";
    const questions = Array.isArray(body.tool_input?.questions) ? body.tool_input.questions : [];
    if (kind === "question") {
      const error = validateQuestions(questions);
      if (error) return send(res, 400, { error });
    }
    registry.registerHook(sessionId, body);
    notify();

    const phoneTurnAtRequest = isPhoneTurn(sessionId);
    const before = new Set(actions.list().map((a) => a.id));
    const decisionPromise = actions.request({
      sessionId,
      kind,
      payload: kind === "permission" ? { toolName: body.tool_name, toolInput: body.tool_input ?? {} } : { questions },
    });
    const item = actions.list().find((a) => !before.has(a.id));
    const onClose = () => {
      if (!res.writableEnded && item) actions.cancel(item.id);
    };
    res.on("close", onClose);
    const d = await decisionPromise;
    res.off("close", onClose);
    if (res.writableEnded || res.destroyed) return;

    const isPhone = phoneTurnAtRequest || isPhoneTurn(sessionId);
    if (kind === "permission") {
      if (d?.decision === "allow") {
        return send(res, 200, { hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "allow" } } });
      }
      if (d?.decision === "deny") {
        return send(res, 200, {
          hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "deny", message: "Denied from phone", interrupt: false } },
        });
      }
      if (isPhone) {
        return send(res, 200, {
          hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "deny", message: ANSWER_TIMEOUT, interrupt: false } },
        });
      }
      res.writeHead(204, { "cache-control": "no-store" });
      return res.end();
    }

    if (d?.answers) {
      return send(res, 200, {
        hookSpecificOutput: { hookEventName: "PreToolUse", permissionDecision: "allow", updatedInput: { questions, answers: d.answers } },
      });
    }
    if (isPhone) {
      return send(res, 200, {
        hookSpecificOutput: { hookEventName: "PreToolUse", permissionDecision: "deny", permissionDecisionReason: ANSWER_TIMEOUT },
      });
    }
    res.writeHead(204, { "cache-control": "no-store" });
    return res.end();
  }

  const server = createHttpServer((req, res) => {
    route(req, res).catch((err) => {
      try {
        if (res.writableEnded) return;
        if (err instanceof HttpError) send(res, err.status, { error: err.message });
        else if (!res.headersSent) send(res, 500, { error: "internal" });
        else res.end();
      } catch {}
    });
  });
  server.notify = notify;
  server.flush = flush;

  const hb = setInterval(() => {
    for (const [res, client] of [...clients]) {
      if (!writeClient(client, ": ping\n\n")) dropClient(res);
    }
  }, heartbeatMs);
  server.on("close", () => {
    clearInterval(hb);
    clearTimeout(notifyTimer);
    for (const res of [...clients.keys()]) {
      try {
        res.end();
      } catch {}
    }
    clients.clear();
  });
  return server;
}
