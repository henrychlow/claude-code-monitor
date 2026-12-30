import { spawn } from "node:child_process";
import { accessSync, appendFileSync, constants, statSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { CLAUDE_BIN } from "./agents.mjs";
import { isValidSessionId } from "./ids.mjs";
import { claimTurnWindow, formatStreamLine, isTurnWindowAlive, makeDoneMarker, openTurnWindow, prepareTurnLog, turnPaths } from "./turnlog.mjs";

const phoneTurns = new Set();
const activeChildren = new Map();
const DEFAULT_TURN_TIMEOUT_MS = 30 * 60_000;
const MAX_STDOUT_BUFFER = 256 * 1024;

export const isPhoneTurn = (sessionId) => phoneTurns.has(sessionId);
export const phoneTurnIds = () => [...phoneTurns];

export function killPhoneTurns(signal = "SIGTERM") {
  const children = [...activeChildren.values()];
  for (const child of children) {
    try {
      child.kill(signal);
    } catch {}
  }
  return children.length;
}

export function spawnResume({
  sessionId,
  cwd,
  mode,
  text,
  claudeBin = CLAUDE_BIN,
  stateDir = process.env.CLAUDE_PULSE_STATE_DIR || join(homedir(), ".claude-pulse"),
  showTerminal = process.env.CLAUDE_PULSE_SHOW_TERMINAL !== "0",
  openWindow = openTurnWindow,
  onStart = () => {},
  onSpawnError = () => {},
  onExit = () => {},
  turnTimeoutMs = DEFAULT_TURN_TIMEOUT_MS,
}) {
  if (!isValidSessionId(sessionId)) {
    onExit(sessionId, 1);
    return null;
  }
  phoneTurns.add(sessionId);
  let spawned = false;
  let spawnErrorNotified = false;
  const notifySpawnError = () => {
    if (spawned || spawnErrorNotified) return;
    spawnErrorNotified = true;
    try {
      onSpawnError(sessionId);
    } catch {}
  };
  const failBeforeStart = () => {
    phoneTurns.delete(sessionId);
    notifySpawnError();
    onExit(sessionId, 1);
    return null;
  };
  let cwdOk = false;
  try {
    cwdOk = statSync(cwd).isDirectory();
  } catch {}
  let binOk = true;
  if (String(claudeBin).includes("/")) {
    try {
      accessSync(claudeBin, constants.X_OK);
    } catch {
      binOk = false;
    }
  }
  if (!cwdOk || !binOk) return failBeforeStart();
  // stream-json keeps the turn visible both to the app (stdout log) and to the Mac (Terminal tail window)
  let child;
  try {
    child = spawn(
      claudeBin,
      ["-p", `--resume=${sessionId}`, "--permission-mode", mode, "--output-format", "stream-json", "--verbose"],
      {
        cwd,
        stdio: ["pipe", "pipe", "pipe"],
        env: { ...process.env, CLAUDE_CODE_SESSION_ID: sessionId },
      },
    );
  } catch {
    return failBeforeStart();
  }
  activeChildren.set(sessionId, child);

  // Stable per-session log: every phone prompt appends to the same file and
  // continues in the same Terminal window; a new window opens only when no
  // live tail heartbeat exists for this session (first turn, or Henry closed it).
  const turnsDir = join(stateDir, "turns");
  const doneMarker = makeDoneMarker();
  let { logPath, heartbeatPath } = turnPaths(turnsDir, sessionId);
  let startOffset = 0;
  try {
    ({ logPath, heartbeatPath, startOffset } = prepareTurnLog({
      turnsDir,
      sessionId,
      header: `[${new Date().toLocaleTimeString()}] Phone prompt → ${cwd}\n\nYou: ${text.trim()}\n\n`,
    }));
  } catch {}
  const log = (s) => {
    try {
      if (s) appendFileSync(logPath, s);
    } catch {}
  };
  if (showTerminal) {
    try {
      if (!isTurnWindowAlive(heartbeatPath)) {
        claimTurnWindow(heartbeatPath);
        openWindow({ logPath, cwd, heartbeatPath, startOffset });
      }
    } catch {}
  }

  let buf = "";
  let errTail = "";
  const logLine = (line) => {
    const pretty = formatStreamLine(line);
    if (pretty) log(pretty);
  };
  const flushStdoutBuffer = () => {
    let nl;
    while ((nl = buf.indexOf("\n")) >= 0) {
      const line = buf.slice(0, nl);
      buf = buf.slice(nl + 1);
      logLine(line);
    }
    if (buf.length > MAX_STDOUT_BUFFER) {
      // Bound memory for a single unterminated/oversized stream-json line.
      buf = buf.slice(-MAX_STDOUT_BUFFER);
    }
  };
  child.stdout?.setEncoding?.("utf8");
  child.stdout?.on?.("data", (chunk) => {
    buf += chunk;
    flushStdoutBuffer();
  });
  child.stdout?.on?.("error", () => {});
  child.stderr?.setEncoding?.("utf8");
  child.stderr?.on?.("data", (c) => {
    errTail = (errTail + c).slice(-2000);
  });
  child.stderr?.on?.("error", () => {});

  child.once("spawn", () => {
    spawned = true;
    try {
      onStart(sessionId);
    } catch {}
  });
  child.stdin?.on?.("error", () => {});
  try {
    child.stdin?.end?.(text); // prompt via stdin so leading dashes are never parsed as flags
  } catch {}
  let exited = false;
  let timedOut = false;
  let forceTimer = null;
  const timer = setTimeout(() => {
    timedOut = true;
    try {
      child.kill("SIGTERM");
    } catch {}
    forceTimer = setTimeout(() => {
      try {
        child.kill("SIGKILL");
      } catch {}
      finish(124);
    }, 5000);
    forceTimer.unref?.();
  }, turnTimeoutMs);
  timer.unref?.();
  const finish = (code) => {
    if (exited) return;
    exited = true;
    clearTimeout(timer);
    if (forceTimer) clearTimeout(forceTimer);
    const noise = /unrecognized_model|doesn't recognize the model/;
    const errs = errTail.split("\n").filter((l) => l.trim() && !noise.test(l)).join("\n");
    if (errs) log(`stderr: ${errs}\n`);
    if (buf.trim()) logLine(buf);
    buf = "";
    const finalCode = timedOut ? 124 : code;
    log(`\n${doneMarker} (exit ${finalCode})\n`);
    phoneTurns.delete(sessionId);
    if (activeChildren.get(sessionId) === child) activeChildren.delete(sessionId);
    notifySpawnError();
    try {
      onExit(sessionId, finalCode);
    } catch {}
  };
  child.on("close", (code) => finish(code));
  child.on("error", () => finish(1));
  return child;
}
