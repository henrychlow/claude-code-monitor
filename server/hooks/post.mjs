import { readFileSync } from "node:fs";
import { isIP } from "node:net";
import { homedir } from "node:os";
import { join } from "node:path";

const MAX_STDIN_BYTES = 1024 * 1024;
const STDIN_TIMEOUT_MS = 5_000;
const MAX_RESPONSE_BYTES = 64 * 1024;

function readStateValue(stateDir, name, fallback) {
  try {
    return readFileSync(join(stateDir, name), "utf8").trim() || fallback;
  } catch {
    return fallback;
  }
}

function validHost(raw) {
  const host = String(raw ?? "").trim();
  if (!host || host.length > 255) return null;
  if (host === "localhost") return host;
  const family = isIP(host);
  if (family === 4) {
    const [a, b] = host.split(".").map(Number);
    if (a === 127) return host; // loopback
    if (a === 100 && b >= 64 && b <= 127) return host; // Tailscale CGNAT
    return null;
  }
  if (family === 6) {
    const lower = host.toLowerCase();
    if (lower === "::1" || lower === "::ffff:127.0.0.1" || lower.startsWith("fd7a:115c:a1e0:")) return host;
    return null;
  }
  if (host.toLowerCase().endsWith(".ts.net") && /^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?$/i.test(host)) return host;
  return null;
}

function validPort(raw) {
  const text = String(raw ?? "").trim();
  if (!/^\d{1,5}$/.test(text)) return null;
  const port = Number(text);
  return port >= 1 && port <= 65535 ? port : null;
}

function readStdin({ maxBytes = MAX_STDIN_BYTES, timeoutMs = STDIN_TIMEOUT_MS } = {}) {
  return new Promise((resolve, reject) => {
    let settled = false;
    let size = 0;
    const chunks = [];
    const cleanup = () => {
      clearTimeout(timer);
      process.stdin.off("data", onData);
      process.stdin.off("end", onEnd);
      process.stdin.off("error", onError);
    };
    const finish = (err, value) => {
      if (settled) return;
      settled = true;
      cleanup();
      if (err) reject(err);
      else resolve(value);
    };
    const onData = (chunk) => {
      const buf = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk);
      size += buf.length;
      if (size > maxBytes) {
        finish(new Error("stdin too large"));
        try {
          process.stdin.destroy();
        } catch {}
        return;
      }
      chunks.push(buf);
    };
    const onEnd = () => finish(null, Buffer.concat(chunks).toString("utf8"));
    const onError = (err) => finish(err);
    const timer = setTimeout(() => {
      finish(new Error("stdin timeout"));
      try {
        process.stdin.destroy();
      } catch {}
    }, timeoutMs);
    timer.unref?.();
    process.stdin.on("data", onData);
    process.stdin.once("end", onEnd);
    process.stdin.once("error", onError);
  });
}

async function readBoundedText(res, maxBytes) {
  if (!res.body) return "";
  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let total = 0;
  let out = "";
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        try {
          await reader.cancel();
        } catch {}
        return null;
      }
      out += decoder.decode(value, { stream: true });
    }
    return out + decoder.decode();
  } catch {
    return null;
  }
}

function writeStdout(text) {
  return new Promise((resolve) => {
    if (!text) return resolve();
    try {
      process.stdout.write(text, () => resolve());
    } catch {
      resolve();
    }
  });
}

function denyBody(pathname, status) {
  const message = `Claude Pulse server error (HTTP ${status})`;
  if (pathname === "/hook/permission-request") {
    return JSON.stringify({
      hookSpecificOutput: {
        hookEventName: "PermissionRequest",
        decision: { behavior: "deny", message, interrupt: false },
      },
    });
  }
  if (pathname === "/hook/question") {
    return JSON.stringify({
      hookSpecificOutput: {
        hookEventName: "PreToolUse",
        permissionDecision: "deny",
        permissionDecisionReason: message,
      },
    });
  }
  return null;
}

export async function postHook(
  pathname,
  {
    timeoutMs = 290_000,
    stdinTimeoutMs = STDIN_TIMEOUT_MS,
    maxStdinBytes = MAX_STDIN_BYTES,
    maxResponseBytes = MAX_RESPONSE_BYTES,
    stateDir = process.env.CLAUDE_PULSE_STATE_DIR || join(homedir(), ".claude-pulse"),
    host = process.env.CLAUDE_PULSE_HOST || readStateValue(stateDir, "host", "127.0.0.1"),
    port = process.env.CLAUDE_PULSE_PORT || readStateValue(stateDir, "port", "8765"),
  } = {},
) {
  if (typeof pathname !== "string" || !pathname.startsWith("/hook/")) return;
  const valid = validHost(host);
  const validPortNumber = validPort(port);
  if (!valid || validPortNumber === null) return;
  let body;
  try {
    body = await readStdin({ maxBytes: maxStdinBytes, timeoutMs: stdinTimeoutMs });
  } catch {
    return;
  }
  try {
    const token = readStateValue(stateDir, "token", "");
    const headers = { "content-type": "application/json" };
    if (token) headers.authorization = `Bearer ${token}`;
    const hostPart = isIP(valid) === 6 ? `[${valid}]` : valid;
    const res = await fetch(`http://${hostPart}:${validPortNumber}${pathname}`, {
      method: "POST",
      headers,
      body,
      redirect: "error",
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (res.status === 200) {
      const text = await readBoundedText(res, maxResponseBytes);
      if (text) await writeStdout(text);
    } else if (res.status >= 400) {
      try {
        await res.body?.cancel();
      } catch {}
      const deny = denyBody(pathname, res.status);
      if (deny) await writeStdout(deny);
    } else {
      try {
        await res.body?.cancel();
      } catch {}
    }
  } catch {
    // server down/unreachable: print nothing so Claude falls back to its normal flow
  }
}
