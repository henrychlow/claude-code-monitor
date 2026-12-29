import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, writeFileSync, chmodSync, readFileSync, statSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { PromptQueue } from "../src/queue.mjs";
import { spawnResume, isPhoneTurn } from "../src/resume.mjs";

test("queue keeps order, peeks/removes/requeues and cancels by id", () => {
  const q = new PromptQueue();
  const a = q.enqueue("s1", "first");
  const b = q.enqueue("s1", "second");
  assert.deepEqual(q.list("s1").map((i) => i.text), ["first", "second"]);
  assert.equal(q.peek("s1").id, a.id);
  assert.equal(q.remove("s1", a.id), true);
  assert.equal(q.remove("s1", a.id), false);
  q.requeueFront("s1", a);
  assert.deepEqual(q.list("s1").map((i) => i.text), ["first", "second"]);
  assert.equal(q.cancel("s1", a.id), true);
  assert.equal(q.cancel("s1", "nope"), false);
  assert.deepEqual(q.list("s1").map((i) => i.id), [b.id]);
  assert.equal(q.size("s1"), 1);
  assert.deepEqual(q.keys(), ["s1"]);
  assert.equal(q.drain("s1").text, "second");
  assert.equal(q.drain("s1"), null);
});

test("queue caps per-session length with a clear error", () => {
  const q = new PromptQueue({ maxLength: 2 });
  q.enqueue("s1", "one");
  q.enqueue("s1", "two");
  assert.throws(() => q.enqueue("s1", "three"), (e) => e.code === "QUEUE_FULL" && /max 2/.test(e.message));
  assert.equal(q.size("s1"), 2);
  assert.equal(q.requeueFront("s1", { id: "other", text: "x", createdAt: "t" }), false);
  assert.equal(q.size("s1"), 2);
});

test("queue load validates item shapes and max length", () => {
  const dir = mkdtempSync(join(tmpdir(), "co-q-validate-"));
  const file = join(dir, "queues.json");
  writeFileSync(
    file,
    JSON.stringify({
      s1: [
        { id: "a", text: "keep", createdAt: "t" },
        null,
        { id: 2, text: "bad", createdAt: "t" },
        { id: "b", text: "   ", createdAt: "t" },
        { id: "c", text: "keep2" },
        { id: "d", text: "keep3", createdAt: "t" },
      ],
      "../bad": [{ id: "x", text: "bad key", createdAt: "t" }],
      s2: { nope: true },
    }),
  );
  const q = new PromptQueue({ file, maxLength: 2 });
  assert.deepEqual(q.list("s1").map((i) => i.id), ["a", "d"]);
  assert.equal(q.list("../bad").length, 0);
  assert.equal(q.size("s2"), 0);
});

test("queue save errors propagate and roll back memory", () => {
  const q = new PromptQueue();
  q.enqueue("s1", "first");
  q.save = () => {
    throw new Error("disk full");
  };
  assert.throws(() => q.enqueue("s1", "second"), /disk full/);
  assert.deepEqual(q.list("s1").map((i) => i.text), ["first"]);
  assert.throws(() => q.cancel("s1", q.list("s1")[0].id), /disk full/);
  assert.equal(q.size("s1"), 1);
});

test("spawnResume passes prompt via stdin untouched and tracks phone turn", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-resume-"));
  const out = join(dir, "out.txt");
  const argsFile = join(dir, "args.txt");
  const bin = join(dir, "fake-claude.sh");
  writeFileSync(bin, `#!/bin/sh\nprintf '%s\\n' "$@" > "$ARGS"\ncat > "$OUT"\n`);
  chmodSync(bin, 0o755);
  process.env.OUT = out;
  process.env.ARGS = argsFile;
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
  assert.match(readFileSync(argsFile, "utf8"), /--resume=sess-1\n/);
  assert.deepEqual(events, ["start:sess-1:true", "exit:sess-1:false"]);
});

test("queue persists to file across instances with 0600 permissions", () => {
  const dir = mkdtempSync(join(tmpdir(), "co-q-"));
  const file = join(dir, "state", "queues.json");
  const q1 = new PromptQueue({ file });
  q1.enqueue("s1", "first");
  q1.enqueue("s1", "second");
  assert.equal(statSync(file).mode & 0o777, 0o600);
  const q2 = new PromptQueue({ file });
  assert.deepEqual(q2.list("s1").map((i) => i.text), ["first", "second"]);
  q2.drain("s1");
  const q3 = new PromptQueue({ file });
  assert.deepEqual(q3.list("s1").map((i) => i.text), ["second"]);
  q3.cancel("s1", q3.list("s1")[0].id);
  const q4 = new PromptQueue({ file });
  assert.equal(q4.size("s1"), 0);
});
