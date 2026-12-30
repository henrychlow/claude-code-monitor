import { test } from "node:test";
import assert from "node:assert/strict";
import { chmodSync, mkdtempSync, statSync, writeFileSync } from "node:fs";
import { networkInterfaces, tmpdir } from "node:os";
import { join } from "node:path";
import { loadOrCreateToken, isAuthorized, isLocalRequest } from "../src/auth.mjs";

test("token created once, 64 hex, state dir 0700 and token 0600", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-auth-"));
  const t1 = await loadOrCreateToken(dir);
  const t2 = await loadOrCreateToken(dir);
  assert.match(t1, /^[0-9a-f]{64}$/);
  assert.equal(t1, t2);
  assert.equal(statSync(dir).mode & 0o777, 0o700);
  assert.equal(statSync(join(dir, "token")).mode & 0o777, 0o600);
});

test("token load repairs loose permissions and fails loudly on empty token", async () => {
  const dir = mkdtempSync(join(tmpdir(), "co-auth-perms-"));
  const file = join(dir, "token");
  chmodSync(dir, 0o755);
  writeFileSync(file, "abc123\n", { mode: 0o644 });
  chmodSync(file, 0o644);
  assert.equal(await loadOrCreateToken(dir), "abc123");
  assert.equal(statSync(dir).mode & 0o777, 0o700);
  assert.equal(statSync(file).mode & 0o777, 0o600);
  writeFileSync(file, "  \n", { mode: 0o600 });
  await assert.rejects(() => loadOrCreateToken(dir), /empty/);
});

test("isAuthorized accepts bearer only, rejects cookie and wrong/missing", () => {
  assert.equal(isAuthorized({ headers: { authorization: "Bearer abc" } }, "abc"), true);
  assert.equal(isAuthorized({ headers: { cookie: "a=1; token=abc" } }, "abc"), false);
  assert.equal(isAuthorized({ headers: { authorization: "Bearer abd" } }, "abc"), false);
  assert.equal(isAuthorized({ headers: {} }, "abc"), false);
  assert.equal(isAuthorized({ headers: { authorization: "Bearer abc" } }, ""), false);
});

test("isLocalRequest accepts loopback and own host, rejects other hosts", () => {
  const host = "100.64.0.5";
  for (const a of ["127.0.0.1", "::1", "::ffff:127.0.0.1", host, `::ffff:${host}`]) {
    assert.equal(isLocalRequest({ socket: { remoteAddress: a } }, host), true, a);
  }
  assert.equal(isLocalRequest({ socket: { remoteAddress: "100.64.0.6" } }, host), false);
  const iface = Object.values(networkInterfaces()).flat().find((x) => x && !x.internal && x.address);
  if (iface) {
    assert.equal(isLocalRequest({ socket: { remoteAddress: iface.address } }, "mac.example.ts.net"), true);
  }
  assert.equal(isLocalRequest({ socket: { remoteAddress: "203.0.113.9" } }, "mac.example.ts.net"), false);
});

test("startup message never prints the token to a non-TTY log", async () => {
  const { startupTokenMessage } = await import("../src/auth.mjs");
  assert.match(startupTokenMessage({ fresh: true, token: "secret123", stateDir: "/x", isTTY: true }), /secret123/);
  const log = startupTokenMessage({ fresh: true, token: "secret123", stateDir: "/x", isTTY: false });
  assert.ok(!log.includes("secret123"));
  assert.match(log, /\/x\/token/);
  assert.equal(startupTokenMessage({ fresh: false, token: "secret123", stateDir: "/x", isTTY: false }), "");
});
