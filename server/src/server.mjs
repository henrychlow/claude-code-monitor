import { chmodSync, existsSync, mkdirSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { execFileSync, spawn } from "node:child_process";
import { loadOrCreateToken, startupTokenMessage } from "./auth.mjs";
import { listAgents } from "./agents.mjs";
import { ActionStore } from "./actions.mjs";
import { PromptQueue } from "./queue.mjs";
import { Registry } from "./registry.mjs";
import { spawnResume, isPhoneTurn, phoneTurnIds, killPhoneTurns } from "./resume.mjs";
import { createServer } from "./http.mjs";

function resolveHost() {
  const explicit = process.env.CLAUDE_PULSE_HOST?.trim();
  if (explicit) return explicit;
  for (const bin of ["tailscale", "/Applications/Tailscale.app/Contents/MacOS/Tailscale"]) {
    try {
      const ip = execFileSync(bin, ["ip", "-4"], { encoding: "utf8" }).trim().split("\n")[0].trim();
      if (/^(\d{1,3}\.){3}\d{1,3}$/.test(ip)) return ip;
    } catch {}
  }
  return "127.0.0.1";
}
const HOST = resolveHost();
if (!HOST || HOST === "0.0.0.0" || HOST === "::" || HOST === "[::]" || HOST === "*") {
  console.error(`Refusing unsafe bind host: ${HOST || "(empty)"}`);
  process.exit(1);
}
const PORT = Number(process.env.CLAUDE_PULSE_PORT || 8765);
if (!Number.isInteger(PORT) || PORT < 1 || PORT > 65535) {
  console.error(`Invalid CLAUDE_PULSE_PORT: ${process.env.CLAUDE_PULSE_PORT}`);
  process.exit(1);
}
const STATE_DIR = process.env.CLAUDE_PULSE_STATE_DIR || join(homedir(), ".claude-pulse");
const PROJECTS_DIR = process.env.CLAUDE_PULSE_PROJECTS_DIR || join(homedir(), ".claude", "projects");

const fresh = !existsSync(join(STATE_DIR, "token"));
const token = await loadOrCreateToken(STATE_DIR);
const startupMsg = startupTokenMessage({ fresh, token, stateDir: STATE_DIR, isTTY: !!process.stdout.isTTY });
if (startupMsg) console.log(startupMsg);

function writeStateFiles() {
  try {
    mkdirSync(STATE_DIR, { recursive: true, mode: 0o700 });
    chmodSync(STATE_DIR, 0o700);
    for (const [name, value] of [["host", HOST], ["port", String(PORT)]]) {
      const file = join(STATE_DIR, name);
      writeFileSync(file, value, { mode: 0o600 });
      chmodSync(file, 0o600);
    }
  } catch {}
}

const actions = new ActionStore({ waitMs: 280_000 });
const queue = new PromptQueue({ file: join(STATE_DIR, "queues.json") });
const registry = new Registry({
  projectsDir: PROJECTS_DIR,
  agents: () => listAgents(),
  actions,
  queue,
  isPhoneTurn,
  phoneTurnIds,
});
let stopping = false;
const server = createServer({
  token,
  hostIp: HOST,
  registry,
  actions,
  queue,
  spawnResume,
  isPhoneTurn,
  isShuttingDown: () => stopping,
});

let caff = null;
function updateCaffeinate() {
  const need = !stopping && (registry.activeCount() > 0 || actions.list().length > 0);
  if (need && !caff) {
    try {
      const child = spawn("caffeinate", ["-i"], { stdio: "ignore" });
      caff = child;
      child.on("error", () => {
        if (caff === child) caff = null;
      });
      child.on("exit", () => {
        if (caff === child) caff = null;
      });
    } catch {
      caff = null;
    }
  } else if (!need && caff) {
    const child = caff;
    caff = null;
    try {
      child.kill();
    } catch {}
  }
}

let refreshing = false;
let tickTimer = null;
async function tick() {
  if (refreshing || stopping) return;
  refreshing = true;
  try {
    await registry.refresh();
    if (registry.agentsFresh) {
      for (const s of (await registry.snapshot()).sessions) if (s.queue.length) server.flush(s.id);
    }
    updateCaffeinate();
    server.notify();
  } catch (e) {
    console.error("tick error:", e.message);
  } finally {
    refreshing = false;
  }
}

server.once("error", (err) => {
  console.error(`Claude Pulse listen error: ${err.message}`);
  process.exit(1);
});
server.listen(PORT, HOST, () => {
  writeStateFiles();
  console.log(`Claude Pulse listening on http://${HOST}:${PORT}`);
  tick();
});
tickTimer = setInterval(tick, 2000);

async function stop() {
  if (stopping) return;
  stopping = true;
  clearInterval(tickTimer);
  for (const action of actions.list()) actions.cancel(action.id);
  await new Promise((resolve) => setImmediate(resolve));
  killPhoneTurns("SIGTERM");
  setTimeout(() => killPhoneTurns("SIGKILL"), 500).unref();
  updateCaffeinate();
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 1000).unref();
}
process.on("SIGTERM", stop);
process.on("SIGINT", stop);
