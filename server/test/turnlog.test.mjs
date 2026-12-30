import { test } from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { mkdtempSync, readFileSync, readdirSync, statSync, writeFileSync, chmodSync, mkdirSync, utimesSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DONE_MARKER, buildCommandScript, formatStreamLine, makeDoneMarker, openTurnWindow, pruneTurnFiles } from "../src/turnlog.mjs";
import { spawnResume, isPhoneTurn, killPhoneTurns } from "../src/resume.mjs";

const TAIL_TURN = new URL("../src/tail-turn.mjs", import.meta.url).pathname;

async function waitFor(fn, ms = 2000) {
  const end = Date.now() + ms;
  while (Date.now() < end) {
    const v = fn();
    if (v) return v;
    await new Promise((r) => setTimeout(r, 20));
  }
  throw new Error("waitFor timeout");
}

test("formatStreamLine turns events into readable lines", () => {
  assert.equal(formatStreamLine("not json"), null);
  assert.equal(formatStreamLine(JSON.stringify({ type: "system", subtype: "init" })), null);
  const a = formatStreamLine(JSON.stringify({
    type: "assistant",
    message: { content: [{ type: "thinking", thinking: "hmm" }, { type: "tool_use", name: "Bash", input: { command: "ls" } }, { type: "text", text: "Hello" }] },
  }));
  assert.match(a, /thinking: hmm/);
  assert.match(a, /→ Bash: \{"command":"ls"\}/);
  assert.match(a, /Claude: Hello/);
  const u = formatStreamLine(JSON.stringify({ type: "user", message: { content: [{ type: "tool_result", is_error: true, content: "boom" }] } }));
  assert.equal(u.trim(), "← error: boom");
  const r = formatStreamLine(JSON.stringify({ type: "result", duration_ms: 1200, num_turns: 2 }));
  assert.equal(r.trim(), "— result (1.2s, 2 turns)");
});

test("command script quotes paths and openTurnWindow writes an owner-only .command", () => {
  const script = buildCommandScript({ logPath: "/tmp/a b/x.log", cwd: "/Users/it's", nodeBin: "/n", tailScript: "/t.mjs" });
  assert.match(script, /^#!\/bin\/zsh\ncd '\/Users\/it'\\''s'\n/);
  const dir = mkdtempSync(join(tmpdir(), "co-tl-"));
  const logPath = join(dir, "turn.log");
  writeFileSync(logPath, "hi\n");
  let opened = null;
  const cmd = openTurnWindow({ logPath, cwd: dir, nodeBin: "/n", tailScript: "/t.mjs", opener: (p) => (opened = p) });
  assert.equal(cmd, join(dir, "turn.command"));
  assert.equal(opened, cmd);
  assert.match(readFileSync(cmd, "utf8"), /\/t\.mjs/);
  assert.equal(statSync(cmd).mode & 0o777, 0o700);
});

test("spawnResume streams readable log, opens window, and writes done marker", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res-"));
  const stateDir = join(dir, "state");
  const bin = join(dir, "fake-claude.sh");
  writeFileSync(bin, [
    "#!/bin/sh",
    "cat > /dev/null",
    `printf '%s\\n' '{"type":"assistant","message":{"content":[{"type":"text","text":"hello there"}]}}'`,
    `printf '%s\\n' '{"type":"result","duration_ms":1200,"num_turns":1}'`,
  ].join("\n") + "\n");
  chmodSync(bin, 0o755);
  const opened = [];
  await new Promise((resolve) => {
    spawnResume({
      sessionId: "sess-stream-1",
      cwd: dir,
      mode: "default",
      text: "hi from phone",
      claudeBin: bin,
      stateDir,
      showTerminal: true,
      openWindow: (o) => opened.push(o),
      onExit: () => resolve(),
    });
  });
  assert.equal(opened.length, 1);
  assert.equal(opened[0].cwd, dir);
  const log = readFileSync(opened[0].logPath, "utf8");
  assert.match(log, /You: hi from phone/);
  assert.match(log, /Claude: hello there/);
  assert.match(log, /— result \(1\.2s, 1 turns\)/);
  assert.ok(log.includes(DONE_MARKER));
  assert.match(log, /--- turn complete --- [0-9a-f-]+ \(exit 0\)/);
  assert.equal(readdirSync(join(stateDir, "turns")).length, 1);
  assert.equal(statSync(opened[0].logPath).mode & 0o777, 0o600);
  assert.equal(statSync(join(stateDir, "turns")).mode & 0o777, 0o700);
  assert.equal(opened[0].doneMarker.startsWith(DONE_MARKER), true);
});

test("spawnResume does not open a window when showTerminal is false", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res2-"));
  const bin = join(dir, "fake.sh");
  writeFileSync(bin, "#!/bin/sh\ncat > /dev/null\n");
  chmodSync(bin, 0o755);
  let called = 0;
  await new Promise((resolve) => {
    spawnResume({
      sessionId: "sess-stream-2",
      cwd: dir,
      mode: "default",
      text: "x",
      claudeBin: bin,
      stateDir: join(dir, "state"),
      showTerminal: false,
      openWindow: () => called++,
      onExit: () => resolve(),
    });
  });
  assert.equal(called, 0);
});

test("spawnResume rejects unsafe ids and spawn preconditions without wedging phoneTurns", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res-bad-"));
  const bin = join(dir, "fake.sh");
  writeFileSync(bin, "#!/bin/sh\ncat > /dev/null\n");
  chmodSync(bin, 0o755);
  for (const sessionId of ["../escape", "-flag", ""]) {
    const exits = [];
    const out = spawnResume({
      sessionId,
      cwd: dir,
      mode: "default",
      text: "x",
      claudeBin: bin,
      stateDir: dir,
      showTerminal: false,
      onExit: (id, code) => exits.push([id, code]),
    });
    assert.equal(out, null);
    assert.deepEqual(exits, [[sessionId, 1]]);
    assert.equal(isPhoneTurn(sessionId), false);
  }
  const exits = [];
  const out = spawnResume({
    sessionId: "sess-bad-cwd",
    cwd: join(dir, "missing"),
    mode: "default",
    text: "x",
    claudeBin: bin,
    stateDir: dir,
    showTerminal: false,
    onExit: (id, code) => exits.push([id, code]),
  });
  assert.equal(out, null);
  assert.deepEqual(exits, [["sess-bad-cwd", 1]]);
  assert.equal(isPhoneTurn("sess-bad-cwd"), false);
  assert.equal(readdirSync(dir).includes("turns"), false);
});

test("spawnResume handles child error events and clears phone turn", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res-err-"));
  const bin = "no-such-claude-pulse-binary-xyz";
  const events = [];
  await new Promise((resolve) => {
    spawnResume({
      sessionId: "sess-err-1",
      cwd: dir,
      mode: "default",
      text: "x",
      claudeBin: bin,
      stateDir: join(dir, "state"),
      showTerminal: false,
      onSpawnError: () => events.push("error"),
      onStart: () => events.push("start"),
      onExit: (id, code) => {
        events.push(`exit:${id}:${code}`);
        resolve();
      },
    });
  });
  assert.deepEqual(events, ["error", "exit:sess-err-1:1"]);
  assert.equal(isPhoneTurn("sess-err-1"), false);
});

test("spawnResume times out a hung turn and clears phone turn", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res-timeout-"));
  const bin = join(dir, "hang.sh");
  writeFileSync(bin, "#!/bin/sh\nexec sleep 5\n");
  chmodSync(bin, 0o755);
  const exits = [];
  await new Promise((resolve) => {
    spawnResume({
      sessionId: "sess-timeout",
      cwd: dir,
      mode: "default",
      text: "x",
      claudeBin: bin,
      stateDir: join(dir, "state"),
      showTerminal: false,
      turnTimeoutMs: 50,
      onExit: (id, code) => {
        exits.push(code);
        resolve();
      },
    });
  });
  assert.deepEqual(exits, [124]);
  assert.equal(isPhoneTurn("sess-timeout"), false);
});

test("done markers are unique per turn", () => {
  const a = makeDoneMarker();
  const b = makeDoneMarker();
  assert.notEqual(a, b);
  assert.ok(a.startsWith(DONE_MARKER));
});

test("spawnResume flushes a final partial stream line on close", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res-partial-"));
  const bin = join(dir, "partial.sh");
  writeFileSync(bin, `#!/bin/sh\ncat > /dev/null\nprintf '%s' '{"type":"assistant","message":{"content":[{"type":"text","text":"partial tail"}]}}'\n`);
  chmodSync(bin, 0o755);
  let logPath;
  await new Promise((resolve) => {
    spawnResume({
      sessionId: "sess-partial",
      cwd: dir,
      mode: "default",
      text: "x",
      claudeBin: bin,
      stateDir: join(dir, "state"),
      showTerminal: true,
      openWindow: (o) => (logPath = o.logPath),
      onExit: () => resolve(),
    });
  });
  assert.match(readFileSync(logPath, "utf8"), /Claude: partial tail/);
});

test("pruneTurnFiles removes only old own logs/commands", () => {
  const dir = mkdtempSync(join(tmpdir(), "co-prune-"));
  const old = Date.now() / 1000 - 10 * 24 * 60 * 60;
  for (const name of ["sess-1-123.log", "sess-1-123.command", "recent-2-456.log"]) {
    writeFileSync(join(dir, name), "x");
  }
  writeFileSync(join(dir, "keep.txt"), "keep");
  utimesSync(join(dir, "sess-1-123.log"), old, old);
  utimesSync(join(dir, "sess-1-123.command"), old, old);
  assert.equal(pruneTurnFiles(dir, { maxAgeMs: 7 * 24 * 60 * 60_000 }), 2);
  assert.deepEqual(readdirSync(dir).sort(), ["keep.txt", "recent-2-456.log"]);
});

test("tail-turn reads appended chunks, handles truncation and exits on unique marker", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-tail-"));
  const logPath = join(dir, "turn.log");
  const marker = makeDoneMarker();
  writeFileSync(logPath, "hello\n");
  const child = spawn(process.execPath, [TAIL_TURN, logPath, marker], { stdio: ["ignore", "pipe", "pipe"] });
  let out = "";
  child.stdout.on("data", (c) => (out += c));
  const closed = new Promise((resolve) => child.on("close", resolve));
  try {
    await waitFor(() => out.includes("hello"));
    writeFileSync(logPath, "hello\nworld\n");
    await waitFor(() => out.includes("world"));
    assert.equal(out.match(/hello/g).length, 1);
    writeFileSync(logPath, "reset\n");
    await waitFor(() => out.includes("reset"));
    writeFileSync(logPath, "reset\ndone\n" + marker + "\n");
    await closed;
    assert.match(out, /reset\ndone/);
  } finally {
    try {
      child.kill("SIGKILL");
    } catch {}
  }
});

test("killPhoneTurns kills the active child and clears phoneTurns", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res-kill-"));
  const bin = join(dir, "hang.sh");
  writeFileSync(bin, "#!/bin/sh\nexec sleep 5\n");
  chmodSync(bin, 0o755);
  let started;
  const startedPromise = new Promise((resolve) => (started = resolve));
  const exitPromise = new Promise((resolve) => {
    spawnResume({
      sessionId: "sess-kill",
      cwd: dir,
      mode: "default",
      text: "x",
      claudeBin: bin,
      stateDir: join(dir, "state"),
      showTerminal: false,
      onStart: () => started(),
      onExit: () => resolve(),
    });
  });
  await startedPromise;
  assert.equal(isPhoneTurn("sess-kill"), true);
  assert.equal(killPhoneTurns(), 1);
  await exitPromise;
  assert.equal(isPhoneTurn("sess-kill"), false);
});
