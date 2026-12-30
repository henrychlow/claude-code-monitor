import { randomBytes, timingSafeEqual } from "node:crypto";
import { chmodSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { isIP } from "node:net";
import { networkInterfaces } from "node:os";
import { join } from "node:path";

export async function loadOrCreateToken(stateDir) {
  const file = join(stateDir, "token");
  mkdirSync(stateDir, { recursive: true, mode: 0o700 });
  chmodSync(stateDir, 0o700);
  try {
    writeFileSync(file, randomBytes(32).toString("hex"), { mode: 0o600, flag: "wx" });
  } catch (e) {
    if (e.code !== "EEXIST") throw e;
  }
  chmodSync(file, 0o600);
  const token = readFileSync(file, "utf8").trim();
  if (!token) throw new Error(`Token file is empty: ${file}`);
  return token;
}

function safeEq(a, b) {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

export function isAuthorized(req, token) {
  if (!token) return false;
  const auth = req.headers?.authorization;
  return typeof auth === "string" && auth.startsWith("Bearer ") && safeEq(auth.slice(7), token);
}

function localInterfaceAddresses() {
  const out = new Set();
  try {
    for (const list of Object.values(networkInterfaces())) {
      for (const info of list ?? []) {
        if (info?.address) out.add(info.address.split("%")[0].toLowerCase());
      }
    }
  } catch {}
  return out;
}

export function isLocalRequest(req, hostIp) {
  const addr = (req.socket?.remoteAddress ?? "").replace(/^::ffff:/, "").toLowerCase();
  const host = typeof hostIp === "string" ? hostIp.toLowerCase() : "";
  if (addr === "127.0.0.1" || addr === "::1" || (host && addr === host)) return true;
  // A hostname bind address (e.g. *.ts.net) arrives with the resolved local interface IP as remoteAddress.
  if (host && isIP(host) === 0) return localInterfaceAddresses().has(addr);
  return false;
}

export function startupTokenMessage({ fresh, token, stateDir, isTTY }) {
  if (!fresh) return "";
  return isTTY
    ? `Claude Pulse token (paste into app Settings): ${token}`
    : `Claude Pulse token created at ${stateDir}/token (read it to paste into app Settings)`;
}
