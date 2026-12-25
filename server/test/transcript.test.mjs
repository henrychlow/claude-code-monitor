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
  assert.equal(s.activity[0].text, "Let me look");
});

test("activity kinds, tool name, error flag, and duplicate message id dropped", () => {
  const s = summarizeTranscript(text);
  assert.deepEqual(s.activity.map((a) => a.kind), ["thought", "tool", "result", "text"]);
  assert.equal(s.activity[1].tool, "Bash");
  assert.match(s.activity[1].text, /npm test/);
  assert.equal(s.activity[2].error, true);
  assert.equal(s.activity[3].text, "All done");
});

test("maxActivity keeps the tail", () => {
  const s = summarizeTranscript(text, { maxActivity: 2 });
  assert.deepEqual(s.activity.map((a) => a.kind), ["result", "text"]);
});
