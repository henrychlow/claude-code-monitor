import { postHook } from "./post.mjs";
await postHook("/hook/permission-request", { timeoutMs: 290_000 });
process.exit(0);
