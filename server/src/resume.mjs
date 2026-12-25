import { spawn } from "node:child_process";
import { CLAUDE_BIN } from "./agents.mjs";

const phoneTurns = new Set();

export const isPhoneTurn = (sessionId) => phoneTurns.has(sessionId);

export function spawnResume({ sessionId, cwd, mode, text, claudeBin = CLAUDE_BIN, onStart = () => {}, onExit = () => {} }) {
  phoneTurns.add(sessionId);
  const child = spawn(claudeBin, ["-p", "--resume", sessionId, "--permission-mode", mode], {
    cwd,
    stdio: ["pipe", "ignore", "ignore"],
    env: { ...process.env, CLAUDE_CODE_SESSION_ID: sessionId },
  });
  onStart(sessionId);
  child.stdin.on("error", () => {});
  child.stdin.end(text); // prompt via stdin so leading dashes are never parsed as flags
  let exited = false;
  const finish = (code) => {
    if (exited) return;
    exited = true;
    phoneTurns.delete(sessionId);
    onExit(sessionId, code);
  };
  child.on("close", (code) => finish(code));
  child.on("error", () => finish(1));
  return child;
}
