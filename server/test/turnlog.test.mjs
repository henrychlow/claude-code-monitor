import { test } from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { appendFileSync, existsSync, mkdtempSync, readFileSync, readdirSync, statSync, writeFileSync, chmodSync, mkdirSync, utimesSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DONE_MARKER, buildCommandScript, claimTurnWindow, formatStreamLine, isTurnWindowAlive, makeDoneMarker, openTurnWindow, prepareTurnLog, pruneTurnFiles, turnPaths } from "../src/turnlog.mjs";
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
  const script = buildCommandScript({ logPath: "/tmp/a b/x.log", cwd: "/Users/it's", heartbeatPath: "/tmp/a b/x.alive", startOffset: 42, nodeBin: "/n", tailScript: "/t.mjs" });
  assert.match(script, /^#!\/bin\/zsh\ncd '\/Users\/it'\\''s'\n/);
  assert.match(script, /'\/t\.mjs' '\/tmp\/a b\/x\.log' '\/tmp\/a b\/x\.alive' 42\n$/);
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
  // Stable per-session log + opening claim; no per-turn files.
  const base = opened[0].logPath.split("/").pop().replace(/\.log$/, "");
  assert.deepEqual(readdirSync(join(stateDir, "turns")).sort(), [`${base}.alive`, `${base}.log`]);
  assert.equal(statSync(opened[0].logPath).mode & 0o777, 0o600);
  assert.equal(statSync(join(stateDir, "turns")).mode & 0o777, 0o700);
  assert.equal(opened[0].heartbeatPath, opened[0].logPath.replace(/\.log$/, ".alive"));
  assert.equal(opened[0].startOffset, 0);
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
  for (const name of [
    "sess-1-123.log", "sess-1-123.command", "recent-2-456.log",
    "stable-aaaaaaaa.log", "stable-aaaaaaaa.command", "stable-aaaaaaaa.alive", "stable-aaaaaaaa.log.old",
    "active-bbbbbbbb.log", "active-bbbbbbbb.command", "active-bbbbbbbb.alive",
  ]) {
    writeFileSync(join(dir, name), "x");
  }
  writeFileSync(join(dir, "keep.txt"), "keep");
  for (const name of readdirSync(dir)) {
    if (name !== "keep.txt" && name !== "recent-2-456.log" && name !== "active-bbbbbbbb.alive") {
      utimesSync(join(dir, name), old, old);
    }
  }
  // Legacy pair (2) + whole stable trio/rotation (4); the active session's
  // old log/command survive because its heartbeat sibling is recent.
  assert.equal(pruneTurnFiles(dir, { maxAgeMs: 7 * 24 * 60 * 60_000 }), 6);
  assert.deepEqual(readdirSync(dir).sort(), [
    "active-bbbbbbbb.alive", "active-bbbbbbbb.command", "active-bbbbbbbb.log", "keep.txt", "recent-2-456.log",
  ]);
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

test("second turn for the same session reuses the window; stale heartbeat reopens; other sessions open separately", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-res-reuse-"));
  const stateDir = join(dir, "state");
  const bin = join(dir, "fake.sh");
  writeFileSync(bin, "#!/bin/sh\ncat > /dev/null\n");
  chmodSync(bin, 0o755);
  const opened = [];
  const turn = (sessionId, text) => new Promise((resolve) => {
    spawnResume({
      sessionId, cwd: dir, mode: "default", text, claudeBin: bin, stateDir,
      showTerminal: true, openWindow: (o) => opened.push(o), onExit: () => resolve(),
    });
  });
  await turn("sess-reuse", "first prompt");
  await turn("sess-reuse", "second prompt");
  assert.equal(opened.length, 1, "second turn must not open a new Terminal window");
  const log = readFileSync(opened[0].logPath, "utf8");
  assert.match(log, /You: first prompt/);
  assert.match(log, /You: second prompt/);
  assert.equal((log.match(/turn complete/g) ?? []).length, 2);
  // Simulate Henry closing the window long ago: dead pid + old heartbeat.
  const stale = Date.now() - 60 * 60_000;
  writeFileSync(opened[0].heartbeatPath, `999999\n${stale}\n`);
  utimesSync(opened[0].heartbeatPath, stale / 1000, stale / 1000);
  await turn("sess-reuse", "third prompt");
  assert.equal(opened.length, 2, "closed/stale window must reopen");
  assert.equal(opened[1].logPath, opened[0].logPath, "same stable log");
  assert.ok(opened[1].startOffset > 0, "reopened window tails from the new turn, not history");
  await turn("sess-other", "other session");
  assert.equal(opened.length, 3, "a different session gets its own window");
  assert.notEqual(opened[2].logPath, opened[0].logPath);
});

test("isTurnWindowAlive honours claim, fresh heartbeat, live pid, and staleness", () => {
  const dir = mkdtempSync(join(tmpdir(), "co-alive-"));
  const hb = join(dir, "s.alive");
  assert.equal(isTurnWindowAlive(hb), false);
  claimTurnWindow(hb);
  assert.equal(isTurnWindowAlive(hb), true);
  assert.equal(isTurnWindowAlive(hb, { now: Date.now() + 60_000 }), false, "opening claim expires");
  writeFileSync(hb, `${process.pid}\n${Date.now()}\n`);
  assert.equal(isTurnWindowAlive(hb), true);
  // Stale timestamp but pid alive (Mac woke from sleep): still open.
  writeFileSync(hb, `${process.pid}\n${Date.now() - 5 * 60_000}\n`);
  assert.equal(isTurnWindowAlive(hb), true);
  writeFileSync(hb, `999999\n${Date.now() - 5 * 60_000}\n`);
  assert.equal(isTurnWindowAlive(hb, { isPidAlive: () => false }), false);
  writeFileSync(hb, `${process.pid}\n${Date.now() - 60 * 60_000}\n`);
  assert.equal(isTurnWindowAlive(hb), false, "very old heartbeat never suppresses reopening");
});

test("prepareTurnLog appends with offset and rotates an oversized log", () => {
  const dir = mkdtempSync(join(tmpdir(), "co-prep-"));
  const turnsDir = join(dir, "turns");
  const first = prepareTurnLog({ turnsDir, sessionId: "sess-prep", header: "header one\n" });
  assert.equal(first.startOffset, 0);
  const second = prepareTurnLog({ turnsDir, sessionId: "sess-prep", header: "header two\n" });
  assert.equal(second.startOffset, "header one\n".length);
  assert.equal(second.logPath, first.logPath);
  assert.match(readFileSync(first.logPath, "utf8"), /header one\n\nheader two/);
  appendFileSync(first.logPath, "x".repeat(2048));
  const third = prepareTurnLog({ turnsDir, sessionId: "sess-prep", header: "header three\n", maxBytes: 1024 });
  assert.equal(third.startOffset, 0);
  assert.equal(readFileSync(first.logPath, "utf8"), "header three\n");
  assert.match(readFileSync(third.rotatedPath, "utf8"), /header one/);
  assert.equal(statSync(first.logPath).mode & 0o777, 0o600);
  // Case-only-differing ids get different files.
  assert.notEqual(turnPaths(turnsDir, "Sess-Prep").logPath.toLowerCase(), first.logPath.toLowerCase());
});

test("tail-turn stays alive across turns, heartbeats, and cleans up on SIGHUP", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-tail-live-"));
  const logPath = join(dir, "sess-aaaaaaaa.log");
  const heartbeatPath = join(dir, "sess-aaaaaaaa.alive");
  writeFileSync(logPath, "turn one\n");
  const child = spawn(process.execPath, [TAIL_TURN, logPath, heartbeatPath, "0"], { stdio: ["ignore", "pipe", "pipe"] });
  let out = "";
  child.stdout.on("data", (c) => (out += c));
  const closed = new Promise((resolve) => child.on("close", resolve));
  try {
    await waitFor(() => out.includes("turn one"));
    await waitFor(() => existsSync(heartbeatPath) && readFileSync(heartbeatPath, "utf8").startsWith(`${child.pid}\n`));
    appendFileSync(logPath, `${makeDoneMarker()} (exit 0)\nturn two\n`);
    await waitFor(() => out.includes("turn two"));
    assert.equal(child.exitCode, null, "tail must not exit on turn complete");
    child.kill("SIGHUP"); // Terminal window closed
    await closed;
    assert.equal(existsSync(heartbeatPath), false, "heartbeat removed so next turn reopens");
  } finally {
    try { child.kill("SIGKILL"); } catch {}
  }
});
