import { execFile } from "node:child_process";
import { existsSync, readdirSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { isValidSessionId } from "./ids.mjs";

export const CLAUDE_BIN = process.env.CLAUDE_PULSE_CLAUDE_BIN || join(homedir(), ".local", "bin", "claude");

const defaultRun = (bin, args, opts) =>
  new Promise((resolve, reject) => {
    execFile(bin, args, { timeout: 5000, maxBuffer: 4 * 1024 * 1024, ...opts }, (err, stdout) =>
      err ? reject(err) : resolve(stdout),
    );
  });

export async function listAgents({ run = defaultRun, claudeBin = CLAUDE_BIN } = {}) {
  try {
    const list = JSON.parse(await run(claudeBin, ["agents", "--json"], { timeout: 5000 }));
    if (!Array.isArray(list)) return null;
    const out = [];
    for (const a of list) {
      if (!a || typeof a !== "object" || Array.isArray(a) || !isValidSessionId(a.sessionId)) continue;
      out.push({
        sessionId: a.sessionId,
        pid: a.pid,
        cwd: typeof a.cwd === "string" ? a.cwd : undefined,
        status: typeof a.status === "string" ? a.status : "idle",
        waitingFor: typeof a.waitingFor === "string" ? a.waitingFor : null,
        kind: typeof a.kind === "string" ? a.kind : undefined,
        name: typeof a.name === "string" ? a.name : undefined,
        startedAt: typeof a.startedAt === "number" && Number.isFinite(a.startedAt) ? a.startedAt : undefined,
      });
    }
    return out;
  } catch {
    return null;
  }
}

export async function findTranscript(sessionId, projectsDir = join(homedir(), ".claude", "projects")) {
  if (!isValidSessionId(sessionId)) return null;
  let dirs = [];
  try {
    dirs = readdirSync(projectsDir);
  } catch {
    return null;
  }
  for (const d of dirs) {
    const p = join(projectsDir, d, `${sessionId}.jsonl`);
    if (existsSync(p)) return p;
  }
  return null;
}
