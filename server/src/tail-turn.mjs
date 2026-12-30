#!/usr/bin/env node
// Long-lived tail for a session's stable phone-turn log. It stays open across
// turns (the done marker is just a separator in the log) so later phone
// prompts continue in the same Terminal window, and it rewrites a heartbeat
// file every second so the server knows the window is still open and only
// opens a new one after this tail exits (window closed) or goes stale.
import { chmodSync, closeSync, openSync, readFileSync, readSync, statSync, unlinkSync, writeFileSync } from "node:fs";
import { DONE_MARKER } from "./turnlog.mjs";

const logPath = process.argv[2];
// Legacy .command files (v1.2.0 and earlier) pass the per-turn done marker as
// argv[3] and expect the tail to exit when it appears; keep honouring that.
const legacyMarker = process.argv[3]?.startsWith(DONE_MARKER) ? process.argv[3] : null;
const heartbeatPath = legacyMarker ? null : process.argv[3] || logPath?.replace(/\.log$/, ".alive");
let offset = legacyMarker ? 0 : Math.max(0, Number.parseInt(process.argv[4], 10) || 0);
let scanTail = "";
let inode = null;
let missingSince = null;
let heartbeatFailures = 0;

function removeOwnHeartbeat() {
  if (!heartbeatPath) return;
  try {
    if (readFileSync(heartbeatPath, "utf8").startsWith(`${process.pid}\n`)) unlinkSync(heartbeatPath);
  } catch {}
}

function exit(code = 0) {
  removeOwnHeartbeat();
  process.exit(code);
}

function heartbeat() {
  if (!heartbeatPath) return;
  try {
    writeFileSync(heartbeatPath, `${process.pid}\n${Date.now()}\n`, { mode: 0o600 });
    chmodSync(heartbeatPath, 0o600);
    heartbeatFailures = 0;
  } catch {
    // Turns dir deleted under us: don't leak a tail nobody can discover.
    if (++heartbeatFailures > 30) exit(0);
  }
}

function tick() {
  let fd;
  try {
    const st = statSync(logPath);
    missingSince = null;
    if (inode !== null && st.ino !== inode) {
      offset = 0; // log rotated/replaced: read the new file from the start
      scanTail = "";
    }
    inode = st.ino;
    if (st.size < offset) {
      offset = 0; // truncated log: re-read from the start
      scanTail = "";
    }
    if (st.size > offset) {
      fd = openSync(logPath, "r");
      const buf = Buffer.allocUnsafe(64 * 1024);
      let pos = offset;
      while (pos < st.size) {
        const n = readSync(fd, buf, 0, Math.min(buf.length, st.size - pos), pos);
        if (n <= 0) break;
        pos += n;
        const chunk = buf.subarray(0, n);
        process.stdout.write(chunk);
        if (legacyMarker) {
          const text = scanTail + chunk.toString("utf8");
          if (text.includes(legacyMarker)) {
            closeSync(fd);
            fd = undefined;
            offset = pos;
            exit(0);
          }
          scanTail = text.slice(-(legacyMarker.length + 4));
        }
      }
      offset = pos;
    }
  } catch {
    // Log deleted (pruned after long inactivity): exit instead of leaking.
    if (missingSince === null) missingSince = Date.now();
    else if (Date.now() - missingSince > 60_000) exit(0);
  } finally {
    if (fd !== undefined) {
      try {
        closeSync(fd);
      } catch {}
    }
  }
}

for (const signal of ["SIGHUP", "SIGTERM", "SIGINT"]) {
  process.on(signal, () => exit(0));
}
process.stdout.on("error", () => exit(0)); // window closed under us

heartbeat();
tick();
setInterval(heartbeat, 1000);
setInterval(tick, 200);
