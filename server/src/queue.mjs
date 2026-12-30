import { randomUUID } from "node:crypto";
import {
  chmodSync,
  closeSync,
  fsyncSync,
  mkdirSync,
  openSync,
  readFileSync,
  renameSync,
  unlinkSync,
  writeFileSync,
} from "node:fs";
import { dirname } from "node:path";
import { isValidSessionId } from "./ids.mjs";

function validItem(item) {
  return (
    item &&
    typeof item === "object" &&
    !Array.isArray(item) &&
    typeof item.id === "string" &&
    item.id.length > 0 &&
    typeof item.text === "string" &&
    item.text.trim().length > 0 &&
    typeof item.createdAt === "string"
  );
}

export class PromptQueue {
  constructor({ file = null, maxLength = 50 } = {}) {
    this.file = file;
    this.maxLength = Number.isInteger(maxLength) && maxLength > 0 ? maxLength : 50;
    this.queues = new Map();
    if (file) {
      try {
        chmodSync(file, 0o600);
      } catch {}
      try {
        const data = JSON.parse(readFileSync(file, "utf8"));
        if (data && typeof data === "object" && !Array.isArray(data)) {
          for (const [k, v] of Object.entries(data)) {
            if (!isValidSessionId(k) || !Array.isArray(v)) continue;
            const items = v
              .filter(validItem)
              .slice(0, this.maxLength)
              .map((it) => ({ id: it.id, text: it.text, createdAt: it.createdAt }));
            if (items.length) this.queues.set(k, items);
          }
        }
      } catch {}
    }
  }

  save() {
    if (!this.file) return;
    mkdirSync(dirname(this.file), { recursive: true, mode: 0o700 });
    const tmp = `${this.file}.${process.pid}.${randomUUID()}.tmp`;
    let fd;
    try {
      fd = openSync(tmp, "w", 0o600);
      writeFileSync(fd, JSON.stringify(Object.fromEntries(this.queues)));
      fsyncSync(fd);
      closeSync(fd);
      fd = undefined;
      chmodSync(tmp, 0o600);
      renameSync(tmp, this.file);
      chmodSync(this.file, 0o600);
      try {
        const dfd = openSync(dirname(this.file), "r");
        fsyncSync(dfd);
        closeSync(dfd);
      } catch {}
    } catch (e) {
      if (fd !== undefined) {
        try {
          closeSync(fd);
        } catch {}
      }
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
    const current = this.queues.get(sessionId) ?? [];
    if (current.length >= this.maxLength) {
      const err = new Error(`queue full (max ${this.maxLength})`);
      err.code = "QUEUE_FULL";
      throw err;
    }
    const item = { id: randomUUID(), text, createdAt: new Date().toISOString() };
    const next = [...current, item];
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
    if (!validItem(item)) return false;
    const list = this.queues.get(sessionId) ?? [];
    if (list.some((x) => x.id === item.id)) return true;
    if (list.length >= this.maxLength) return false;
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
