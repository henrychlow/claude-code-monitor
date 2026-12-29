import { readFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const stateDir = process.env.CLAUDE_PULSE_STATE_DIR || join(homedir(), ".claude-pulse");

function stateValue(name, fallback) {
  try {
    return readFileSync(join(stateDir, name), "utf8").trim() || fallback;
  } catch {
    return fallback;
  }
}

export async function postHook(
  pathname,
  {
    host = process.env.CLAUDE_PULSE_HOST || stateValue("host", "127.0.0.1"),
    port = process.env.CLAUDE_PULSE_PORT || stateValue("port", "8765"),
    timeoutMs = 290_000,
  } = {},
) {
  try {
    const body = await new Promise((resolve) => {
      let d = "";
      process.stdin.setEncoding("utf8");
      process.stdin.on("data", (c) => (d += c));
      process.stdin.on("end", () => resolve(d));
      process.stdin.on("error", () => resolve(d));
    });
    const token = stateValue("token", "");
    const headers = { "content-type": "application/json" };
    if (token) headers.authorization = `Bearer ${token}`;
    const res = await fetch(`http://${host}:${port}${pathname}`, {
      method: "POST",
      headers,
      body,
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (res.status === 200) {
      const text = await res.text();
      if (text) process.stdout.write(text);
    }
  } catch {
    // server down/unreachable: print nothing so Claude falls back to its normal flow
  }
}
