import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, mkdirSync, writeFileSync, utimesSync, symlinkSync } from "node:fs";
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

test("registerHook ignores invalid permission mode, transcript path and cwd", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-val-"));
  const projects = join(root, "projects");
  mkdirSync(join(projects, "p1"), { recursive: true });
  const goodTranscript = join(projects, "p1", "v.jsonl");
  writeFileSync(goodTranscript, transcript("/p/x", "2026-12-25T10:05:00Z", "Valid", "Done"));
  const outside = join(root, "outside.jsonl");
  writeFileSync(outside, "");
  const linked = join(projects, "p1", "link.jsonl");
  symlinkSync(outside, linked);
  const goodCwd = mkdtempSync(join(tmpdir(), "co-cwd-"));
  const registry = new Registry({ projectsDir: projects, agents: async () => [], actions: new ActionStore(), queue: new PromptQueue(), now: () => NOW });
  registry.registerHook("v", {
    transcript_path: outside,
    cwd: join(root, "does-not-exist"),
    permission_mode: "bypassPermissions; rm -rf",
    context_window: { context_window_size: 5000 },
  });
  const h = registry.hooks.get("v");
  assert.equal(h.transcriptPath, undefined);
  assert.equal(h.cwd, undefined);
  assert.equal(h.permissionMode, "default");
  assert.equal(h.contextWindow, 5000);
  registry.registerHook("v", { transcript_path: `${projects}/../outside.jsonl`, cwd: goodCwd, permission_mode: "acceptEdits" });
  assert.equal(h.transcriptPath, undefined);
  assert.equal(h.cwd, goodCwd);
  assert.equal(h.permissionMode, "acceptEdits");
  registry.registerHook("v", { transcript_path: linked });
  assert.equal(h.transcriptPath, undefined);
  registry.registerHook("v", { transcript_path: goodTranscript, permission_mode: "bypassPermissions" });
  assert.equal(h.transcriptPath, goodTranscript);
  assert.equal(h.permissionMode, "bypassPermissions");
  registry.registerHook("../bad", { cwd: goodCwd });
  assert.equal(registry.hooks.has("../bad"), false);
});

test("agent failure keeps last known list and marks agents stale", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-stale-"));
  let fail = false;
  const agents = async () => (fail ? null : [{ sessionId: "a", status: "busy", cwd: "/p/x", waitingFor: null }]);
  const registry = new Registry({ projectsDir: root, agents, actions: new ActionStore(), queue: new PromptQueue(), now: () => NOW });
  await registry.refresh();
  assert.equal(registry.agentsFresh, true);
  assert.ok((await registry.snapshot()).sessions.some((s) => s.id === "a"));
  fail = true;
  await registry.refresh();
  assert.equal(registry.agentsFresh, false);
  assert.ok((await registry.snapshot()).sessions.some((s) => s.id === "a"));
  fail = false;
  await registry.refresh();
  assert.equal(registry.agentsFresh, true);
});

test("queue-only sessions stay visible, out of archive, and queued entries survive restart", async () => {
  const { registry, queue } = await setup();
  queue.enqueue("b", "run after restart");
  await registry.refresh();
  const snap = await registry.snapshot();
  const b = snap.sessions.find((s) => s.id === "b");
  assert.ok(b);
  assert.equal(b.queue.length, 1);
  assert.equal(b.queue[0].text, "run after restart");
  const archive = await registry.archive();
  assert.equal(archive.some((e) => e.id === "b"), false);
});

test("queue-only session survives restart from queues.json", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-restart-"));
  const projects = join(root, "projects");
  mkdirSync(join(projects, "p1"), { recursive: true });
  writeFileSync(join(projects, "p1", "q1.jsonl"), transcript("/p/q", "2026-12-25T08:00:00Z", "Old queued", "Done"));
  const file = join(root, "queues.json");
  const oldQueue = new PromptQueue({ file });
  oldQueue.enqueue("q1", "after restart");
  const restartedQueue = new PromptQueue({ file });
  const registry = new Registry({ projectsDir: projects, agents: async () => [], actions: new ActionStore(), queue: restartedQueue, now: () => NOW });
  await registry.refresh();
  const snap = await registry.snapshot();
  assert.equal(snap.sessions.find((s) => s.id === "q1")?.queue[0]?.text, "after restart");
  assert.equal((await registry.archive()).some((e) => e.id === "q1"), false);
});

test("archive dedupes ids by newest mtime, limits results, and reuses summary cache", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-arch-"));
  const projects = join(root, "projects");
  mkdirSync(join(projects, "p1"), { recursive: true });
  mkdirSync(join(projects, "p2"), { recursive: true });
  const oldTs = "2026-12-20T10:00:00Z";
  const dOld = join(projects, "p1", "d.jsonl");
  const dNew = join(projects, "p2", "d.jsonl");
  const cFile = join(projects, "p1", "c.jsonl");
  const bFile = join(projects, "p1", "b.jsonl");
  writeFileSync(dOld, transcript("/p/old", oldTs, "Older duplicate", "Done"));
  const dNewText = transcript("/p/new", oldTs, "Newest duplicate", "Done");
  writeFileSync(dNew, dNewText);
  writeFileSync(cFile, transcript("/p/c", oldTs, "Third file", "Done"));
  writeFileSync(bFile, transcript("/p/b", oldTs, "Fourth file", "Done"));
  const base = Date.parse("2026-12-21T00:00:00Z");
  utimesSync(dOld, new Date(base + 1000), new Date(base + 1000));
  utimesSync(dNew, new Date(base + 4000), new Date(base + 4000));
  utimesSync(cFile, new Date(base + 3000), new Date(base + 3000));
  utimesSync(bFile, new Date(base + 2000), new Date(base + 2000));
  const registry = new Registry({
    projectsDir: projects,
    agents: async () => [],
    actions: new ActionStore(),
    queue: new PromptQueue(),
    now: () => Date.parse("2026-12-22T00:00:00Z"),
  });
  await registry.refresh();
  const first = await registry.archive(2);
  assert.deepEqual(first.map((e) => e.id), ["d", "c"]);
  assert.equal(first[0].title, "Newest duplicate");
  assert.equal(first[0].project, "new");
  // Same size + mtime cache hit should not reread/parse the file.
  writeFileSync(dNew, "{".repeat(dNewText.length));
  utimesSync(dNew, new Date(base + 4000), new Date(base + 4000));
  const second = await registry.archive(2);
  assert.deepEqual(second.map((e) => e.id), ["d", "c"]);
  assert.equal(second[0].title, "Newest duplicate");
});

test("snapshot sorts lastActivity across timezone offsets and tolerates malformed agents", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-sort-"));
  mkdirSync(join(root, "p1"));
  writeFileSync(join(root, "p1", "x.jsonl"), transcript("/p/x", "2026-12-25T10:00:00+08:00", "Earlier offset", "Done"));
  writeFileSync(join(root, "p1", "y.jsonl"), transcript("/p/y", "2026-12-25T05:00:00Z", "Later utc", "Done"));
  const agents = async () => [
    { sessionId: "x", status: "idle", cwd: "/p/x", waitingFor: null },
    { sessionId: "y", status: "idle", cwd: "/p/y", waitingFor: null },
    null,
    42,
    "bad",
    { sessionId: "../bad", status: "busy" },
    { sessionId: "empty", status: "idle", cwd: "" },
    { sessionId: "root", status: "idle", cwd: "/" },
  ];
  const registry = new Registry({
    projectsDir: root,
    agents,
    actions: new ActionStore(),
    queue: new PromptQueue(),
    now: () => Date.parse("2026-12-25T05:10:00Z"),
  });
  await registry.refresh();
  const snap = await registry.snapshot();
  const ids = snap.sessions.map((s) => s.id);
  assert.ok(ids.indexOf("y") < ids.indexOf("x"), ids.join(","));
  assert.equal(snap.sessions.find((s) => s.id === "empty").project, "");
  assert.equal(snap.sessions.find((s) => s.id === "root").project, "");
  assert.equal(snap.sessions.some((s) => s.id === "../bad"), false);
});

test("hooked-but-discarded sessions are not summarized", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-hookdiscard-"));
  mkdirSync(join(root, "p1"));
  const oldFile = join(root, "p1", "i.jsonl");
  writeFileSync(oldFile, transcript("/p/i", "2026-01-01T00:00:00Z", "Old hooked", "Done"));
  const old = new Date("2026-01-01T00:00:00Z");
  utimesSync(oldFile, old, old);
  const registry = new Registry({
    projectsDir: root,
    agents: async () => [],
    actions: new ActionStore(),
    queue: new PromptQueue(),
    now: () => NOW,
  });
  registry.registerHook("i", { transcript_path: oldFile });
  await registry.refresh();
  assert.equal(registry.summaries.has("i"), false);
  assert.equal(registry.cache.has("i"), false);
  const snap = await registry.snapshot();
  assert.equal(snap.sessions.some((s) => s.id === "i"), false);
});

test("registry evicts idle hooks and caps transcript caches", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-evict-"));
  mkdirSync(join(root, "p1"));
  let t = Date.parse("2026-12-25T10:00:00Z");
  const registry = new Registry({
    projectsDir: root,
    agents: async () => [],
    actions: new ActionStore(),
    queue: new PromptQueue(),
    now: () => t,
    hookTtlMs: 1000,
    maxHooks: 2,
    maxCacheEntries: 2,
  });
  registry.registerHook("h1", { cwd: mkdtempSync(join(tmpdir(), "co-hc-")) });
  t += 10;
  registry.registerHook("h2", { cwd: mkdtempSync(join(tmpdir(), "co-hc-")) });
  t += 10;
  registry.registerHook("h3", { cwd: mkdtempSync(join(tmpdir(), "co-hc-")) });
  await registry.refresh();
  assert.equal(registry.hooks.size, 2);
  assert.equal(registry.hooks.has("h1"), false);
  for (const id of ["a", "b", "c"]) {
    writeFileSync(join(root, "p1", `${id}.jsonl`), transcript(`/p/${id}`, "2026-12-25T10:00:00Z", `Task ${id}`, "Done"));
    await registry.session(id);
  }
  await registry.refresh();
  assert.ok(registry.cache.size <= 2);
  t += 5000;
  await registry.refresh();
  assert.equal(registry.hooks.size, 0);
});

test("phone turn ids are candidates and counted as active", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-reg-phone-"));
  const registry = new Registry({
    projectsDir: root,
    agents: async () => [],
    actions: new ActionStore(),
    queue: new PromptQueue(),
    phoneTurnIds: () => ["p1"],
    now: () => NOW,
  });
  await registry.refresh();
  const snap = await registry.snapshot();
  assert.equal(snap.sessions.find((s) => s.id === "p1")?.status, "working");
  assert.equal(registry.activeCount(), 1);
});
