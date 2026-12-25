import { randomUUID } from "node:crypto";

export class PromptQueue {
  constructor() {
    this.queues = new Map();
  }

  enqueue(sessionId, text) {
    const item = { id: randomUUID(), text, createdAt: new Date().toISOString() };
    const list = this.queues.get(sessionId) ?? [];
    list.push(item);
    this.queues.set(sessionId, list);
    return item;
  }

  cancel(sessionId, qid) {
    const list = this.queues.get(sessionId);
    if (!list) return false;
    const i = list.findIndex((x) => x.id === qid);
    if (i < 0) return false;
    list.splice(i, 1);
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
    return list.shift();
  }
}
