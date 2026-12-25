import { postHook } from "./post.mjs";
await postHook("/hook/event", { timeoutMs: 2000 });
process.exit(0);
