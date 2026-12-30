import { test } from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync } from "node:fs";
import { createServer } from "node:net";
import { tmpdir } from "node:os";
import { join } from "node:path";

const SERVER = new URL("../src/server.mjs", import.meta.url).pathname;

test("server does not write host/port state files when the listen fails", async (t) => {
  const blocker = createServer();
  await new Promise((resolve) => blocker.listen(0, "127.0.0.1", resolve));
  t.after(() => blocker.close());
  const port = blocker.address().port;
  const root = mkdtempSync(join(tmpdir(), "co-start-fail-"));
  const stateDir = join(root, "state");
  const projectsDir = join(root, "projects");
  mkdirSync(projectsDir);
  const child = spawn(process.execPath, [SERVER], {
    env: {
      ...process.env,
      CLAUDE_PULSE_HOST: "127.0.0.1",
      CLAUDE_PULSE_PORT: String(port),
      CLAUDE_PULSE_STATE_DIR: stateDir,
      CLAUDE_PULSE_PROJECTS_DIR: projectsDir,
      CLAUDE_PULSE_CLAUDE_BIN: "/nonexistent/claude",
    },
    stdio: ["ignore", "pipe", "pipe"],
  });
  let stderr = "";
  child.stderr.on("data", (c) => (stderr += c));
  const code = await new Promise((resolve) => child.on("close", resolve));
  assert.notEqual(code, 0);
  assert.match(stderr, /listen error/i);
  assert.equal(existsSync(join(stateDir, "host")), false);
  assert.equal(existsSync(join(stateDir, "port")), false);
});
