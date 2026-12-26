import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, statSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { loadOrCreateToken, isAuthorized, isLocalRequest } from "../src/auth.mjs";

test("token created once, 64 hex, mode 0600", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-auth-"));
  const t1 = await loadOrCreateToken(dir);
  const t2 = await loadOrCreateToken(dir);
  assert.match(t1, /^[0-9a-f]{64}$/);
  assert.equal(t1, t2);
  assert.equal(statSync(join(dir, "token")).mode & 0o777, 0o600);
});

test("isAuthorized accepts bearer and cookie, rejects wrong/missing", () => {
  assert.equal(isAuthorized({ headers: { authorization: "Bearer abc" } }, "abc"), true);
  assert.equal(isAuthorized({ headers: { cookie: "a=1; token=abc" } }, "abc"), true);
  assert.equal(isAuthorized({ headers: { authorization: "Bearer abd" } }, "abc"), false);
  assert.equal(isAuthorized({ headers: {} }, "abc"), false);
});

test("isLocalRequest accepts loopback and own host, rejects other hosts", () => {
  const host = "100.64.0.5";
  for (const a of ["127.0.0.1", "::1", "::ffff:127.0.0.1", host, `::ffff:${host}`]) {
    assert.equal(isLocalRequest({ socket: { remoteAddress: a } }, host), true, a);
  }
  assert.equal(isLocalRequest({ socket: { remoteAddress: "100.64.0.6" } }, host), false);
});

test("startup message never prints the token to a non-TTY log", async () => {
  const { startupTokenMessage } = await import("../src/auth.mjs");
  assert.match(startupTokenMessage({ fresh: true, token: "secret123", stateDir: "/x", isTTY: true }), /secret123/);
  const log = startupTokenMessage({ fresh: true, token: "secret123", stateDir: "/x", isTTY: false });
  assert.ok(!log.includes("secret123"));
  assert.match(log, /\/x\/token/);
  assert.equal(startupTokenMessage({ fresh: false, token: "secret123", stateDir: "/x", isTTY: false }), "");
});
