import { test } from "node:test";
import assert from "node:assert/strict";
import { ActionStore } from "../src/actions.mjs";

const questions = [{ question: "Pick?", header: "P", options: [{ label: "A", description: "" }], multiSelect: false }];

test("permission resolves with phone decision", async () => {
  const store = new ActionStore({ waitMs: 500 });
  const p = store.request({ sessionId: "s1", kind: "permission", payload: { toolName: "Bash", toolInput: { command: "ls" } } });
  const [item] = store.list();
  assert.equal(item.kind, "permission");
  assert.equal(item.toolName, "Bash");
  assert.equal(store.resolve(item.id, { decision: "allow" }), true);
  assert.deepEqual(await p, { decision: "allow" });
  assert.equal(store.list().length, 0);
});

test("timeout resolves null and late resolve returns false", async () => {
  const store = new ActionStore({ waitMs: 20 });
  const p = store.request({ sessionId: "s1", kind: "permission", payload: { toolName: "Bash", toolInput: {} } });
  const [item] = store.list();
  assert.equal(await p, null);
  assert.equal(store.resolve(item.id, { decision: "deny" }), false);
  assert.equal(store.list().length, 0);
});

test("two pending actions resolve independently", async () => {
  const store = new ActionStore({ waitMs: 500 });
  const p1 = store.request({ sessionId: "s1", kind: "permission", payload: { toolName: "Bash", toolInput: {} } });
  const p2 = store.request({ sessionId: "s2", kind: "permission", payload: { toolName: "Edit", toolInput: {} } });
  const [a, b] = store.list();
  assert.equal(a.id !== b.id, true);
  store.resolve(b.id, { decision: "deny" });
  assert.deepEqual(await p2, { decision: "deny" });
  assert.equal(store.list().length, 1);
  store.resolve(a.id, { decision: "allow" });
  assert.deepEqual(await p1, { decision: "allow" });
});

test("question validates exact answer keys and stays pending on invalid body", async () => {
  const store = new ActionStore({ waitMs: 500 });
  const p = store.request({ sessionId: "s1", kind: "question", payload: { questions } });
  const [item] = store.list();
  assert.equal(store.resolve(item.id, { answers: { "Wrong?": "A" } }), false);
  assert.equal(store.resolve(item.id, { answers: { "Pick?": 7 } }), false);
  assert.equal(store.resolve(item.id, { answers: { "Pick?": "x".repeat(4001) } }), false);
  assert.equal(store.list().length, 1);
  assert.equal(store.resolve(item.id, { answers: { "Pick?": "A" } }), true);
  assert.deepEqual(await p, { answers: { "Pick?": "A" } });
});
