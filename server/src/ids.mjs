// Claude Code session ids are filesystem-safe tokens and CLI arguments; never allow traversal or flag injection.
const SESSION_ID_RE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$/;

export function isValidSessionId(id) {
  return typeof id === "string" && SESSION_ID_RE.test(id);
}
