import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, writeFileSync, chmodSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { PromptQueue } from "../src/queue.mjs";
import { spawnResume, isPhoneTurn } from "../src/resume.mjs";

test("queue keeps order and cancels by id", () => {
  const q = new PromptQueue();
  const a = q.enqueue("s1", "first");
  const b = q.enqueue("s1", "second");
  assert.deepEqual(q.list("s1").map((i) => i.text), ["first", "second"]);
  assert.equal(q.cancel("s1", a.id), true);
  assert.equal(q.cancel("s1", "nope"), false);
  assert.deepEqual(q.list("s1").map((i) => i.id), [b.id]);
  assert.equal(q.size("s1"), 1);
  assert.equal(q.drain("s1").text, "second");
  assert.equal(q.drain("s1"), null);
});

test("spawnResume passes prompt via stdin untouched and tracks phone turn", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-resume-"));
  const out = join(dir, "out.txt");
  const bin = join(dir, "fake-claude.sh");
  writeFileSync(bin, '#!/bin/sh\ncat > "$OUT"\n');
  chmodSync(bin, 0o755);
  process.env.OUT = out;
  const text = '--not-a-flag\nline2 "quoted" ☃';
  const events = [];
  await new Promise((resolve) => {
    spawnResume({
      sessionId: "sess-1",
      cwd: dir,
      mode: "default",
      text,
      claudeBin: bin,
      stateDir: dir,
      showTerminal: false,
      onStart: (id) => events.push(`start:${id}:${isPhoneTurn(id)}`),
      onExit: (id) => {
        events.push(`exit:${id}:${isPhoneTurn(id)}`);
        resolve();
      },
    });
  });
  assert.equal(readFileSync(out, "utf8"), text);
  assert.deepEqual(events, ["start:sess-1:true", "exit:sess-1:false"]);
});

test("queue persists to file across instances", () => {
  const dir = mkdtempSync(join(tmpdir(), "co-q-"));
  const file = join(dir, "queues.json");
  const q1 = new PromptQueue({ file });
  q1.enqueue("s1", "first");
  q1.enqueue("s1", "second");
  const q2 = new PromptQueue({ file });
  assert.deepEqual(q2.list("s1").map((i) => i.text), ["first", "second"]);
  q2.drain("s1");
  const q3 = new PromptQueue({ file });
  assert.deepEqual(q3.list("s1").map((i) => i.text), ["second"]);
  q3.cancel("s1", q3.list("s1")[0].id);
  const q4 = new PromptQueue({ file });
  assert.equal(q4.size("s1"), 0);
});
