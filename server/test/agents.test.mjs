import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, mkdirSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { listAgents, findTranscript } from "../src/agents.mjs";

test("listAgents parses agents json and normalizes missing waitingFor", async () => {
  const run = async () =>
    JSON.stringify([{ pid: 1, cwd: "/p", kind: "interactive", startedAt: 123, sessionId: "s1", name: "n", status: "busy" }]);
  const out = await listAgents({ run });
  assert.deepEqual(out, [
    { sessionId: "s1", pid: 1, cwd: "/p", status: "busy", waitingFor: null, kind: "interactive", name: "n", startedAt: 123 },
  ]);
});

test("listAgents returns empty on error", async () => {
  const run = async () => {
    throw new Error("boom");
  };
  assert.deepEqual(await listAgents({ run }), []);
});

test("findTranscript finds session file in any project dir", async () => {
  const root = mkdtempSync(join(tmpdir(), "co-proj-"));
  mkdirSync(join(root, "p1"));
  const file = join(root, "p1", "abc.jsonl");
  writeFileSync(file, "");
  assert.equal(await findTranscript("abc", root), file);
  assert.equal(await findTranscript("missing", root), null);
});
