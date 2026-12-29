import { chmodSync, lstatSync, mkdirSync, readdirSync, unlinkSync, writeFileSync } from "node:fs";
import { spawn } from "node:child_process";
import { randomUUID } from "node:crypto";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

export const DONE_MARKER = "--- turn complete ---";
export const makeDoneMarker = (token = randomUUID()) => `${DONE_MARKER} ${token}`;

const TURN_FILE_RE = /^[A-Za-z0-9][A-Za-z0-9._-]*-\d+\.(?:log|command)$/;

/** Delete only our own old turn logs/command files; unrelated files in the turns dir are left alone. */
export function pruneTurnFiles(turnsDir, { maxAgeMs = 7 * 24 * 60 * 60_000, now = Date.now() } = {}) {
  const nowMs = typeof now === "function" ? now() : now;
  let removed = 0;
  let names = [];
  try {
    names = readdirSync(turnsDir);
  } catch {
    return 0;
  }
  for (const name of names) {
    if (!TURN_FILE_RE.test(name)) continue;
    const file = join(turnsDir, name);
    try {
      const st = lstatSync(file);
      if (!st.isFile()) continue;
      if (nowMs - st.mtimeMs > maxAgeMs) {
        unlinkSync(file);
        removed++;
      }
    } catch {}
  }
  return removed;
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
  doneMarker = DONE_MARKER,
  nodeBin = process.execPath,
  tailScript = fileURLToPath(new URL("./tail-turn.mjs", import.meta.url)),
}) {
  return `#!/bin/zsh\ncd ${shq(cwd)}\nexec ${shq(nodeBin)} ${shq(tailScript)} ${shq(logPath)} ${shq(doneMarker)}\n`;
}

function defaultOpener(commandPath) {
  try {
    const child = spawn("open", ["-a", "Terminal", commandPath], { detached: true, stdio: "ignore" });
    child.on("error", () => {});
    child.unref();
  } catch {}
}

// Open a Terminal window on the Mac that tails the live turn log until it completes.
export function openTurnWindow({ logPath, cwd, opener = defaultOpener, ...rest }) {
  const commandPath = logPath.replace(/\.log$/, ".command");
  mkdirSync(dirname(commandPath), { recursive: true, mode: 0o700 });
  writeFileSync(commandPath, buildCommandScript({ logPath, cwd, ...rest }), { mode: 0o700 });
  chmodSync(commandPath, 0o700);
  opener(commandPath);
  return commandPath;
}
