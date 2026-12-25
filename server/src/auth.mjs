import { randomBytes, timingSafeEqual } from "node:crypto";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

export async function loadOrCreateToken(stateDir) {
  const file = join(stateDir, "token");
  mkdirSync(stateDir, { recursive: true });
  try {
    writeFileSync(file, randomBytes(32).toString("hex"), { mode: 0o600, flag: "wx" });
  } catch (e) {
    if (e.code !== "EEXIST") throw e;
  }
  return readFileSync(file, "utf8").trim();
}

function safeEq(a, b) {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

export function isAuthorized(req, token) {
  if (!token) return false;
  const h = req.headers ?? {};
  const auth = h.authorization;
  if (typeof auth === "string" && auth.startsWith("Bearer ") && safeEq(auth.slice(7), token)) return true;
  const cookie = h.cookie;
  if (typeof cookie === "string") {
    for (const part of cookie.split(";")) {
      const [k, ...rest] = part.trim().split("=");
      if (k === "token" && safeEq(rest.join("="), token)) return true;
    }
  }
  return false;
}

export function isLocalRequest(req, hostIp) {
  const addr = (req.socket?.remoteAddress ?? "").replace(/^::ffff:/, "");
  return addr === "127.0.0.1" || addr === "::1" || (hostIp && addr === hostIp);
}

export function startupTokenMessage({ fresh, token, stateDir, isTTY }) {
  if (!fresh) return "";
  return isTTY
    ? `Claude Office token (paste into app Settings): ${token}`
    : `Claude Office token created at ${stateDir}/token (read it to paste into app Settings)`;
}
