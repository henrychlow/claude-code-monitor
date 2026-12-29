import { test } from "node:test";
import assert from "node:assert/strict";
import { createServer } from "node:http";
import { execFile } from "node:child_process";
import { mkdtempSync, writeFileSync, readFileSync, existsSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const HOOKS = new URL("../hooks/", import.meta.url).pathname;
const INSTALLER = new URL("../install-hooks.mjs", import.meta.url).pathname;
const TOKEN = "hook-token-123";

function stateDirWithToken(token = TOKEN) {
  const dir = mkdtempSync(join(tmpdir(), "co-hook-state-"));
  writeFileSync(join(dir, "token"), token + "\n", { mode: 0o600 });
  return dir;
}

function runScript(file, { stdin = "{}", env = {} } = {}) {
  return new Promise((resolve) => {
    const start = Date.now();
    const child = execFile(process.execPath, [file], { env: { ...process.env, ...env }, timeout: 5000 }, (err, stdout) => {
      resolve({ stdout, code: err ? err.code : 0, ms: Date.now() - start });
    });
    child.stdin.end(stdin);
  });
}

function listen(handler) {
  return new Promise((resolve) => {
    const s = createServer(handler);
    s.listen(0, "127.0.0.1", () => resolve({ s, port: s.address().port }));
  });
}

test("permission hook sends bearer token and prints server allow JSON", async (t) => {
  let got = "";
  let gotAuth = "";
  const stateDir = stateDirWithToken();
  const { s, port } = await listen((req, res) => {
    let b = "";
    req.on("data", (c) => (b += c));
    req.on("end", () => {
      got = b;
      gotAuth = req.headers.authorization || "";
      res.writeHead(200, { "content-type": "application/json" });
      res.end(JSON.stringify({ hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "allow" } } }));
    });
  });
  t.after(() => s.close());
  const stdin = JSON.stringify({ session_id: "s1", tool_name: "Bash", tool_input: { command: "ls" } });
  const r = await runScript(HOOKS + "permission-request.mjs", {
    stdin,
    env: { CLAUDE_PULSE_HOST: "127.0.0.1", CLAUDE_PULSE_PORT: String(port), CLAUDE_PULSE_STATE_DIR: stateDir },
  });
  assert.equal(r.code, 0);
  assert.deepEqual(JSON.parse(r.stdout), { hookSpecificOutput: { hookEventName: "PermissionRequest", decision: { behavior: "allow" } } });
  assert.equal(got, stdin);
  assert.equal(gotAuth, `Bearer ${TOKEN}`);
  assert.ok(!r.stdout.includes(TOKEN));
  s.close();
});

test("hook exits 0 silently when server is down", async () => {
  const stateDir = stateDirWithToken();
  const { s, port } = await listen(() => {});
  await new Promise((r) => s.close(r));
  const r = await runScript(HOOKS + "question.mjs", {
    env: { CLAUDE_PULSE_HOST: "127.0.0.1", CLAUDE_PULSE_PORT: String(port), CLAUDE_PULSE_STATE_DIR: stateDir },
  });
  assert.equal(r.code, 0);
  assert.equal(r.stdout, "");
  assert.ok(r.ms < 2000, `took ${r.ms}ms`);
});

test("hook exits 0 silently when server dies mid-wait", async (t) => {
  const stateDir = stateDirWithToken();
  const { s, port } = await listen((req) => {
    req.resume();
    setTimeout(() => req.socket.destroy(), 50);
  });
  t.after(() => s.close());
  const r = await runScript(HOOKS + "permission-request.mjs", {
    env: { CLAUDE_PULSE_HOST: "127.0.0.1", CLAUDE_PULSE_PORT: String(port), CLAUDE_PULSE_STATE_DIR: stateDir },
  });
  assert.equal(r.code, 0);
  assert.equal(r.stdout, "");
});

test("installer is idempotent, preserves unrelated hooks, uninstall restores", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-settings-"));
  const file = join(dir, "settings.json");
  const original = {
    model: "x",
    hooks: {
      PostToolUse: [{ matcher: "Bash", hooks: [{ type: "command", command: "/bin/echo hi" }] }],
      Stop: [{ hooks: [{ type: "command", command: "/bin/echo other" }] }],
    },
  };
  writeFileSync(file, JSON.stringify(original, null, 2));
  const run = (mode) =>
    new Promise((resolve, reject) =>
      execFile(process.execPath, [INSTALLER, mode, "--settings", file], (err, stdout, stderr) => (err ? reject(new Error(stderr)) : resolve(stdout))),
    );
  await run("install");
  await run("install");
  const installed = JSON.parse(readFileSync(file, "utf8"));
  assert.equal(installed.model, "x");
  assert.equal(installed.hooks.PostToolUse.length, 1);
  assert.equal(installed.hooks.PermissionRequest.length, 1);
  assert.equal(installed.hooks.PermissionRequest[0].hooks[0].timeout, 300);
  assert.equal(installed.hooks.PreToolUse.length, 1);
  assert.equal(installed.hooks.PreToolUse[0].matcher, "AskUserQuestion");
  assert.ok(installed.hooks.PreToolUse[0].hooks[0].command.includes("claude-pulse/server/hooks/question.mjs"));
  assert.equal(installed.hooks.Stop.length, 2); // unrelated + ours
  assert.ok(existsSync(file + ".bak-claude-pulse"));
  const installCount = JSON.stringify(installed).split("claude-pulse/server/hooks/").length - 1;
  assert.equal(installCount, 3);
  await run("uninstall");
  assert.deepEqual(JSON.parse(readFileSync(file, "utf8")), original);
});

test("installer replaces legacy hook paths without duplicates", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-settings-legacy-"));
  const file = join(dir, "settings.json");
  writeFileSync(file, JSON.stringify({
    hooks: {
      PermissionRequest: [{ hooks: [{ type: "command", command: "/old/place/server/hooks/permission-request.mjs", timeout: 300 }] }],
      Stop: [{ hooks: [{ type: "command", command: "/old/place/server/hooks/stop.mjs", timeout: 5 }] }],
    },
  }));
  await new Promise((resolve, reject) =>
    execFile(process.execPath, [INSTALLER, "install", "--settings", file], (err, stdout, stderr) => (err ? reject(new Error(stderr)) : resolve(stdout))),
  );
  const installed = JSON.parse(readFileSync(file, "utf8"));
  assert.equal(installed.hooks.PermissionRequest.length, 1);
  assert.ok(!installed.hooks.PermissionRequest[0].hooks[0].command.includes("/old/place/"));
  assert.equal(installed.hooks.Stop.length, 1);
  assert.ok(!installed.hooks.Stop[0].hooks[0].command.includes("/old/place/"));
});

test("installer creates settings file when it does not exist", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-noset-"));
  const file = join(dir, "settings.json");
  await new Promise((resolve, reject) =>
    execFile(process.execPath, [INSTALLER, "install", "--settings", file], (err, stdout, stderr) => (err ? reject(new Error(stderr)) : resolve(stdout))),
  );
  const s = JSON.parse(readFileSync(file, "utf8"));
  assert.equal(s.hooks.PermissionRequest.length, 1);
});
