import { test } from "node:test";
import assert from "node:assert/strict";
import { createServer } from "node:http";
import { execFile } from "node:child_process";
import { mkdtempSync, writeFileSync, readFileSync, existsSync, readdirSync, statSync, chmodSync } from "node:fs";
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
    child.stdin.on("error", () => {});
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

test("hook validates state host/port and fails closed on poisoned values", async (t) => {
  let hits = 0;
  const { s, port } = await listen((req, res) => {
    hits++;
    req.resume();
    res.writeHead(200, { "content-type": "application/json" });
    res.end("{}");
  });
  t.after(() => s.close());
  const stateDir = stateDirWithToken();
  const env = {
    CLAUDE_PULSE_HOST: "",
    CLAUDE_PULSE_PORT: "",
    CLAUDE_PULSE_STATE_DIR: stateDir,
  };
  writeFileSync(join(stateDir, "host"), "evil.example");
  writeFileSync(join(stateDir, "port"), String(port));
  let r = await runScript(HOOKS + "permission-request.mjs", { stdin: JSON.stringify({ session_id: "s1" }), env });
  assert.equal(r.stdout, "");
  assert.equal(hits, 0);

  writeFileSync(join(stateDir, "host"), "127.0.0.1");
  writeFileSync(join(stateDir, "port"), "99999");
  r = await runScript(HOOKS + "permission-request.mjs", { stdin: JSON.stringify({ session_id: "s1" }), env });
  assert.equal(r.stdout, "");
  assert.equal(hits, 0);

  writeFileSync(join(stateDir, "host"), "127.0.0.1");
  writeFileSync(join(stateDir, "port"), String(port));
  r = await runScript(HOOKS + "permission-request.mjs", { stdin: JSON.stringify({ session_id: "s1" }), env });
  assert.equal(r.stdout, "{}");
  assert.equal(hits, 1);
});

test("hook does not follow redirects and turns server errors into explicit denies", async (t) => {
  let redirectedHits = 0;
  const target = await listen((req, res) => {
    redirectedHits++;
    req.resume();
    res.writeHead(200);
    res.end("{}");
  });
  t.after(() => target.s.close());
  const stateDir = stateDirWithToken();
  const redirector = await listen((req, res) => {
    req.resume();
    res.writeHead(302, { location: `http://127.0.0.1:${target.port}/hook/permission-request` });
    res.end();
  });
  t.after(() => redirector.s.close());
  const baseEnv = {
    CLAUDE_PULSE_HOST: "127.0.0.1",
    CLAUDE_PULSE_PORT: String(redirector.port),
    CLAUDE_PULSE_STATE_DIR: stateDir,
  };
  let r = await runScript(HOOKS + "permission-request.mjs", { env: baseEnv, stdin: "{}" });
  assert.equal(r.stdout, "");
  assert.equal(redirectedHits, 0);

  const failing = await listen((req, res) => {
    req.resume();
    res.writeHead(500, { "content-type": "application/json" });
    res.end('{"error":"boom"}');
  });
  t.after(() => failing.s.close());
  const failEnv = { ...baseEnv, CLAUDE_PULSE_PORT: String(failing.port) };
  r = await runScript(HOOKS + "permission-request.mjs", { env: failEnv, stdin: "{}" });
  const permOut = JSON.parse(r.stdout);
  assert.equal(permOut.hookSpecificOutput.decision.behavior, "deny");
  r = await runScript(HOOKS + "question.mjs", { env: failEnv, stdin: "{}" });
  const qOut = JSON.parse(r.stdout);
  assert.equal(qOut.hookSpecificOutput.permissionDecision, "deny");
  r = await runScript(HOOKS + "stop.mjs", { env: failEnv, stdin: "{}" });
  assert.equal(r.stdout, "");

  const noContent = await listen((req, res) => {
    req.resume();
    res.writeHead(204);
    res.end();
  });
  t.after(() => noContent.s.close());
  r = await runScript(HOOKS + "permission-request.mjs", {
    env: { ...baseEnv, CLAUDE_PULSE_PORT: String(noContent.port) },
    stdin: "{}",
  });
  assert.equal(r.stdout, "");
});

test("hook enforces stdin cap and bounded response reads", async (t) => {
  let hits = 0;
  let responseBody = "{}";
  const { s, port } = await listen((req, res) => {
    hits++;
    req.resume();
    res.writeHead(200, { "content-type": "application/json" });
    res.end(responseBody);
  });
  t.after(() => s.close());
  const stateDir = stateDirWithToken();
  const env = { CLAUDE_PULSE_HOST: "127.0.0.1", CLAUDE_PULSE_PORT: String(port), CLAUDE_PULSE_STATE_DIR: stateDir };
  const huge = JSON.stringify({ pad: "x".repeat(1024 * 1024 + 100) });
  const r1 = await runScript(HOOKS + "permission-request.mjs", { env, stdin: huge });
  assert.equal(r1.stdout, "");
  assert.equal(hits, 0);
  responseBody = JSON.stringify({ pad: "x".repeat(100 * 1024) });
  const r2 = await runScript(HOOKS + "permission-request.mjs", { env, stdin: "{}" });
  assert.equal(r2.stdout, "");
  assert.equal(hits, 1);
});

test("installer quotes paths, writes atomically, preserves mode and refreshes backup", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-settings-atomic-"));
  const file = join(dir, "settings.json");
  const original = JSON.stringify({ model: "x" }, null, 2);
  writeFileSync(file, original);
  chmodSync(file, 0o640);
  const nodeBin = "/tmp/node with space/node's";
  const run = (args) =>
    new Promise((resolve, reject) =>
      execFile(
        process.execPath,
        [INSTALLER, ...args],
        { env: { ...process.env, CLAUDE_PULSE_NODE_BIN: nodeBin } },
        (err, stdout, stderr) => (err ? reject(Object.assign(err, { stderr })) : resolve(stdout)),
      ),
    );
  await run(["install", "--settings", file]);
  const installed = JSON.parse(readFileSync(file, "utf8"));
  assert.equal(statSync(file).mode & 0o777, 0o640);
  assert.equal(readdirSync(dir).some((n) => n.endsWith(".tmp")), false);
  assert.equal(readFileSync(file + ".bak-claude-pulse", "utf8"), original);
  const cmd = installed.hooks.PermissionRequest[0].hooks[0].command;
  assert.ok(cmd.includes("'/tmp/node with space/node'\\''s'"), cmd);
  assert.equal(readdirSync(dir).some((n) => n.includes(".tmp")), false);

  const modified = { ...installed, extra: true };
  writeFileSync(file, JSON.stringify(modified, null, 2));
  await run(["install", "--settings", file]);
  assert.match(readFileSync(file + ".bak-claude-pulse", "utf8"), /"extra": true/);
});

test("installer handles malformed settings/non-array hooks and --settings without value", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-settings-malformed-"));
  const bad = join(dir, "bad.json");
  writeFileSync(bad, "{not json");
  const run = (args) =>
    new Promise((resolve) =>
      execFile(process.execPath, [INSTALLER, ...args], (err, stdout, stderr) =>
        resolve({ code: err ? err.code : 0, stdout, stderr }),
      ),
    );
  let r = await run(["install", "--settings", bad]);
  assert.notEqual(r.code, 0);
  assert.equal(readFileSync(bad, "utf8"), "{not json");

  const weird = join(dir, "weird.json");
  writeFileSync(
    weird,
    JSON.stringify({
      model: "x",
      hooks: {
        Stop: "oops",
        PreToolUse: [null, { hooks: "bad" }, { hooks: [null, { type: "command", command: "/bin/echo keep" }] }],
      },
    }),
  );
  r = await run(["install", "--settings", weird]);
  assert.equal(r.code, 0, r.stderr);
  const settings = JSON.parse(readFileSync(weird, "utf8"));
  assert.equal(settings.model, "x");
  assert.equal(settings.hooks.Stop.length, 1);
  assert.ok(settings.hooks.Stop[0].hooks[0].command.includes("stop.mjs"));
  assert.equal(settings.hooks.PreToolUse.length, 2);
  assert.ok(settings.hooks.PreToolUse[0].hooks.some((h) => h.command === "/bin/echo keep"));

  r = await run(["install", "--settings"]);
  assert.notEqual(r.code, 0);
  assert.match(r.stderr, /requires a path/);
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
