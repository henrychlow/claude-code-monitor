import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, readdirSync, statSync, writeFileSync, chmodSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DONE_MARKER, buildCommandScript, formatStreamLine, openTurnWindow } from "../src/turnlog.mjs";
import { spawnResume } from "../src/resume.mjs";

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

test("command script quotes paths and openTurnWindow writes an executable .command", () => {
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
  assert.ok((statSync(cmd).mode & 0o111) !== 0);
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
  assert.equal(readdirSync(join(stateDir, "turns")).length, 1);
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
