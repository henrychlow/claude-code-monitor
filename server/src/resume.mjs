import { spawn } from "node:child_process";
import { appendFileSync, mkdirSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { CLAUDE_BIN } from "./agents.mjs";
import { DONE_MARKER, formatStreamLine, openTurnWindow } from "./turnlog.mjs";

const phoneTurns = new Set();

export const isPhoneTurn = (sessionId) => phoneTurns.has(sessionId);

export function spawnResume({
  sessionId,
  cwd,
  mode,
  text,
  claudeBin = CLAUDE_BIN,
  stateDir = process.env.CLAUDE_OFFICE_STATE_DIR || join(homedir(), ".claude-office"),
  showTerminal = process.env.CLAUDE_OFFICE_SHOW_TERMINAL !== "0",
  openWindow = openTurnWindow,
  onStart = () => {},
  onExit = () => {},
}) {
  phoneTurns.add(sessionId);
  // stream-json keeps the turn visible both to the app (stdout log) and to the Mac (Terminal tail window)
  const child = spawn(claudeBin, ["-p", "--resume", sessionId, "--permission-mode", mode, "--output-format", "stream-json", "--verbose"], {
    cwd,
    stdio: ["pipe", "pipe", "pipe"],
    env: { ...process.env, CLAUDE_CODE_SESSION_ID: sessionId },
  });

  const turnsDir = join(stateDir, "turns");
  const logPath = join(turnsDir, `${sessionId.slice(0, 8)}-${Date.now()}.log`);
  try {
    mkdirSync(turnsDir, { recursive: true });
    writeFileSync(logPath, `[${new Date().toLocaleTimeString()}] Phone prompt → ${cwd}\n\nYou: ${text.trim()}\n\n`);
  } catch {}
  const log = (s) => {
    try {
      if (s) appendFileSync(logPath, s);
    } catch {}
  };
  if (showTerminal) {
    try {
      openWindow({ logPath, cwd });
    } catch {}
  }

  let buf = "";
  let errTail = "";
  child.stdout.setEncoding("utf8");
  child.stdout.on("data", (chunk) => {
    buf += chunk;
    let nl;
    while ((nl = buf.indexOf("\n")) >= 0) {
      const line = buf.slice(0, nl);
      buf = buf.slice(nl + 1);
      const pretty = formatStreamLine(line);
      if (pretty) log(pretty);
    }
  });
  child.stderr.setEncoding("utf8");
  child.stderr.on("data", (c) => {
    errTail = (errTail + c).slice(-2000);
  });

  onStart(sessionId);
  child.stdin.on("error", () => {});
  child.stdin.end(text); // prompt via stdin so leading dashes are never parsed as flags
  let exited = false;
  const finish = (code) => {
    if (exited) return;
    exited = true;
    const noise = /unrecognized_model|doesn't recognize the model/;
    const errs = errTail.split("\n").filter((l) => l.trim() && !noise.test(l)).join("\n");
    if (errs) log(`stderr: ${errs}\n`);
    log(`\n${DONE_MARKER} (exit ${code})\n`);
    phoneTurns.delete(sessionId);
    onExit(sessionId, code);
  };
  child.on("close", (code) => finish(code));
  child.on("error", () => finish(1));
  return child;
}
