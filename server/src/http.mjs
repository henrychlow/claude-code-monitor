import { createServer as createHttpServer } from "node:http";
import { isAuthorized, isLocalRequest } from "./auth.mjs";

const MAX_BODY = 1024 * 1024;

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on("data", (c) => {
      size += c.length;
      if (size > MAX_BODY) {
        reject(new Error("too large"));
        req.destroy();
        return;
      }
      chunks.push(c);
    });
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

function send(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, { "content-type": "application/json", "content-length": Buffer.byteLength(body) });
  res.end(body);
}

const ANSWER_TIMEOUT = "No response from phone within 5 minutes";

export function createServer(deps) {
  const { token, hostIp, registry, actions, queue, spawnResume, isPhoneTurn = () => false, heartbeatMs = 15_000 } = deps;
  const sse = new Set();
  let notifyTimer = null;

  async function pushAll() {
    const snap = await registry.snapshot();
    const payload = `event: state\ndata: ${JSON.stringify(snap)}\n\n`;
    for (const r of sse) {
      try {
        r.write(payload);
      } catch {}
    }
  }
  function notify() {
    if (notifyTimer) return;
    notifyTimer = setTimeout(() => {
      notifyTimer = null;
      pushAll().catch(() => {});
    }, 100);
  }

  const prevOnChange = actions.onChange;
  actions.onChange = () => {
    prevOnChange?.();
    notify();
  };

  function spawnNow(sessionId, text) {
    const cwd = registry.cwd(sessionId);
    if (!cwd) return false;
    spawnResume({
      sessionId,
      cwd,
      mode: registry.permissionMode(sessionId),
      text,
      onExit: () => {
        notify();
        flush(sessionId);
      },
    });
    return true;
  }

  function flush(sessionId) {
    if (isPhoneTurn(sessionId) || registry.isBusy(sessionId) || actions.forSession(sessionId).length) return;
    if (!queue.size(sessionId)) return;
    const cwd = registry.cwd(sessionId);
    if (!cwd) return; // leave queued until cwd is known
    const item = queue.drain(sessionId);
    if (!item) return;
    notify();
    spawnNow(sessionId, item.text);
  }

  async function route(req, res) {
    const url = new URL(req.url, "http://x");
    const path = url.pathname;
    const method = req.method;

    if (path.startsWith("/hook/")) {
      if (!isLocalRequest(req, hostIp)) return send(res, 403, { error: "local only" });
      return hookRoute(method, path, req, res);
    }
    if (!isAuthorized(req, token)) return send(res, 401, { error: "unauthorized" });

    if (method === "GET" && path === "/health") return send(res, 200, { ok: true });
    if (method === "GET" && path === "/api/state") return send(res, 200, await registry.snapshot());
    if (method === "GET" && path === "/api/archive") return send(res, 200, { sessions: await registry.archive() });

    if (method === "GET" && path === "/api/stream") {
      res.writeHead(200, { "content-type": "text/event-stream", "cache-control": "no-cache", connection: "keep-alive" });
      res.write(": connected\n\n");
      sse.add(res);
      res.on("close", () => sse.delete(res));
      const snap = await registry.snapshot();
      if (!res.writableEnded) res.write(`event: state\ndata: ${JSON.stringify(snap)}\n\n`);
      return;
    }

    let m;
    if (method === "GET" && (m = path.match(/^\/api\/sessions\/([^/]+)$/))) {
      const s = await registry.session(decodeURIComponent(m[1]));
      return s ? send(res, 200, s) : send(res, 404, { error: "not found" });
    }

    if (method === "POST" && (m = path.match(/^\/api\/sessions\/([^/]+)\/decision$/))) {
      const sessionId = decodeURIComponent(m[1]);
      const body = JSON.parse((await readBody(req)) || "{}");
      const pending = actions.list().find((a) => a.id === body.actionId);
      if (!pending || pending.sessionId !== sessionId) return send(res, 404, { error: "no such action" });
      if (!actions.resolve(pending.id, body)) return send(res, 400, { error: "invalid decision" });
      return send(res, 200, { ok: true });
    }

    if (method === "POST" && (m = path.match(/^\/api\/sessions\/([^/]+)\/prompt$/))) {
      const sessionId = decodeURIComponent(m[1]);
      const body = JSON.parse((await readBody(req)) || "{}");
      if (typeof body.text !== "string" || !body.text.trim()) return send(res, 400, { error: "text required" });
      const s = await registry.session(sessionId);
      if (!s) return send(res, 404, { error: "session not found" });
      const busy = registry.isBusy(sessionId) || isPhoneTurn(sessionId) || s.pending.length > 0 || queue.size(sessionId) > 0;
      if (busy) {
        const item = queue.enqueue(sessionId, body.text);
        notify();
        return send(res, 200, { queued: true, id: item.id });
      }
      if (!spawnNow(sessionId, body.text)) return send(res, 409, { error: "session cwd unknown" });
      return send(res, 200, { queued: false });
    }

    if (method === "DELETE" && (m = path.match(/^\/api\/sessions\/([^/]+)\/queue\/([^/]+)$/))) {
      const ok = queue.cancel(decodeURIComponent(m[1]), decodeURIComponent(m[2]));
      if (!ok) return send(res, 404, { error: "not queued" });
      notify();
      res.writeHead(204);
      return res.end();
    }

    return send(res, 404, { error: "not found" });
  }

  async function hookRoute(method, path, req, res) {
    if (method !== "POST") return send(res, 404, { error: "not found" });
    const body = JSON.parse((await readBody(req)) || "{}");
    if (path === "/hook/event") {
      if (body.session_id) registry.registerHook(body.session_id, body);
      if (body.hook_event_name === "Stop" && body.session_id) flush(body.session_id);
      notify();
      res.writeHead(204);
      return res.end();
    }
    if (path !== "/hook/permission-request" && path !== "/hook/question") return send(res, 404, { error: "not found" });

    const sessionId = body.session_id;
    if (!sessionId || typeof sessionId !== "string") return send(res, 400, { error: "session_id required" });
    registry.registerHook(sessionId, body);
    notify();

    const kind = path === "/hook/question" ? "question" : "permission";
    const questions = body.tool_input?.questions ?? [];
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

    if (kind === "permission") {
      if (d?.decision === "allow") {
        return send(res, 200, { hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "allow" } } });
      }
      if (d?.decision === "deny") {
        return send(res, 200, {
          hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "deny", message: "Denied from phone", interrupt: false } },
        });
      }
      if (isPhoneTurn(sessionId)) {
        return send(res, 200, {
          hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "deny", message: ANSWER_TIMEOUT, interrupt: false } },
        });
      }
      res.writeHead(204);
      return res.end();
    }

    if (d?.answers) {
      return send(res, 200, {
        hookSpecificOutput: { hookEventName: "PreToolUse", permissionDecision: "allow", updatedInput: { questions, answers: d.answers } },
      });
    }
    if (isPhoneTurn(sessionId)) {
      return send(res, 200, {
        hookSpecificOutput: { hookEventName: "PreToolUse", permissionDecision: "deny", permissionDecisionReason: ANSWER_TIMEOUT },
      });
    }
    res.writeHead(204);
    return res.end();
  }

  const server = createHttpServer((req, res) => {
    route(req, res).catch(() => {
      try {
        if (!res.headersSent) send(res, 500, { error: "internal" });
        else res.end();
      } catch {}
    });
  });
  server.notify = notify;
  server.flush = flush;

  const hb = setInterval(() => {
    for (const r of sse) {
      try {
        r.write(": ping\n\n");
      } catch {}
    }
  }, heartbeatMs);
  server.on("close", () => {
    clearInterval(hb);
    clearTimeout(notifyTimer);
    for (const r of sse) {
      try {
        r.end();
      } catch {}
    }
    sse.clear();
  });
  return server;
}
