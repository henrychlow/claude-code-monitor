import {
  chmodSync,
  copyFileSync,
  existsSync,
  mkdirSync,
  readFileSync,
  renameSync,
  statSync,
  unlinkSync,
  writeFileSync,
} from "node:fs";
import { homedir } from "node:os";
import { basename, dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const HOOKS_DIR = fileURLToPath(new URL("./hooks/", import.meta.url));
const NODE_BIN = process.env.CLAUDE_PULSE_NODE_BIN || process.execPath;
const MARKER = "claude-pulse/server/hooks/";
const OWN_HOOK_PATH_RE = /(?:^|[\/\s'"])server[\/\\]hooks[\/\\](?:permission-request|question|stop)\.mjs(?:$|[\s'"])/;
const shq = (s) => "'" + String(s).replace(/'/g, `'\\''`) + "'";

function ourHooks() {
  const cmd = (f) => `${shq(NODE_BIN)} ${shq(join(HOOKS_DIR, f))}`;
  return {
    PermissionRequest: { hooks: [{ type: "command", command: cmd("permission-request.mjs"), timeout: 300 }] },
    PreToolUse: { matcher: "AskUserQuestion", hooks: [{ type: "command", command: cmd("question.mjs"), timeout: 300 }] },
    Stop: { hooks: [{ type: "command", command: cmd("stop.mjs"), timeout: 5 }] },
  };
}

function isOwnHook(command) {
  const cmd = String(command ?? "");
  return cmd.includes(MARKER) || OWN_HOOK_PATH_RE.test(cmd);
}

function stripOurs(groups) {
  if (!Array.isArray(groups)) return [];
  const out = [];
  for (const g of groups) {
    if (!g || typeof g !== "object" || Array.isArray(g) || !Array.isArray(g.hooks)) continue;
    const kept = g.hooks.filter((h) => h && typeof h === "object" && !Array.isArray(h) && !isOwnHook(h.command));
    if (kept.length) out.push({ ...g, hooks: kept });
  }
  return out;
}

const args = process.argv.slice(2);
const mode = args[0];
const si = args.indexOf("--settings");
if (si >= 0 && (!args[si + 1] || args[si + 1].startsWith("--"))) {
  console.error("--settings requires a path");
  process.exit(2);
}
if (mode !== "install" && mode !== "uninstall") {
  console.error("usage: install-hooks.mjs install|uninstall [--settings <path>]");
  process.exit(2);
}
const file = si >= 0 ? args[si + 1] : join(homedir(), ".claude", "settings.json");

mkdirSync(dirname(file), { recursive: true });
let settings = {};
const existed = existsSync(file);
if (existed) {
  const before = readFileSync(file, "utf8");
  try {
    settings = JSON.parse(before);
  } catch (e) {
    console.error(`Invalid JSON in ${file}: ${e.message}`);
    process.exit(1);
  }
  if (!settings || typeof settings !== "object" || Array.isArray(settings)) {
    console.error(`Settings file must contain a JSON object: ${file}`);
    process.exit(1);
  }
}
if (settings.hooks === null || typeof settings.hooks !== "object" || Array.isArray(settings.hooks)) {
  settings.hooks = {};
}
settings.hooks ??= {};

if (mode === "install") {
  const backup = file + ".bak-claude-pulse";
  if (existed) {
    try {
      copyFileSync(file, backup);
      chmodSync(backup, statSync(file).mode & 0o777);
    } catch (e) {
      console.error(`Could not back up ${file}: ${e.message}`);
      process.exit(1);
    }
  }
  for (const [event, entry] of Object.entries(ourHooks())) {
    settings.hooks[event] = [...stripOurs(settings.hooks[event]), entry];
  }
} else {
  for (const event of Object.keys(settings.hooks)) {
    settings.hooks[event] = stripOurs(settings.hooks[event]);
    if (settings.hooks[event].length === 0) delete settings.hooks[event];
  }
  if (Object.keys(settings.hooks).length === 0) delete settings.hooks;
}

const json = JSON.stringify(settings, null, 2) + "\n";
let modeBits = 0o600;
try {
  if (existed) modeBits = statSync(file).mode & 0o777;
} catch {}
const tmp = join(dirname(file), `.${basename(file)}.${process.pid}.${Date.now()}.tmp`);
try {
  writeFileSync(tmp, json, { mode: modeBits });
  chmodSync(tmp, modeBits);
  renameSync(tmp, file);
} catch (e) {
  try {
    unlinkSync(tmp);
  } catch {}
  console.error(`Could not write ${file}: ${e.message}`);
  process.exit(1);
}
console.log(`${mode}ed Claude Pulse hooks in ${file}`);
