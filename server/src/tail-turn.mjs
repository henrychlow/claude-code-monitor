#!/usr/bin/env node
import { existsSync, readFileSync } from "node:fs";
import { DONE_MARKER } from "./turnlog.mjs";

const logPath = process.argv[2];
let offset = 0;

function tick() {
  try {
    if (existsSync(logPath)) {
      const buf = readFileSync(logPath);
      if (buf.length > offset) {
        process.stdout.write(buf.subarray(offset));
        offset = buf.length;
      }
    }
  } catch {}
  let done = false;
  try {
    done = existsSync(logPath) && readFileSync(logPath, "utf8").includes(DONE_MARKER);
  } catch {}
  if (done) process.exit(0);
}
tick();
setInterval(tick, 200);
