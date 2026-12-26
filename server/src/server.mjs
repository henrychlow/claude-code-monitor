import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { execFileSync, spawn } from "node:child_process";
import { loadOrCreateToken, startupTokenMessage } from "./auth.mjs";
import { listAgents } from "./agents.mjs";
import { ActionStore } from "./actions.mjs";
import { PromptQueue } from "./queue.mjs";
import { Registry } from "./registry.mjs";
import { spawnResume, isPhoneTurn } from "./resume.mjs";
import { createServer } from "./http.mjs";

function resolveHost() {
  if (process.env.CLAUDE_OFFICE_HOST) return process.env.CLAUDE_OFFICE_HOST;
  for (const bin of ["tailscale", "/Applications/Tailscale.app/Contents/MacOS/Tailscale"]) {
    try {
      const ip = execFileSync(bin, ["ip", "-4"], { encoding: "utf8" }).trim().split("\n")[0].trim();
      if (/^(\d{1,3}\.){3}\d{1,3}$/.test(ip)) return ip;
    } catch {}
  }
  return "127.0.0.1";
}
const HOST = resolveHost();
const PORT = Number(process.env.CLAUDE_OFFICE_PORT || 8765);
const STATE_DIR = process.env.CLAUDE_OFFICE_STATE_DIR || join(homedir(), ".claude-office");
const PROJECTS_DIR = process.env.CLAUDE_OFFICE_PROJECTS_DIR || join(homedir(), ".claude", "projects");

const fresh = !existsSync(join(STATE_DIR, "token"));
const token = await loadOrCreateToken(STATE_DIR);
const startupMsg = startupTokenMessage({ fresh, token, stateDir: STATE_DIR, isTTY: !!process.stdout.isTTY });
if (startupMsg) console.log(startupMsg);
try {
  mkdirSync(STATE_DIR, { recursive: true });
  writeFileSync(join(STATE_DIR, "host"), HOST);
  writeFileSync(join(STATE_DIR, "port"), String(PORT));
} catch {}

const actions = new ActionStore({ waitMs: 280_000 });
const queue = new PromptQueue({ file: join(STATE_DIR, "queues.json") });
const registry = new Registry({ projectsDir: PROJECTS_DIR, agents: () => listAgents(), actions, queue, isPhoneTurn });
const server = createServer({ token, hostIp: HOST, registry, actions, queue, spawnResume, isPhoneTurn });

let caff = null;
function updateCaffeinate() {
  const need = registry.activeCount() > 0 || actions.list().length > 0;
  if (need && !caff) {
    caff = spawn("caffeinate", ["-i"], { stdio: "ignore" });
    caff.on("exit", () => (caff = null));
  } else if (!need && caff) {
    caff.kill();
    caff = null;
  }
}

let refreshing = false;
async function tick() {
  if (refreshing) return;
  refreshing = true;
  try {
    await registry.refresh();
    for (const s of (await registry.snapshot()).sessions) if (s.queue.length) server.flush(s.id);
    updateCaffeinate();
    server.notify();
  } catch (e) {
    console.error("tick error:", e.message);
  } finally {
    refreshing = false;
  }
}

server.listen(PORT, HOST, () => {
  console.log(`Claude Office listening on http://${HOST}:${PORT}`);
  tick();
});
setInterval(tick, 2000);

function stop() {
  if (caff) caff.kill();
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 1000).unref();
}
process.on("SIGTERM", stop);
process.on("SIGINT", stop);
