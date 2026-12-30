import { test } from "node:test";
import assert from "node:assert/strict";
import { request as httpRequest } from "node:http";
import { mkdtempSync, mkdirSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createServer } from "../src/http.mjs";
import { ActionStore } from "../src/actions.mjs";
import { PromptQueue } from "../src/queue.mjs";
import { Registry } from "../src/registry.mjs";

const TOKEN = "tok123";
const QUESTIONS = [{ question: "Pick?", header: "P", options: [{ label: "A", description: "" }, { label: "B", description: "" }], multiSelect: false }];

function transcript(ts, prompt, reply) {
  return [
    { type: "user", timestamp: ts, cwd: "/p/x", message: { role: "user", content: prompt } },
    {
      type: "assistant",
      timestamp: ts,
      message: { id: "m1", role: "assistant", content: [{ type: "text", text: reply }], usage: { input_tokens: 10, output_tokens: 5 } },
    },
  ]
    .map((l) => JSON.stringify(l))
    .join("\n");
}

async function start(t, opts = {}) {
  const {
    agents = [{ sessionId: "a", status: "idle", cwd: "/p/x", waitingFor: null }],
    waitMs = 500,
    phoneTurn = false,
    spawnResume: customSpawn,
    maxBodyBytes,
    bodyTimeoutMs,
    maxSseBufferBytes,
    queue: suppliedQueue,
    heartbeatMs = 50,
  } = opts;
  const root = mkdtempSync(join(tmpdir(), "co-http-"));
  const projects = join(root, "projects");
  mkdirSync(join(projects, "p1"), { recursive: true });
  const now = new Date().toISOString();
  writeFileSync(join(projects, "p1", "a.jsonl"), transcript(now, "Task A", "hi"));
  writeFileSync(join(projects, "p1", "b.jsonl"), transcript(now, "Task B", "hi"));
  writeFileSync(join(projects, "p1", "old.jsonl"), transcript("2026-01-01T00:00:00Z", "Old", "old"));
  const actions = new ActionStore({ waitMs });
  const queue = suppliedQueue ?? new PromptQueue();
  const spawned = [];
  let phone = phoneTurn;
  let agentsData = agents;
  let agentsFail = false;
  const isPhoneTurn = () => phone;
  const spawnResume = (o) => {
    spawned.push(o);
    return customSpawn ? customSpawn(o) : undefined;
  };
  const registry = new Registry({
    projectsDir: projects,
    agents: async () => {
      if (agentsFail) return null;
      return typeof agentsData === "function" ? agentsData() : agentsData;
    },
    actions,
    queue,
    isPhoneTurn,
    phoneTurnIds: () => (phone ? ["a"] : []),
  });
  await registry.refresh();
  const server = createServer({
    token: TOKEN,
    hostIp: "127.0.0.1",
    registry,
    actions,
    queue,
    spawnResume,
    isPhoneTurn,
    heartbeatMs,
    maxBodyBytes,
    bodyTimeoutMs,
    maxSseBufferBytes,
  });
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const base = `http://127.0.0.1:${server.address().port}`;
  t.after(() => new Promise((r) => { server.closeAllConnections?.(); server.close(r); }));
  return {
    base,
    server,
    actions,
    queue,
    spawned,
    registry,
    setPhone: (v) => (phone = v),
    setAgents: (v) => (agentsData = v),
    setAgentsFail: (v) => (agentsFail = v),
  };
}

const auth = { Authorization: `Bearer ${TOKEN}` };
const post = (base, path, body, headers = auth) =>
  fetch(base + path, { method: "POST", headers: { "content-type": "application/json", ...headers }, body: JSON.stringify(body) });
const rawPost = (base, path, body, headers = auth) =>
  fetch(base + path, { method: "POST", headers: { "content-type": "application/json", ...headers }, body });
const hook = (base, path, body, headers = {}) => post(base, path, body, { ...auth, ...headers });
const get = (base, path, headers = auth) => fetch(base + path, { headers });

async function waitFor(fn, ms = 1000) {
  const end = Date.now() + ms;
  while (Date.now() < end) {
    const v = fn();
    if (v) return v;
    await new Promise((r) => setTimeout(r, 10));
  }
  throw new Error("waitFor timeout");
}

test("auth requires bearer on api and health, cookie is rejected", async (t) => {
  const { base } = await start(t);
  assert.equal((await get(base, "/api/state", {})).status, 401);
  assert.equal((await get(base, "/health", {})).status, 401);
  assert.equal((await get(base, "/api/state")).status, 200);
  assert.equal((await get(base, "/api/state", { Cookie: `token=${TOKEN}` })).status, 401);
  const h = await get(base, "/health");
  assert.deepEqual(await h.json(), { ok: true });
});

test("permission hook blocks until phone allows and returns allow JSON", async (t) => {
  const { base, actions } = await start(t);
  const hookRes = hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: { command: "ls" }, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  const [item] = actions.list();
  assert.equal(item.kind, "permission");
  assert.equal(item.toolName, "Bash");
  const d = await post(base, "/api/sessions/a/decision", { actionId: item.id, decision: "allow" });
  assert.equal(d.status, 200);
  const out = await (await hookRes).json();
  assert.deepEqual(out, { hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "allow" } } });
});

test("permission deny path returns deny JSON", async (t) => {
  const { base, actions } = await start(t);
  const hookRes = hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Edit", tool_input: {}, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  await post(base, "/api/sessions/a/decision", { actionId: actions.list()[0].id, decision: "deny" });
  const out = await (await hookRes).json();
  assert.deepEqual(out.hookSpecificOutput.decision, { behavior: "deny", message: "Denied from phone", interrupt: false });
});

test("question hook returns allow with original questions and answers", async (t) => {
  const { base, actions } = await start(t);
  const hookRes = hook(base, "/hook/question", { session_id: "a", tool_input: { questions: QUESTIONS }, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  assert.equal(actions.list()[0].kind, "question");
  const bad = await post(base, "/api/sessions/a/decision", { actionId: actions.list()[0].id, answers: { "Wrong?": "A" } });
  assert.equal(bad.status, 400);
  await post(base, "/api/sessions/a/decision", { actionId: actions.list()[0].id, answers: { "Pick?": "B" } });
  const out = await (await hookRes).json();
  assert.deepEqual(out, {
    hookSpecificOutput: { hookEventName: "PreToolUse", permissionDecision: "allow", updatedInput: { questions: QUESTIONS, answers: { "Pick?": "B" } } },
  });
});

test("interactive timeout gives 204 empty and later decision is 404", async (t) => {
  const { base, actions } = await start(t, { waitMs: 60 });
  const res = await hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  assert.equal(res.status, 204);
  assert.equal(await res.text(), "");
  const [item] = actions.list();
  assert.equal(item, undefined);
});

test("late decision on expired action is 404", async (t) => {
  const { base, actions } = await start(t, { waitMs: 60 });
  const hookRes = hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  const id = actions.list()[0].id;
  await hookRes;
  const late = await post(base, "/api/sessions/a/decision", { actionId: id, decision: "allow" });
  assert.equal(late.status, 404);
});

test("phone-turn timeout returns explicit deny JSON", async (t) => {
  const { base } = await start(t, { waitMs: 60, phoneTurn: true });
  const res = await hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  assert.equal(res.status, 200);
  const out = await res.json();
  assert.deepEqual(out.hookSpecificOutput.decision, { behavior: "deny", message: "No response from phone within 5 minutes", interrupt: false });
});

test("question phone-turn timeout returns PreToolUse deny", async (t) => {
  const { base } = await start(t, { waitMs: 60, phoneTurn: true });
  const res = await hook(base, "/hook/question", { session_id: "a", tool_input: { questions: QUESTIONS }, cwd: "/p/x" }, {});
  const out = await res.json();
  assert.equal(out.hookSpecificOutput.permissionDecision, "deny");
  assert.equal(out.hookSpecificOutput.permissionDecisionReason, "No response from phone within 5 minutes");
});

test("two hooks in two sessions resolve independently", async (t) => {
  const { base, actions } = await start(t);
  const h1 = hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  const h2 = hook(base, "/hook/permission-request", { session_id: "b", tool_name: "Edit", tool_input: {}, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 2);
  const byA = actions.list().find((x) => x.sessionId === "a");
  const byB = actions.list().find((x) => x.sessionId === "b");
  await post(base, "/api/sessions/b/decision", { actionId: byB.id, decision: "deny" });
  assert.equal((await (await h2).json()).hookSpecificOutput.decision.behavior, "deny");
  await post(base, "/api/sessions/a/decision", { actionId: byA.id, decision: "allow" });
  assert.equal((await (await h1).json()).hookSpecificOutput.decision.behavior, "allow");
});

test("prompt to idle session spawns immediately; queued prompt flushes on Stop", async (t) => {
  const { base, actions, queue, spawned } = await start(t);
  const r = await post(base, "/api/sessions/b/prompt", { text: "hello" });
  assert.deepEqual(await r.json(), { queued: false });
  assert.equal(spawned.length, 1);
  assert.equal(spawned[0].text, "hello");
  assert.equal(spawned[0].sessionId, "b");
  assert.equal(spawned[0].mode, "default");
  assert.equal(spawned[0].cwd, "/p/x");

  const hookRes = hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  const q = await (await post(base, "/api/sessions/a/prompt", { text: "after you" })).json();
  assert.equal(q.queued, true);
  assert.equal(queue.size("a"), 1);
  const snap = await (await get(base, "/api/state")).json();
  assert.equal(snap.sessions.find((s) => s.id === "a").queue.length, 1);
  // still pending -> Stop does not flush
  await hook(base, "/hook/event", { session_id: "a", hook_event_name: "Stop" }, {});
  assert.equal(spawned.length, 1);
  await post(base, "/api/sessions/a/decision", { actionId: actions.list()[0].id, decision: "allow" });
  await hookRes;
  await hook(base, "/hook/event", { session_id: "a", hook_event_name: "Stop" }, {});
  assert.equal(spawned.length, 2);
  assert.equal(spawned[1].text, "after you");
  assert.equal(spawned[1].sessionId, "a");
  spawned[1].onExit("a", 0);
  assert.equal(spawned.length, 2);
});

test("archive lists old transcript, delete queue works, SSE streams state", async (t) => {
  const { base, actions } = await start(t);
  const arch = await (await get(base, "/api/archive")).json();
  assert.deepEqual(arch.sessions.map((s) => s.id), ["old"]);

  const hookRes = hook(base, "/hook/question", { session_id: "a", tool_input: { questions: QUESTIONS }, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  const q = await (await post(base, "/api/sessions/a/prompt", { text: "q1" })).json();
  const del = await fetch(`${base}/api/sessions/a/queue/${q.id}`, { method: "DELETE", headers: auth });
  assert.equal(del.status, 204);

  const ctrl = new AbortController();
  const sse = await fetch(base + "/api/stream", { headers: auth, signal: ctrl.signal });
  assert.equal(sse.headers.get("content-type"), "text/event-stream");
  const reader = sse.body.getReader();
  const dec = new TextDecoder();
  let chunk = "";
  for (let i = 0; i < 5 && !chunk.includes("event: state"); i++) {
    const { value } = await reader.read();
    chunk += dec.decode(value, { stream: true });
  }
  assert.match(chunk, /retry:/);
  assert.match(chunk, /event: state\ndata: .*"id":"a"/);
  ctrl.abort();
  await post(base, "/api/sessions/a/decision", { actionId: actions.list()[0].id, answers: { "Pick?": "A" } });
  await hookRes;
});

test("prompt to archived session works and prompt to waiting agent queues", async (t) => {
  const { base, spawned } = await start(t, { agents: [{ sessionId: "a", status: "waiting", cwd: "/p/x", waitingFor: "input needed" }] });
  const r = await post(base, "/api/sessions/old/prompt", { text: "back to old" });
  assert.deepEqual(await r.json(), { queued: false });
  assert.equal(spawned[0].sessionId, "old");
  assert.equal(spawned[0].cwd, "/p/x");
  const q = await post(base, "/api/sessions/a/prompt", { text: "wait for me" });
  assert.equal((await q.json()).queued, true);
});

test("agent cwd is used for a session without transcript", async (t) => {
  const { base, spawned } = await start(t, { agents: [{ sessionId: "z", status: "idle", cwd: "/p/z", name: "Zed", waitingFor: null }] });
  const snap = await (await get(base, "/api/state")).json();
  assert.equal(snap.sessions.find((s) => s.id === "z").project, "z");
  const r = await post(base, "/api/sessions/z/prompt", { text: "hi" });
  assert.equal((await r.json()).queued, false);
  assert.equal(spawned[0].cwd, "/p/z");
});

test("hook routes require local bearer token and reject browser origins/referers", async (t) => {
  const { base, actions } = await start(t);
  const noAuth = await fetch(base + "/hook/permission-request", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ session_id: "a" }),
  });
  assert.equal(noAuth.status, 401);
  const origin = await hook(base, "/hook/permission-request", { session_id: "a" }, { Origin: "https://evil.example" });
  assert.equal(origin.status, 403);
  const referer = await hook(base, "/hook/permission-request", { session_id: "a" }, { Referer: "https://evil.example/page" });
  assert.equal(referer.status, 403);
  assert.equal(actions.list().length, 0);
});

test("malformed JSON, non-object bodies, bad encoding -> 400; oversize -> 413", async (t) => {
  const { base, spawned } = await start(t, { maxBodyBytes: 80 });
  for (const body of ["not json", "null", "[]", '"string"', "42"]) {
    assert.equal((await rawPost(base, "/api/sessions/a/prompt", body)).status, 400, body);
  }
  const badHook = await fetch(base + "/hook/permission-request", {
    method: "POST",
    headers: { "content-type": "application/json", ...auth },
    body: "{bad",
  });
  assert.equal(badHook.status, 400);
  assert.equal((await fetch(base + "/api/sessions/%E0%A4%A", { headers: auth })).status, 400);
  assert.equal((await fetch(base + "/api/sessions/..%2F..%2Fetc", { headers: auth })).status, 400);
  assert.equal((await fetch(base + "/api/sessions/-flag", { headers: auth })).status, 400);
  const big = await rawPost(base, "/api/sessions/a/prompt", JSON.stringify({ text: "x".repeat(200) }));
  assert.equal(big.status, 413);
  assert.equal((await get(base, "/health")).status, 200);
  assert.equal(spawned.length, 0);
});

test("request body read timeout returns 408", async (t) => {
  const { base } = await start(t, { bodyTimeoutMs: 60 });
  const url = new URL(base);
  const result = await new Promise((resolve) => {
    const req = httpRequest(
      {
        hostname: url.hostname,
        port: url.port,
        path: "/api/sessions/a/prompt",
        method: "POST",
        headers: { ...auth, "content-type": "application/json", "content-length": "100" },
      },
      (res) => {
        let body = "";
        res.on("data", (c) => (body += c));
        res.on("end", () => resolve({ status: res.statusCode, body }));
      },
    );
    req.on("error", () => {});
    req.write("{");
  });
  assert.equal(result.status, 408);
  assert.match(result.body, /timeout/);
});

test("prompt queue save failure returns 500 and does not report queued", async (t) => {
  const { base, queue } = await start(t, {
    agents: [{ sessionId: "a", status: "waiting", cwd: "/p/x", waitingFor: null }],
  });
  queue.save = () => {
    throw new Error("disk full");
  };
  const r = await post(base, "/api/sessions/a/prompt", { text: "hold this" });
  assert.equal(r.status, 500);
  const body = await r.json();
  assert.notEqual(body.queued, true);
  assert.equal(queue.size("a"), 0);
});

test("queue flush keeps failed item at front and retries it", async (t) => {
  let failSpawn = true;
  const { base, queue, spawned } = await start(t, {
    spawnResume: () => {
      if (failSpawn) throw new Error("spawn exploded");
    },
  });
  queue.enqueue("a", "first");
  queue.enqueue("a", "second");
  await hook(base, "/hook/event", { session_id: "a", hook_event_name: "Stop" });
  assert.equal(spawned.length, 1);
  assert.deepEqual(queue.list("a").map((i) => i.text), ["first", "second"]);
  failSpawn = false;
  await hook(base, "/hook/event", { session_id: "a", hook_event_name: "Stop" });
  assert.equal(spawned.length, 2);
  assert.equal(spawned[1].text, "first");
  assert.deepEqual(queue.list("a").map((i) => i.text), ["second"]);
});

test("direct prompt spawn failure is surfaced as 500", async (t) => {
  const { base, queue } = await start(t, {
    spawnResume: () => {
      throw new Error("spawn exploded");
    },
  });
  const r = await post(base, "/api/sessions/a/prompt", { text: "hello" });
  assert.equal(r.status, 500);
  const body = await r.json();
  assert.notEqual(body.queued, false);
  assert.equal(queue.size("a"), 0);
});

test("agents failure retains last known sessions and refuses spawn/flush while stale", async (t) => {
  const { base, registry, queue, spawned, setAgentsFail } = await start(t, {
    agents: [{ sessionId: "z", status: "idle", cwd: "/p/z", name: "Zed", waitingFor: null }],
  });
  setAgentsFail(true);
  await registry.refresh();
  assert.equal(registry.agentsFresh, false);
  const state = await (await get(base, "/api/state")).json();
  assert.ok(state.sessions.some((s) => s.id === "z"));
  const r = await post(base, "/api/sessions/z/prompt", { text: "later" });
  assert.equal(r.status, 200);
  assert.equal((await r.json()).queued, true);
  assert.equal(spawned.length, 0);
  assert.equal(queue.size("z"), 1);
  await hook(base, "/hook/event", { session_id: "z", hook_event_name: "Stop" });
  assert.equal(spawned.length, 0);
  assert.equal(queue.size("z"), 1);
  setAgentsFail(false);
  await registry.refresh();
  await hook(base, "/hook/event", { session_id: "z", hook_event_name: "Stop" });
  assert.equal(spawned.length, 1);
  assert.equal(spawned[0].sessionId, "z");
});

test("session id validation rejects traversal and flag-like ids on every route", async (t) => {
  const { base } = await start(t);
  assert.equal((await get(base, "/api/sessions/..%2F..%2Fetc")).status, 400);
  assert.equal((await post(base, "/api/sessions/..%2Fetc/prompt", { text: "x" })).status, 400);
  assert.equal((await post(base, "/api/sessions/-flag/decision", { actionId: "x", decision: "allow" })).status, 400);
  const h = await hook(base, "/hook/permission-request", { session_id: "../bad", tool_name: "Bash", tool_input: {} });
  assert.equal(h.status, 400);
  const ev = await hook(base, "/hook/event", { session_id: "-bad", hook_event_name: "Stop" });
  assert.equal(ev.status, 400);
});

test("queue-only old session is visible, not archived, and flushes after refresh", async (t) => {
  const { base, queue, registry, spawned } = await start(t);
  queue.enqueue("old", "again");
  await registry.refresh();
  const state = await (await get(base, "/api/state")).json();
  const old = state.sessions.find((s) => s.id === "old");
  assert.ok(old);
  assert.equal(old.queue.length, 1);
  const archive = await (await get(base, "/api/archive")).json();
  assert.equal(archive.sessions.some((e) => e.id === "old"), false);
  await hook(base, "/hook/event", { session_id: "old", hook_event_name: "Stop" });
  assert.equal(spawned.length, 1);
  assert.equal(spawned[0].sessionId, "old");
});

test("phone turns never spawn with bypassPermissions", async (t) => {
  const { base, registry, spawned } = await start(t);
  registry.registerHook("a", { permission_mode: "bypassPermissions" });
  const r = await post(base, "/api/sessions/a/prompt", { text: "go" });
  assert.deepEqual(await r.json(), { queued: false });
  assert.equal(spawned.length, 1);
  assert.equal(spawned[0].mode, "default");
});

test("canceling pending phone-turn action returns explicit deny path", async (t) => {
  const { base, actions } = await start(t, { phoneTurn: true, waitMs: 5000 });
  const hookRes = hook(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {} });
  await waitFor(() => actions.list().length === 1);
  actions.cancel(actions.list()[0].id);
  const res = await hookRes;
  assert.equal(res.status, 200);
  const out = await res.json();
  assert.equal(out.hookSpecificOutput.decision.behavior, "deny");
});

test("HTTP method handling, HEAD health, and no-store API headers", async (t) => {
  const { base } = await start(t);
  const head = await fetch(base + "/health", { method: "HEAD", headers: auth });
  assert.equal(head.status, 200);
  assert.equal(await head.text(), "");
  assert.equal(head.headers.get("cache-control"), "no-store");
  const state = await get(base, "/api/state");
  assert.equal(state.headers.get("cache-control"), "no-store");
  const wrongPrompt = await get(base, "/api/sessions/a/prompt");
  assert.equal(wrongPrompt.status, 405);
  assert.equal(wrongPrompt.headers.get("allow"), "POST");
  const wrongHealth = await post(base, "/health", {});
  assert.equal(wrongHealth.status, 405);
  assert.equal(wrongHealth.headers.get("allow"), "GET, HEAD");
  const wrongState = await fetch(base + "/api/state", { method: "DELETE", headers: auth });
  assert.equal(wrongState.status, 405);
  assert.equal(wrongState.headers.get("allow"), "GET");
  const wrongHook = await fetch(base + "/hook/event", { method: "GET", headers: auth });
  assert.equal(wrongHook.status, 405);
  assert.equal(wrongHook.headers.get("allow"), "POST");
});

test("question validation rejects empty, duplicate and malformed questions", async (t) => {
  const { base, actions } = await start(t);
  const badBodies = [
    { session_id: "a", tool_input: { questions: [] } },
    { session_id: "a", tool_input: { questions: [{ question: "Same?" }, { question: "Same?" }] } },
    { session_id: "a", tool_input: { questions: [{ question: "   " }] } },
    { session_id: "a", tool_input: { questions: [{ question: "Pick?", options: "nope" }] } },
  ];
  for (const body of badBodies) {
    const r = await hook(base, "/hook/question", body);
    assert.equal(r.status, 400, JSON.stringify(body));
  }
  assert.equal(actions.list().length, 0);
});

test("question answer length is capped", async (t) => {
  const { base, actions } = await start(t, { waitMs: 5000 });
  const hookRes = hook(base, "/hook/question", { session_id: "a", tool_input: { questions: QUESTIONS } });
  await waitFor(() => actions.list().length === 1);
  const id = actions.list()[0].id;
  const tooLong = await post(base, "/api/sessions/a/decision", { actionId: id, answers: { "Pick?": "x".repeat(4001) } });
  assert.equal(tooLong.status, 400);
  assert.equal(actions.list().length, 1);
  actions.cancel(id);
  await hookRes;
});

test("prompt queue cap returns 429 with a clear error", async (t) => {
  const queue = new PromptQueue({ maxLength: 2 });
  const { base } = await start(t, {
    queue,
    agents: [{ sessionId: "a", status: "waiting", cwd: "/p/x", waitingFor: null }],
  });
  assert.equal((await (await post(base, "/api/sessions/a/prompt", { text: "one" })).json()).queued, true);
  assert.equal((await (await post(base, "/api/sessions/a/prompt", { text: "two" })).json()).queued, true);
  const third = await post(base, "/api/sessions/a/prompt", { text: "three" });
  assert.equal(third.status, 429);
  assert.match((await third.json()).error, /queue full/);
  assert.equal(queue.size("a"), 2);
});

test("prompt Idempotency-Key dedupes repeated queued and direct prompts", async (t) => {
  const { base, queue, spawned } = await start(t, {
    agents: [
      { sessionId: "a", status: "waiting", cwd: "/p/x", waitingFor: null },
      { sessionId: "b", status: "idle", cwd: "/p/x", waitingFor: null },
    ],
  });
  const queuedHeaders = { ...auth, "Idempotency-Key": "queue-key" };
  const q1 = await (await post(base, "/api/sessions/a/prompt", { text: "hold" }, queuedHeaders)).json();
  const q2 = await (await post(base, "/api/sessions/a/prompt", { text: "hold" }, queuedHeaders)).json();
  assert.deepEqual(q1, q2);
  assert.equal(q1.queued, true);
  assert.equal(queue.size("a"), 1);

  const directHeaders = { ...auth, "Idempotency-Key": "direct-key" };
  const d1 = await (await post(base, "/api/sessions/b/prompt", { text: "go" }, directHeaders)).json();
  const d2 = await (await post(base, "/api/sessions/b/prompt", { text: "go" }, directHeaders)).json();
  assert.deepEqual(d1, d2);
  assert.deepEqual(d1, { queued: false });
  assert.equal(spawned.length, 1);
});

test("SSE skips unchanged snapshots and serializes ordered pushes", async (t) => {
  const { base, server, registry } = await start(t, { heartbeatMs: 10_000 });
  const ctrl = new AbortController();
  const sse = await fetch(base + "/api/stream", { headers: auth, signal: ctrl.signal });
  const reader = sse.body.getReader();
  const decoder = new TextDecoder();
  let buf = "";
  async function readUntil(marker, ms = 2500) {
    const end = Date.now() + ms;
    while (!buf.includes(marker)) {
      const remaining = end - Date.now();
      if (remaining <= 0) throw new Error(`timeout waiting for ${marker}`);
      const next = await Promise.race([
        reader.read().then((r) => ({ r })),
        new Promise((resolve) => setTimeout(() => resolve({ timeout: true }), remaining)),
      ]);
      if (next.timeout) throw new Error(`timeout waiting for ${marker}`);
      if (next.r.done) break;
      buf += decoder.decode(next.r.value, { stream: true });
    }
    assert.ok(buf.includes(marker), `missing ${marker}`);
  }
  await readUntil("event: state");
  const initialLen = buf.length;
  server.notify();
  await new Promise((r) => setTimeout(r, 250));
  assert.equal(buf.length, initialLen);

  let calls = 0;
  registry.snapshot = async () => {
    calls++;
    if (calls === 1) {
      await new Promise((r) => setTimeout(r, 150));
      return { sessions: [{ id: "first", title: "one" }] };
    }
    return { sessions: [{ id: "second", title: "two" }] };
  };
  server.notify();
  await new Promise((r) => setTimeout(r, 120));
  server.notify();
  await readUntil('"id":"first"');
  await readUntil('"id":"second"');
  assert.ok(buf.indexOf('"id":"first"') > initialLen);
  assert.ok(buf.indexOf('"id":"second"') > buf.indexOf('"id":"first"'));
  ctrl.abort();
});

test("slow SSE clients past the writable buffer threshold are dropped", async (t) => {
  const big = "x".repeat(512 * 1024);
  const { base, registry } = await start(t, { heartbeatMs: 10_000, maxSseBufferBytes: 64 });
  registry.snapshot = async () => ({ sessions: [{ id: "a", title: big }] });
  const res = await fetch(base + "/api/stream", { headers: auth });
  assert.equal(res.status, 200);
  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let received = "";
  let outcome = "timeout";
  const end = Date.now() + 1500;
  while (Date.now() < end) {
    const remaining = end - Date.now();
    const step = await Promise.race([
      reader
        .read()
        .then((r) => ({ r }))
        .catch(() => ({ error: true })),
      new Promise((resolve) => setTimeout(() => resolve({ timeout: true }), remaining)),
    ]);
    if (step.timeout) break;
    if (step.error) {
      outcome = "error";
      break;
    }
    if (step.r.done) {
      outcome = "done";
      break;
    }
    received += decoder.decode(step.r.value, { stream: true });
  }
  assert.notEqual(outcome, "timeout");
  assert.ok(received.length < big.length);
  assert.equal((await get(base, "/health")).status, 200);
});
