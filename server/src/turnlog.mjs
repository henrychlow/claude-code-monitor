import { appendFileSync, chmodSync, lstatSync, mkdirSync, readdirSync, readFileSync, renameSync, statSync, unlinkSync, writeFileSync } from "node:fs";
import { spawn } from "node:child_process";
import { createHash, randomUUID } from "node:crypto";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

export const DONE_MARKER = "--- turn complete ---";
export const makeDoneMarker = (token = randomUUID()) => `${DONE_MARKER} ${token}`;

// Legacy per-turn files: <prefix>-<epoch-ms>.(log|command).
// Current stable per-session files: <session-id>-<hash8>.(log|command|alive) and .log.old.
const TURN_FILE_RE = /^[A-Za-z0-9][A-Za-z0-9._-]*-(?:\d+\.(?:log|command)|[0-9a-f]{8}\.(?:log|command|alive)|[0-9a-f]{8}\.log\.old)$/;
const turnFileBaseOf = (name) => name.replace(/\.(?:log\.old|log|command|alive)$/, "");

/** Delete only our own old turn files; a session's files survive while any sibling is recent. */
export function pruneTurnFiles(turnsDir, { maxAgeMs = 7 * 24 * 60 * 60_000, now = Date.now() } = {}) {
  const nowMs = typeof now === "function" ? now() : now;
  let names = [];
  try {
    names = readdirSync(turnsDir);
  } catch {
    return 0;
  }
  const groups = new Map();
  for (const name of names) {
    if (!TURN_FILE_RE.test(name)) continue;
    try {
      const st = lstatSync(join(turnsDir, name));
      if (!st.isFile()) continue;
      const base = turnFileBaseOf(name);
      const group = groups.get(base) ?? { newest: 0, names: [] };
      group.newest = Math.max(group.newest, st.mtimeMs);
      group.names.push(name);
      groups.set(base, group);
    } catch {}
  }
  let removed = 0;
  for (const group of groups.values()) {
    if (nowMs - group.newest <= maxAgeMs) continue;
    for (const name of group.names) {
      try {
        unlinkSync(join(turnsDir, name));
        removed++;
      } catch {}
    }
  }
  return removed;
}

export const TURN_LOG_MAX_BYTES = 512 * 1024;

/**
 * Stable per-session turn files, so every phone prompt for a session appends to
 * the same log and continues in the same Terminal window. The hash suffix keeps
 * ids that differ only by case (case-insensitive filesystems) or share a long
 * prefix from colliding; the id itself is already validated filesystem-safe.
 */
export function turnPaths(turnsDir, sessionId) {
  const hash = createHash("sha256").update(String(sessionId)).digest("hex").slice(0, 8);
  const base = join(turnsDir, `${sessionId}-${hash}`);
  return {
    logPath: `${base}.log`,
    commandPath: `${base}.command`,
    heartbeatPath: `${base}.alive`,
    rotatedPath: `${base}.log.old`,
  };
}

function defaultIsPidAlive(pid) {
  try {
    process.kill(pid, 0);
    return true;
  } catch (err) {
    return err?.code === "EPERM"; // exists but owned by someone else
  }
}

/**
 * Is a Terminal tail window for this session already open? The tail rewrites
 * the heartbeat file every second; the server writes a short-lived "opening"
 * claim before spawning Terminal so a fast second turn cannot open a duplicate
 * while the first window is still starting. A stale heartbeat whose pid is
 * still alive (e.g. the Mac just woke from sleep) also counts as open.
 */
export function isTurnWindowAlive(
  heartbeatPath,
  { now = Date.now(), freshMs = 10_000, claimMs = 15_000, pidAliveMs = 10 * 60_000, isPidAlive = defaultIsPidAlive } = {},
) {
  const nowMs = typeof now === "function" ? now() : now;
  let content;
  let mtimeMs;
  try {
    content = readFileSync(heartbeatPath, "utf8");
    mtimeMs = statSync(heartbeatPath).mtimeMs;
  } catch {
    return false;
  }
  const [first, second] = content.trim().split("\n");
  const stamp = Number(second);
  const age = nowMs - (Number.isFinite(stamp) && stamp > 0 ? stamp : mtimeMs);
  if (age < 0) return true; // clock skew: treat as fresh rather than duplicate the window
  if (first === "opening") return age < claimMs;
  const pid = Number(first);
  if (!Number.isInteger(pid) || pid <= 0) return age < freshMs;
  if (age < freshMs) return true;
  return age < pidAliveMs && isPidAlive(pid);
}

/** Reserve the window slot before opening Terminal; the tail overwrites this with its pid heartbeat. */
export function claimTurnWindow(heartbeatPath, now = Date.now()) {
  const nowMs = typeof now === "function" ? now() : now;
  writeFileSync(heartbeatPath, `opening\n${nowMs}\n`, { mode: 0o600 });
  chmodSync(heartbeatPath, 0o600);
}

/**
 * Append a turn header to the session's stable log, rotating first if it grew
 * past the cap. Returns the byte offset the header starts at, so a freshly
 * opened Terminal window tails from this turn instead of replaying history.
 */
export function prepareTurnLog({ turnsDir, sessionId, header, maxBytes = TURN_LOG_MAX_BYTES }) {
  const paths = turnPaths(turnsDir, sessionId);
  mkdirSync(turnsDir, { recursive: true, mode: 0o700 });
  chmodSync(turnsDir, 0o700);
  pruneTurnFiles(turnsDir);
  let startOffset = 0;
  try {
    const size = statSync(paths.logPath).size;
    if (size > maxBytes) {
      try { unlinkSync(paths.rotatedPath); } catch {}
      renameSync(paths.logPath, paths.rotatedPath);
    } else {
      startOffset = size;
    }
  } catch {}
  appendFileSync(paths.logPath, (startOffset > 0 ? "\n" : "") + header, { mode: 0o600 });
  chmodSync(paths.logPath, 0o600);
  return { ...paths, startOffset };
}

const clip = (s, n) => String(s ?? "").replace(/\r/g, "").trim().slice(0, n);

// Turn one stream-json line from `claude -p --output-format stream-json --verbose` into readable text.
export function formatStreamLine(raw) {
  let obj;
  try {
    obj = JSON.parse(raw);
  } catch {
    return null;
  }
  const out = [];
  if (obj.type === "assistant" && Array.isArray(obj.message?.content)) {
    for (const b of obj.message.content) {
      if (b.type === "text" && clip(b.text, 1)) out.push("Claude: " + clip(b.text, 4000));
      else if (b.type === "thinking" && clip(b.thinking, 1)) out.push("thinking: " + clip(b.thinking, 4000));
      else if (b.type === "tool_use") out.push(`→ ${b.name ?? "tool"}: ${clip(JSON.stringify(b.input ?? {}), 500)}`);
    }
  } else if (obj.type === "user" && Array.isArray(obj.message?.content)) {
    for (const b of obj.message.content) {
      if (b.type !== "tool_result") continue;
      const c = typeof b.content === "string"
        ? b.content
        : Array.isArray(b.content)
          ? b.content.map((x) => x?.text ?? "").join(" ")
          : "";
      out.push(`← ${b.is_error ? "error: " : ""}${clip(c.replace(/\s+/g, " "), 300)}`);
    }
  } else if (obj.type === "result") {
    const bits = [];
    if (obj.duration_ms != null) bits.push(`${(obj.duration_ms / 1000).toFixed(1)}s`);
    if (obj.num_turns != null) bits.push(`${obj.num_turns} turns`);
    if (obj.total_cost_usd != null) bits.push(`$${Number(obj.total_cost_usd).toFixed(4)}`);
    out.push(`— result${bits.length ? ` (${bits.join(", ")})` : ""}${obj.is_error ? " ERROR" : ""}`);
  }
  return out.length ? out.join("\n") + "\n" : null;
}

const shq = (s) => "'" + String(s).replace(/'/g, `'\\''`) + "'";

export function buildCommandScript({
  logPath,
  cwd,
  heartbeatPath = logPath.replace(/\.log$/, ".alive"),
  startOffset = 0,
  nodeBin = process.execPath,
  tailScript = fileURLToPath(new URL("./tail-turn.mjs", import.meta.url)),
}) {
  const offset = Number.isFinite(startOffset) && startOffset > 0 ? Math.floor(startOffset) : 0;
  return `#!/bin/zsh\ncd ${shq(cwd)}\nexec ${shq(nodeBin)} ${shq(tailScript)} ${shq(logPath)} ${shq(heartbeatPath)} ${offset}\n`;
}

function defaultOpener(commandPath) {
  try {
    const child = spawn("open", ["-a", "Terminal", commandPath], { detached: true, stdio: "ignore" });
    child.on("error", () => {});
    child.unref();
  } catch {}
}

// Open a Terminal window on the Mac tailing the session's stable turn log.
// The tail stays alive across turns; callers check isTurnWindowAlive first so
// later prompts continue in this same window instead of opening a new one.
export function openTurnWindow({ logPath, cwd, opener = defaultOpener, ...rest }) {
  const commandPath = logPath.replace(/\.log$/, ".command");
  mkdirSync(dirname(commandPath), { recursive: true, mode: 0o700 });
  writeFileSync(commandPath, buildCommandScript({ logPath, cwd, ...rest }), { mode: 0o700 });
  chmodSync(commandPath, 0o700);
  opener(commandPath);
  return commandPath;
}
