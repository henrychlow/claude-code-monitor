import { test } from "node:test";
import assert from "node:assert/strict";
import { execFile } from "node:child_process";
import { chmodSync, existsSync, mkdirSync, mkdtempSync, readFileSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const INSTALL_SH = new URL("../install.sh", import.meta.url).pathname;

function runInstall(env, args = ["install"]) {
  return new Promise((resolve) => {
    execFile("bash", [INSTALL_SH, ...args], { env, timeout: 5000 }, (err, stdout, stderr) => {
      resolve({ code: err ? err.code : 0, stdout, stderr });
    });
  });
}

function setupHome() {
  const root = mkdtempSync(join(tmpdir(), "co-install-"));
  const home = join(root, "home&dir");
  const bin = join(root, "bin");
  mkdirSync(home, { recursive: true });
  mkdirSync(bin, { recursive: true });
  const launchctl = join(bin, "launchctl");
  writeFileSync(launchctl, "#!/bin/sh\nexit 0\n");
  chmodSync(launchctl, 0o755);
  return { root, home, bin };
}

test("install.sh escapes XML, avoids baked host, and creates private state dir", async () => {
  const { home, bin } = setupHome();
  const env = {
    ...process.env,
    HOME: home,
    PATH: `${bin}:${process.env.PATH || "/usr/bin:/bin"}`,
    CLAUDE_PULSE_NODE_BIN: join(home, "node&bin"),
    CLAUDE_PULSE_PORT: "18765",
  };
  delete env.CLAUDE_PULSE_HOST;
  const r = await runInstall(env);
  assert.equal(r.code, 0, r.stderr);
  const plist = readFileSync(join(home, "Library/LaunchAgents/com.henry.claude-pulse.plist"), "utf8");
  assert.ok(plist.includes("&amp;"), "XML values are escaped");
  assert.ok(!plist.includes("home&dir"), "raw & must not appear");
  assert.ok(plist.includes("<key>ThrottleInterval</key>"));
  assert.ok(plist.includes("<string>18765</string>"));
  assert.equal(plist.includes("CLAUDE_PULSE_HOST"), false);
  assert.equal(statSync(join(home, ".claude-pulse")).mode & 0o777, 0o700);
  assert.equal(statSync(join(home, "Library/LaunchAgents/com.henry.claude-pulse.plist")).mode & 0o777, 0o600);
});

test("install.sh validates port/host and allows an explicit non-wildcard host", async () => {
  const { home, bin } = setupHome();
  const baseEnv = {
    ...process.env,
    HOME: home,
    PATH: `${bin}:${process.env.PATH || "/usr/bin:/bin"}`,
    CLAUDE_PULSE_NODE_BIN: join(home, "node"),
  };
  delete baseEnv.CLAUDE_PULSE_HOST;
  let r = await runInstall({ ...baseEnv, CLAUDE_PULSE_PORT: "0" });
  assert.notEqual(r.code, 0);
  assert.match(r.stderr, /invalid CLAUDE_PULSE_PORT/);
  r = await runInstall({ ...baseEnv, CLAUDE_PULSE_PORT: "18766", CLAUDE_PULSE_HOST: "0.0.0.0" });
  assert.notEqual(r.code, 0);
  assert.match(r.stderr, /wildcard/);
  assert.equal(existsSync(join(home, "Library/LaunchAgents/com.henry.claude-pulse.plist")), false);
  r = await runInstall({ ...baseEnv, CLAUDE_PULSE_PORT: "18766", CLAUDE_PULSE_HOST: "100.64.0.5" });
  assert.equal(r.code, 0, r.stderr);
  const plist = readFileSync(join(home, "Library/LaunchAgents/com.henry.claude-pulse.plist"), "utf8");
  assert.ok(plist.includes("CLAUDE_PULSE_HOST"));
  assert.ok(plist.includes("100.64.0.5"));
});
