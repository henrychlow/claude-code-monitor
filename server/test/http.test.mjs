import { test } from "node:test";
import assert from "node:assert/strict";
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

async function start(t, { agents = [{ sessionId: "a", status: "idle", cwd: "/p/x", waitingFor: null }], waitMs = 500, phoneTurn = false } = {}) {
  const root = mkdtempSync(join(tmpdir(), "co-http-"));
  const projects = join(root, "projects");
  mkdirSync(join(projects, "p1"), { recursive: true });
  const now = new Date().toISOString();
  writeFileSync(join(projects, "p1", "a.jsonl"), transcript(now, "Task A", "hi"));
  writeFileSync(join(projects, "p1", "b.jsonl"), transcript(now, "Task B", "hi"));
  writeFileSync(join(projects, "p1", "old.jsonl"), transcript("2026-01-01T00:00:00Z", "Old", "old"));
  const actions = new ActionStore({ waitMs });
  const queue = new PromptQueue();
  const spawned = [];
  let phone = phoneTurn;
  const isPhoneTurn = () => phone;
  const spawnResume = (opts) => spawned.push(opts);
  const registry = new Registry({ projectsDir: projects, agents: async () => agents, actions, queue, isPhoneTurn });
  await registry.refresh();
  const server = createServer({ token: TOKEN, hostIp: "127.0.0.1", registry, actions, queue, spawnResume, isPhoneTurn, heartbeatMs: 50 });
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const base = `http://127.0.0.1:${server.address().port}`;
  t.after(() => new Promise((r) => { server.closeAllConnections?.(); server.close(r); }));
  return { base, actions, queue, spawned, registry, setPhone: (v) => (phone = v) };
}

const auth = { Authorization: `Bearer ${TOKEN}` };
const post = (base, path, body, headers = auth) =>
  fetch(base + path, { method: "POST", headers: { "content-type": "application/json", ...headers }, body: JSON.stringify(body) });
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

test("auth required on api and health, bearer and cookie accepted", async (t) => {
  const { base } = await start(t);
  assert.equal((await get(base, "/api/state", {})).status, 401);
  assert.equal((await get(base, "/health", {})).status, 401);
  assert.equal((await get(base, "/api/state")).status, 200);
  assert.equal((await get(base, "/api/state", { Cookie: `token=${TOKEN}` })).status, 200);
  const h = await get(base, "/health");
  assert.deepEqual(await h.json(), { ok: true });
});

test("permission hook blocks until phone allows and returns allow JSON", async (t) => {
  const { base, actions } = await start(t);
  const hookRes = post(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: { command: "ls" }, cwd: "/p/x" }, {});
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
  const hookRes = post(base, "/hook/permission-request", { session_id: "a", tool_name: "Edit", tool_input: {}, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  await post(base, "/api/sessions/a/decision", { actionId: actions.list()[0].id, decision: "deny" });
  const out = await (await hookRes).json();
  assert.deepEqual(out.hookSpecificOutput.decision, { behavior: "deny", message: "Denied from phone", interrupt: false });
});

test("question hook returns allow with original questions and answers", async (t) => {
  const { base, actions } = await start(t);
  const hookRes = post(base, "/hook/question", { session_id: "a", tool_input: { questions: QUESTIONS }, cwd: "/p/x" }, {});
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
  const res = await post(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  assert.equal(res.status, 204);
  assert.equal(await res.text(), "");
  const [item] = actions.list();
  assert.equal(item, undefined);
});

test("late decision on expired action is 404", async (t) => {
  const { base, actions } = await start(t, { waitMs: 60 });
  const hookRes = post(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  const id = actions.list()[0].id;
  await hookRes;
  const late = await post(base, "/api/sessions/a/decision", { actionId: id, decision: "allow" });
  assert.equal(late.status, 404);
});

test("phone-turn timeout returns explicit deny JSON", async (t) => {
  const { base } = await start(t, { waitMs: 60, phoneTurn: true });
  const res = await post(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  assert.equal(res.status, 200);
  const out = await res.json();
  assert.deepEqual(out.hookSpecificOutput.decision, { behavior: "deny", message: "No response from phone within 5 minutes", interrupt: false });
});

test("question phone-turn timeout returns PreToolUse deny", async (t) => {
  const { base } = await start(t, { waitMs: 60, phoneTurn: true });
  const res = await post(base, "/hook/question", { session_id: "a", tool_input: { questions: QUESTIONS }, cwd: "/p/x" }, {});
  const out = await res.json();
  assert.equal(out.hookSpecificOutput.permissionDecision, "deny");
  assert.equal(out.hookSpecificOutput.permissionDecisionReason, "No response from phone within 5 minutes");
});

test("two hooks in two sessions resolve independently", async (t) => {
  const { base, actions } = await start(t);
  const h1 = post(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  const h2 = post(base, "/hook/permission-request", { session_id: "b", tool_name: "Edit", tool_input: {}, cwd: "/p/x" }, {});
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

  const hookRes = post(base, "/hook/permission-request", { session_id: "a", tool_name: "Bash", tool_input: {}, cwd: "/p/x" }, {});
  await waitFor(() => actions.list().length === 1);
  const q = await (await post(base, "/api/sessions/a/prompt", { text: "after you" })).json();
  assert.equal(q.queued, true);
  assert.equal(queue.size("a"), 1);
  const snap = await (await get(base, "/api/state")).json();
  assert.equal(snap.sessions.find((s) => s.id === "a").queue.length, 1);
  // still pending -> Stop does not flush
  await post(base, "/hook/event", { session_id: "a", hook_event_name: "Stop" }, {});
  assert.equal(spawned.length, 1);
  await post(base, "/api/sessions/a/decision", { actionId: actions.list()[0].id, decision: "allow" });
  await hookRes;
  await post(base, "/hook/event", { session_id: "a", hook_event_name: "Stop" }, {});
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

  const hookRes = post(base, "/hook/question", { session_id: "a", tool_input: { questions: QUESTIONS }, cwd: "/p/x" }, {});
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
