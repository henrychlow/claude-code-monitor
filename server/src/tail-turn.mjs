#!/usr/bin/env node
import { closeSync, openSync, readSync, statSync } from "node:fs";
import { DONE_MARKER } from "./turnlog.mjs";

const logPath = process.argv[2];
const doneMarker = process.argv[3] || DONE_MARKER;
let offset = 0;
let scanTail = "";

function tick() {
  let fd;
  try {
    const st = statSync(logPath);
    if (st.size < offset) {
      offset = 0; // truncated/replaced log: re-read from the start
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
        const text = scanTail + chunk.toString("utf8");
        if (text.includes(doneMarker)) {
          closeSync(fd);
          fd = undefined;
          offset = pos;
          process.exit(0);
        }
        scanTail = text.slice(-(doneMarker.length + 4));
      }
      offset = pos;
    }
  } catch {
  } finally {
    if (fd !== undefined) {
      try {
        closeSync(fd);
      } catch {}
    }
  }
}
tick();
setInterval(tick, 200);
