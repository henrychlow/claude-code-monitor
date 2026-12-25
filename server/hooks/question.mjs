import { postHook } from "./post.mjs";
await postHook("/hook/question", { timeoutMs: 290_000 });
process.exit(0);
