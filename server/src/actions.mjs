import { randomUUID } from "node:crypto";

export class ActionStore {
  constructor({ waitMs = 280_000, onChange = () => {} } = {}) {
    this.waitMs = waitMs;
    this.onChange = onChange;
    this.pending = new Map();
  }

  request({ sessionId, kind, payload }) {
    const id = randomUUID();
    const createdAt = new Date().toISOString();
    const expiresAt = new Date(Date.now() + this.waitMs).toISOString();
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        if (!this.pending.has(id)) return;
        this.pending.delete(id);
        this.onChange();
        resolve(null);
      }, this.waitMs);
      const publicItem =
        kind === "permission"
          ? { id, sessionId, kind, toolName: payload.toolName, toolInput: payload.toolInput, createdAt, expiresAt }
          : { id, sessionId, kind, questions: payload.questions, createdAt, expiresAt };
      this.pending.set(id, { publicItem, kind, resolve, timer, questions: payload.questions });
      this.onChange();
    });
  }

  list() {
    return [...this.pending.values()].map((e) => e.publicItem);
  }

  forSession(sessionId) {
    return this.list().filter((a) => a.sessionId === sessionId);
  }

  resolve(id, body) {
    const entry = this.pending.get(id);
    if (!entry || !body || typeof body !== "object") return false;
    let decision;
    if (entry.kind === "permission") {
      if (body.decision !== "allow" && body.decision !== "deny") return false;
      decision = { decision: body.decision };
    } else {
      const answers = body.answers;
      const want = new Set(entry.questions.map((q) => q.question));
      if (!answers || typeof answers !== "object" || Array.isArray(answers)) return false;
      const got = Object.keys(answers);
      if (got.length !== want.size || got.some((k) => !want.has(k))) return false;
      if (got.some((k) => typeof answers[k] !== "string" || !answers[k].trim())) return false;
      decision = { answers };
    }
    clearTimeout(entry.timer);
    this.pending.delete(id);
    this.onChange();
    entry.resolve(decision);
    return true;
  }

  cancel(id) {
    const entry = this.pending.get(id);
    if (!entry) return;
    clearTimeout(entry.timer);
    this.pending.delete(id);
    this.onChange();
    entry.resolve(null);
  }
}
