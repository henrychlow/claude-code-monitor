import { randomUUID } from "node:crypto";
import { chmodSync, mkdirSync, readFileSync, renameSync, unlinkSync, writeFileSync } from "node:fs";
import { dirname } from "node:path";

export class PromptQueue {
  constructor({ file = null } = {}) {
    this.file = file;
    this.queues = new Map();
    if (file) {
      try {
        chmodSync(file, 0o600);
      } catch {}
      try {
        const data = JSON.parse(readFileSync(file, "utf8"));
        if (data && typeof data === "object" && !Array.isArray(data)) {
          for (const [k, v] of Object.entries(data)) {
            if (Array.isArray(v) && v.length) this.queues.set(k, v);
          }
        }
      } catch {}
    }
  }

  save() {
    if (!this.file) return;
    mkdirSync(dirname(this.file), { recursive: true, mode: 0o700 });
    const tmp = this.file + ".tmp";
    try {
      writeFileSync(tmp, JSON.stringify(Object.fromEntries(this.queues)), { mode: 0o600 });
      chmodSync(tmp, 0o600);
      renameSync(tmp, this.file);
      chmodSync(this.file, 0o600);
    } catch (e) {
      try {
        unlinkSync(tmp);
      } catch {}
      throw e;
    }
  }

  _replaceList(sessionId, next) {
    const prev = this.queues.get(sessionId);
    if (next.length) this.queues.set(sessionId, next);
    else this.queues.delete(sessionId);
    try {
      this.save();
    } catch (e) {
      if (prev) this.queues.set(sessionId, prev);
      else this.queues.delete(sessionId);
      throw e;
    }
  }

  enqueue(sessionId, text) {
    const item = { id: randomUUID(), text, createdAt: new Date().toISOString() };
    const next = [...(this.queues.get(sessionId) ?? []), item];
    this._replaceList(sessionId, next);
    return item;
  }

  cancel(sessionId, qid) {
    return this.remove(sessionId, qid);
  }

  remove(sessionId, qid) {
    const list = this.queues.get(sessionId);
    if (!list) return false;
    const i = list.findIndex((x) => x.id === qid);
    if (i < 0) return false;
    const next = list.slice();
    next.splice(i, 1);
    this._replaceList(sessionId, next);
    return true;
  }

  peek(sessionId) {
    const list = this.queues.get(sessionId);
    return list && list.length ? list[0] : null;
  }

  requeueFront(sessionId, item) {
    if (!item) return false;
    const list = this.queues.get(sessionId) ?? [];
    if (list.some((x) => x.id === item.id)) return true;
    this._replaceList(sessionId, [item, ...list]);
    return true;
  }

  drain(sessionId) {
    const item = this.peek(sessionId);
    if (!item) return null;
    this.remove(sessionId, item.id);
    return item;
  }

  list(sessionId) {
    return [...(this.queues.get(sessionId) ?? [])];
  }

  size(sessionId) {
    return this.queues.get(sessionId)?.length ?? 0;
  }

  keys() {
    return [...this.queues.keys()].filter((k) => this.size(k) > 0);
  }
}
