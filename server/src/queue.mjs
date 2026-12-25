import { randomUUID } from "node:crypto";
import { mkdirSync, readFileSync, renameSync, writeFileSync } from "node:fs";
import { dirname } from "node:path";

export class PromptQueue {
  constructor({ file = null } = {}) {
    this.file = file;
    this.queues = new Map();
    if (file) {
      try {
        const data = JSON.parse(readFileSync(file, "utf8"));
        for (const [k, v] of Object.entries(data)) {
          if (Array.isArray(v) && v.length) this.queues.set(k, v);
        }
      } catch {}
    }
  }

  save() {
    if (!this.file) return;
    try {
      mkdirSync(dirname(this.file), { recursive: true });
      const tmp = this.file + ".tmp";
      writeFileSync(tmp, JSON.stringify(Object.fromEntries(this.queues)));
      renameSync(tmp, this.file);
    } catch {}
  }

  enqueue(sessionId, text) {
    const item = { id: randomUUID(), text, createdAt: new Date().toISOString() };
    const list = this.queues.get(sessionId) ?? [];
    list.push(item);
    this.queues.set(sessionId, list);
    this.save();
    return item;
  }

  cancel(sessionId, qid) {
    const list = this.queues.get(sessionId);
    if (!list) return false;
    const i = list.findIndex((x) => x.id === qid);
    if (i < 0) return false;
    list.splice(i, 1);
    this.save();
    return true;
  }

  list(sessionId) {
    return [...(this.queues.get(sessionId) ?? [])];
  }

  size(sessionId) {
    return this.queues.get(sessionId)?.length ?? 0;
  }

  drain(sessionId) {
    const list = this.queues.get(sessionId);
    if (!list || list.length === 0) return null;
    const item = list.shift();
    this.save();
    return item;
  }
}
