import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, mkdirSync, writeFileSync, utimesSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { Registry } from "../src/registry.mjs";
import { ActionStore } from "../src/actions.mjs";
import { PromptQueue } from "../src/queue.mjs";

const NOW = Date.parse("2026-12-25T10:10:00Z");

function transcript(cwd, ts, prompt, reply) {
  return [
    { type: "user", timestamp: ts, cwd, message: { role: "user", content: prompt } },
    {
      type: "assistant",
      timestamp: ts,
      message: { id: "m1", role: "assistant", content: [{ type: "text", text: reply }], usage: { input_tokens: 10, output_tokens: 5 } },
    },
  ]
    .map((l) => JSON.stringify(l))
    .join("\n");
}

async function setup() {
  const root = mkdtempSync(join(tmpdir(), "co-reg-"));
  mkdirSync(join(root, "p1"));
  mkdirSync(join(root, "p2"));
  writeFileSync(join(root, "p1", "a.jsonl"), transcript("/p/x", "2026-12-25T10:05:00Z", "Fix login", "Done"));
  writeFileSync(join(root, "p1", "c.jsonl"), transcript("/p/y", "2026-12-25T10:05:00Z", "Write docs", "Ok"));
  writeFileSync(join(root, "p2", "b.jsonl"), transcript("/p/z", "2026-12-25T09:30:00Z", "Old task", "Old"));
  const agents = async () => [{ sessionId: "a", status: "busy", cwd: "/p/x", waitingFor: null }];
  const actions = new ActionStore({ waitMs: 500 });
  const queue = new PromptQueue();
  const registry = new Registry({ projectsDir: root, agents, actions, queue, now: () => NOW });
  await registry.refresh();
  return { registry, actions, queue };
}

test("busy agent session is working with transcript title and usage", async () => {
  const { registry } = await setup();
  const { sessions } = await registry.snapshot();
  const a = sessions.find((s) => s.id === "a");
  assert.equal(a.status, "working");
  assert.equal(a.title, "Fix login");
  assert.equal(a.project, "x");
  assert.deepEqual(a.usage, { input: 10, output: 5, cacheRead: 0, cacheWrite: 0 });
});

test("pending action makes idle session waiting; old sessions fall to archive", async () => {
  const { registry, actions } = await setup();
  const c = await registry.session("c");
  assert.equal(c.status, "idle");
  const p = actions.request({ sessionId: "c", kind: "permission", payload: { toolName: "Bash", toolInput: {} } });
  const { sessions } = await registry.snapshot();
  const ids = sessions.map((s) => s.id).sort();
  assert.deepEqual(ids, ["a", "c"]);
  assert.equal(sessions.find((s) => s.id === "c").status, "waiting");
  const archive = await registry.archive();
  assert.deepEqual(archive.map((e) => e.id), ["b"]);
  assert.equal(archive[0].title, "Old task");
  actions.cancel(actions.list()[0].id);
  await p;
});

test("hook registration adds context window, permission mode and activity limit works", async () => {
  const { registry } = await setup();
  registry.registerHook("a", { context_window: 128000, permission_mode: "acceptEdits", cwd: "/p/x" });
  const { sessions } = await registry.snapshot({ activityLimit: 1 });
  assert.equal(sessions[0].context.window, 128000);
  assert.equal(sessions[0].activity.length, 1);
  assert.equal(registry.permissionMode("a"), "acceptEdits");
  assert.equal((await registry.session("a")).activity.length, 2); // user prompt + assistant text
  assert.equal(registry.agentStatus("a"), "busy");
  assert.equal(registry.activeCount(), 1);
});

test("hook context_window object is normalized to a number", async () => {
  const { registry } = await setup();
  registry.registerHook("a", { context_window: { context_window_size: 1000000 } });
  const { sessions } = await registry.snapshot();
  assert.equal(sessions.find((s) => s.id === "a").context.window, 1000000);
});

test("archived sessions are still fetchable by id", async () => {
  const { registry } = await setup();
  const b = await registry.session("b");
  assert.equal(b.title, "Old task");
  assert.equal(b.status, "idle");
});

test("agent cwd/waiting status used when no transcript yet", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg2-"));
  const agents = async () => [{ sessionId: "z", status: "waiting", cwd: "/p/z", name: "Zed", waitingFor: "input needed" }];
  const registry = new Registry({ projectsDir: root, agents, actions: new ActionStore(), queue: new PromptQueue(), now: () => NOW });
  await registry.refresh();
  assert.equal(registry.cwd("z"), "/p/z");
  const { sessions } = await registry.snapshot();
  assert.equal(sessions[0].project, "z");
  assert.equal(sessions[0].status, "waiting");
  assert.equal(registry.activeCount(), 1);
});

test("custom title beats first-prompt title and agent name", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg3-"));
  mkdirSync(join(root, "p1"));
  const base = transcript("/p/x", "2026-12-25T10:05:00Z", "first prompt text", "Done");
  writeFileSync(join(root, "p1", "t1.jsonl"), base + '\n' + JSON.stringify({ type: "custom-title", customTitle: "my renamed session" }));
  writeFileSync(join(root, "p1", "t2.jsonl"), base);
  const agents = async () => [
    { sessionId: "t1", status: "idle", cwd: "/p/x", name: "agent-name" },
    { sessionId: "t2", status: "idle", cwd: "/p/x", name: "agent-name-2" },
  ];
  const registry = new Registry({ projectsDir: root, agents, actions: new ActionStore(), queue: new PromptQueue(), now: () => NOW });
  await registry.refresh();
  const { sessions } = await registry.snapshot();
  assert.equal(sessions.find((s) => s.id === "t1").title, "my renamed session");
  assert.equal(sessions.find((s) => s.id === "t2").title, "agent-name-2");
});
