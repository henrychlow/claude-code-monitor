import { chmodSync, mkdirSync, writeFileSync } from "node:fs";
import { spawn } from "node:child_process";
import { dirname } from "node:path";
import { fileURLToPath } from "node:url";

export const DONE_MARKER = "--- turn complete ---";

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

export function buildCommandScript({ logPath, cwd, nodeBin = process.execPath, tailScript = fileURLToPath(new URL("./tail-turn.mjs", import.meta.url)) }) {
  return `#!/bin/zsh\ncd ${shq(cwd)}\nexec ${shq(nodeBin)} ${shq(tailScript)} ${shq(logPath)}\n`;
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
  writeFileSync(commandPath, buildCommandScript({ logPath, cwd, ...rest }), { mode: 0o600 });
  chmodSync(commandPath, 0o600);
  opener(commandPath);
  return commandPath;
}
