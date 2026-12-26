import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const HOOKS_DIR = fileURLToPath(new URL("./hooks/", import.meta.url));
const NODE_BIN = process.env.CLAUDE_OFFICE_NODE_BIN || "/Users/dev/.nvm/versions/node/v26.15.1/bin/node";
const MARKER = "claude-code-monitor/server/hooks/";

function ourHooks() {
  const cmd = (f) => `${NODE_BIN} ${join(HOOKS_DIR, f)}`;
  return {
    PermissionRequest: { hooks: [{ type: "command", command: cmd("permission-request.mjs"), timeout: 300 }] },
    PreToolUse: { matcher: "AskUserQuestion", hooks: [{ type: "command", command: cmd("question.mjs"), timeout: 300 }] },
    Stop: { hooks: [{ type: "command", command: cmd("stop.mjs"), timeout: 5 }] },
  };
}

function stripOurs(groups) {
  const out = [];
  for (const g of groups ?? []) {
    const kept = (g.hooks ?? []).filter((h) => !(h.command ?? "").includes(MARKER));
    if (kept.length) out.push({ ...g, hooks: kept });
  }
  return out;
}

const args = process.argv.slice(2);
const mode = args[0];
const si = args.indexOf("--settings");
const file = si >= 0 ? args[si + 1] : join(homedir(), ".claude", "settings.json");
if (mode !== "install" && mode !== "uninstall") {
  console.error("usage: install-hooks.mjs install|uninstall [--settings <path>]");
  process.exit(2);
}

mkdirSync(dirname(file), { recursive: true });
const before = existsSync(file) ? readFileSync(file, "utf8") : "{}";
const settings = JSON.parse(before);
settings.hooks ??= {};

if (mode === "install") {
  const backup = file + ".bak-claude-office";
  if (existsSync(file) && !existsSync(backup)) copyFileSync(file, backup);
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

writeFileSync(file, JSON.stringify(settings, null, 2) + "\n");
console.log(`${mode}ed Claude Office hooks in ${file}`);
