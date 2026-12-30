import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { summarizeTranscript } from "../src/transcript.mjs";

const text = readFileSync(new URL("./fixtures/session.jsonl", import.meta.url), "utf8");

test("title, usage, context, timings and activity from a mixed transcript", () => {
  const s = summarizeTranscript(text);
  assert.equal(s.title, "Fix the login bug");
  assert.equal(s.cwd, "/Users/dev/Projects/demo");
  assert.deepEqual(s.usage, { input: 300, output: 80, cacheRead: 3000, cacheWrite: 10 });
  assert.deepEqual(s.context, { tokens: 2200, window: null });
  assert.equal(s.startedAt, "2026-12-25T10:00:00Z");
  assert.equal(s.turnStartedAt, "2026-12-25T10:00:00Z");
  assert.equal(s.lastActivity, "2026-12-25T10:00:20Z");
  assert.equal(s.activity[0].kind, "user");
  assert.equal(s.activity[0].text, "Fix the login bug");
  assert.equal(s.activity[1].text, "Let me look");
});

test("activity kinds, tool name, error flag, and duplicate message id dropped", () => {
  const s = summarizeTranscript(text);
  assert.deepEqual(s.activity.map((a) => a.kind), ["user", "thought", "tool", "result", "text"]);
  assert.equal(s.activity[2].tool, "Bash");
  assert.match(s.activity[2].text, /npm test/);
  assert.equal(s.activity[3].error, true);
  assert.equal(s.activity[4].text, "All done");
});

test("maxActivity keeps the tail", () => {
  const s = summarizeTranscript(text, { maxActivity: 2 });
  assert.deepEqual(s.activity.map((a) => a.kind), ["result", "text"]);
});

test("streamed response split across lines keeps every block and counts usage once", () => {
  const streamed = readFileSync(new URL("./fixtures/session-streamed.jsonl", import.meta.url), "utf8");
  const s = summarizeTranscript(streamed);
  assert.deepEqual(s.activity.map((a) => a.kind), ["user", "thought", "tool", "text"]);
  assert.deepEqual(s.usage, { input: 10, output: 5, cacheRead: 0, cacheWrite: 0 });
});

test("top-level isMeta lines are neither title nor turn start", () => {
  const meta = [
    JSON.stringify({ type: "user", timestamp: "2026-12-25T11:00:05Z", message: { role: "user", content: "Real task" } }),
    JSON.stringify({ type: "user", isMeta: true, timestamp: "2026-12-25T11:00:09Z", message: { role: "user", content: "<local-command-stdout>out</local-command-stdout>" } }),
  ].join("\n");
  const s = summarizeTranscript(meta);
  assert.equal(s.title, "Real task");
  assert.equal(s.turnStartedAt, "2026-12-25T11:00:05Z");
});

test("maxActivity 0 yields empty activity", () => {
  assert.equal(summarizeTranscript(text, { maxActivity: 0 }).activity.length, 0);
});

test("custom-title record drives the session name", () => {
  const withTitle = text + '\n' + JSON.stringify({ type: "custom-title", customTitle: "renamed session", sessionId: "x" }) + "\n";
  assert.equal(summarizeTranscript(withTitle).customTitle, "renamed session");
  assert.equal(summarizeTranscript(text).customTitle, null);
});

test("assistant text and thinking activity are clipped to 2000 chars", () => {
  const long = "x".repeat(2500);
  const lines = [
    { type: "assistant", timestamp: "2026-12-25T10:00:00Z", message: { id: "a1", content: [{ type: "text", text: long }, { type: "thinking", thinking: long }] } },
  ]
    .map((l) => JSON.stringify(l))
    .join("\n");
  const s = summarizeTranscript(lines);
  assert.equal(s.activity.length, 2);
  assert.equal(s.activity[0].text.length, 2000);
  assert.equal(s.activity[1].text.length, 2000);
});

test("corrupt transcript lines never throw and non-numeric values stay sane", () => {
  const bad = [
    "not json",
    "null",
    "[]",
    '"string"',
    "123",
    JSON.stringify({ type: "user", timestamp: 123, cwd: 42, message: { role: "user", content: 123 } }),
    JSON.stringify({ type: "assistant", timestamp: 456, message: { id: "m1", usage: { input_tokens: "oops", output_tokens: {}, cache_read_input_tokens: -4 }, content: [{ type: "text", text: "bad usage" }] } }),
    JSON.stringify({ type: "assistant", timestamp: "2026-12-25T10:00:00Z", message: { id: "m2", usage: { input_tokens: 5, output_tokens: 2, cache_read_input_tokens: 3, cache_creation_input_tokens: 1 }, content: [{ type: "text", text: "good usage" }] } }),
    '{"type":"assistant","timestamp":"2026-12-25T10:00:01Z","message":{"id":"m3","usage":{"input_tokens":1e999,"output_tokens":1,"cache_read_input_tokens":0},"content":[{"type":"text","text":"inf"}]}}',
    JSON.stringify({ type: "custom-title", customTitle: 999, cwd: { bad: true } }),
    JSON.stringify({ type: "custom-title", customTitle: "Good title", cwd: 7 }),
    JSON.stringify({ type: "user", timestamp: "2026-12-25T10:00:00Z", cwd: "/p/ok", message: { role: "user", content: "Valid" } }),
  ].join("\n");
  const s = summarizeTranscript(bad);
  assert.equal(s.title, "Valid");
  assert.equal(s.cwd, "/p/ok");
  assert.equal(s.customTitle, "Good title");
  assert.equal(s.startedAt, "2026-12-25T10:00:00Z");
  assert.ok(Number.isFinite(s.usage.input));
  assert.ok(Number.isFinite(s.usage.output));
  assert.ok(Number.isFinite(s.context.tokens));
  assert.deepEqual(s.usage, { input: 5, output: 3, cacheRead: 3, cacheWrite: 1 });
  assert.equal(s.context.tokens, 0);
});
