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
