# Claude Office — Mac Server Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A zero-dependency Node server on this Mac that tracks every Claude Code session (via hooks, `claude agents --json`, transcripts), serves live state over SSE + REST on the Tailscale IP behind a shared token, blocks permission/AskUserQuestion prompts until the phone answers, and queues phone prompts to `claude -p --resume`.

**Architecture:** One HTTP server (`server.mjs`) wiring small modules: transcript adapter, agents adapter, registry (snapshot), action store (blocking hook waits), prompt queue + resume spawner. Hook scripts are thin stdin→HTTP proxies registered in `~/.claude/settings.json`. launchd runs the server at login; it toggles `caffeinate` while sessions are active.

**Tech Stack:** Node 26 built-ins only (`http`, `node:test`, `node:child_process`, `node:fs`), no npm packages.

**Spec:** `docs/superpowers/specs/2026-12-25-claude-office-design.md`

## Global Constraints

- Node 26 built-ins only; no npm dependencies. Server entry: `/Users/dev/Projects/claude-code-monitor/server/src/server.mjs`.
- Absolute paths: node `/Users/dev/.nvm/versions/node/v26.15.1/bin/node`; claude CLI `/Users/dev/.local/bin/claude` (env override `CLAUDE_OFFICE_CLAUDE_BIN`); state dir `~/.claude-office` (env `CLAUDE_OFFICE_STATE_DIR`); bind host `100.x.y.z` (env `CLAUDE_OFFICE_HOST`, tests use `127.0.0.1`); port `8765` (env `CLAUDE_OFFICE_PORT`, tests use `0`).
- Token: 32 random bytes hex in `<stateDir>/token`, file mode `0600`. Phone routes require `Authorization: Bearer <token>` or `Cookie: token=<token>`; missing/wrong → 401. Hook routes need no token but accept only socket addresses `127.0.0.1`, `::1`, `::ffff:127.0.0.1`, the bind host, or `::ffff:<bind host>`; otherwise 403.
- Hook wait 280 s; hook timeout in settings 300 s for `PermissionRequest` and `PreToolUse(AskUserQuestion)`, 5 s for `Stop`.
- Phone-sent turn = `claude -p --resume <sessionId> --permission-mode <mode>` with prompt text on **stdin** (never argv, so text starting with `-` is safe); `cwd` = session cwd; one run at a time per session.
- Timeout behavior: interactive session → hook returns empty output; phone-sent turn → permission deny JSON `{"behavior":"deny","message":"No response from phone within 5 minutes","interrupt":false}` or PreToolUse deny `{"permissionDecision":"deny","permissionDecisionReason":"No response from phone within 5 minutes"}`.
- Office window: running, pending action, queued prompt, or transcript activity within 30 min (`WINDOW_MS = 30*60_000`).
- Transcript format is internal: only `transcript.mjs` parses JSONL.
- Snapshot JSON (shared contract with Android):
  - `Session { id, title, cwd, project, status: "working"|"waiting"|"idle", waitingFor: string|null, activity: Activity[] (last 20 in /api/state, last 200 in /api/sessions/:id), usage: {input,output,cacheRead,cacheWrite}, context: {tokens, window: number|null}, startedAt, turnStartedAt, lastActivity, pending: Pending[], queue: {id,text,createdAt}[] }`
  - `Activity { at, kind: "text"|"thought"|"tool"|"result", text, tool?: string, error?: boolean }`
  - `PendingPermission { id, sessionId, kind:"permission", toolName, toolInput, createdAt, expiresAt }`
  - `PendingQuestion { id, sessionId, kind:"question", questions: [{question, header, options:[{label,description}], multiSelect}], createdAt, expiresAt }`
- Routes: `GET /health`, `GET /api/state`, `GET /api/stream` (SSE `event: state` + full snapshot, comment heartbeat every 15 s), `GET /api/sessions/:id`, `GET /api/archive`, `POST /api/sessions/:id/decision` `{actionId, decision?: "allow"|"deny", answers?: Record<string,string>}`, `POST /api/sessions/:id/prompt` `{text}` → `{queued:boolean, id?:string}`, `DELETE /api/sessions/:id/queue/:qid` → 204, `POST /hook/permission-request`, `POST /hook/question`, `POST /hook/event`.
- Decision body: for `permission` require `decision` in `allow|deny`; for `question` require `answers` object whose keys are exactly the question texts. Invalid → 400; unknown/expired actionId → 404. Answer values: single choice = option label, multi-select = selected labels joined by `", "`, free text = raw string.
- Git: `git init` in `/Users/dev/Projects/claude-code-monitor`, commit after every task.

## Review Focus

- Transcript being appended while read (partial last line) must not drop earlier data or throw.
- Two pending prompts in different sessions resolved independently.
- Decision arriving after its 5-min expiry must be rejected cleanly (404), not crash or resolve a newer action.
- Prompt text with leading `-`, quotes, newlines, unicode passes through stdin untouched.
- Server restarted while a hook was waiting: hook must exit cleanly (Claude falls back to terminal prompt), not hang past the 300 s hook timeout.

---

### Task 1: Repo + transcript adapter

**Files:**
- Create: `/Users/dev/Projects/claude-code-monitor/server/package.json` (`{"type":"module","scripts":{"start":"node src/server.mjs","test":"node --test test/"}}`)
- Create: `/Users/dev/Projects/claude-code-monitor/server/src/transcript.mjs`
- Create: `/Users/dev/Projects/claude-code-monitor/server/test/transcript.test.mjs`
- Create: `/Users/dev/Projects/claude-code-monitor/server/test/fixtures/session.jsonl`
- Test: `server/test/transcript.test.mjs`

**Interfaces:**
- Produces: `export function summarizeTranscript(jsonlText, { maxActivity = 200 } = {}) -> { title, cwd, activity, usage, context, startedAt, turnStartedAt, lastActivity }`

Steps:

- [ ] **Step 1: Init repo and commit docs**

```bash
cd /Users/dev/Projects/claude-code-monitor && git init && git add docs && git commit -m "docs: design and plans"
```

- [ ] **Step 2: Write fixture and failing test**

Fixture lines (one JSON object per line): a sidechain line (ignored); a `<command-name>` user line (not a title); a user prompt `"Fix the login bug"` at `2026-12-25T10:00:00Z`; an assistant line `message.id:"m1"` with blocks `thinking` ("Let me look"), `tool_use` `{name:"Bash", input:{command:"npm test"}}`, usage `{input_tokens:100, output_tokens:50, cache_read_input_tokens:1000, cache_creation_input_tokens:10}`; a user line with `tool_result` `{tool_use_id:"t1", is_error:true, content:"Error: boom"}`; a duplicate assistant line with the same `message.id:"m1"` and different timestamp; an assistant line `message.id:"m2"` with text `"All done"` and usage `{input_tokens:200, output_tokens:30, cache_read_input_tokens:2000, cache_creation_input_tokens:0}`; a truncated trailing line `{"type":"assistant","mess`. Test asserts:

```js
const s = summarizeTranscript(text);
assert.equal(s.title, "Fix the login bug");
assert.equal(s.cwd, "/Users/dev/Projects/demo");
assert.deepEqual(s.usage, { input: 300, output: 80, cacheRead: 3000, cacheWrite: 10 }); // m1 once, m2 once
assert.deepEqual(s.context, { tokens: 2200, window: null }); // m2: 200 + 2000 + 0
assert.equal(s.startedAt, "2026-12-25T10:00:00Z");
assert.equal(s.turnStartedAt, "2026-12-25T10:00:00Z");
assert.deepEqual(s.activity.map(a => a.kind), ["thought", "tool", "result", "text"]);
assert.equal(s.activity[1].tool, "Bash");
assert.equal(s.activity[2].error, true);
```

- [ ] **Step 3: Run test to verify it fails**

Run: `cd /Users/dev/Projects/claude-code-monitor/server && node --test test/transcript.test.mjs`
Expected: FAIL (cannot find module).

- [ ] **Step 4: Implement `server/src/transcript.mjs`**

Rules: split on `\n`, `JSON.parse` each in try/catch (skip bad lines); skip `isSidechain === true`; title = first `type==="user"` line with non-empty `message.content` string not starting with `<command-`/`<local-command` and not `isMeta`, truncated to 80 chars with newlines→spaces; `cwd` = first line's `cwd`; `startedAt` = first timestamp; `lastActivity` = last timestamp; `turnStartedAt` = last `type==="user"` line that has a string content or a `text` content block; assistant blocks: `text`→`{kind:"text", text}`, `thinking`→`{kind:"thought", text}`, `tool_use`→`{kind:"tool", tool:block.name, text:JSON.stringify(block.input).slice(0,300)}`; user `tool_result` blocks→`{kind:"result", text: flatten(block.content).slice(0,200), error: block.is_error === true}`; `at` = line timestamp; keep last `maxActivity`; usage: dedupe assistant lines by `message.id` (skip lines lacking both `message.id` and usage; if no id, count once), sum the four counters (undefined→0); `context.tokens` = last counted assistant line's `input + cache_read + cache_creation`, `window: null`.

- [ ] **Step 5: Run test to verify it passes, then commit**

Run: `node --test test/transcript.test.mjs` → PASS.
```bash
git add server && git commit -m "feat: transcript adapter"
```

---

### Task 2: Auth helpers

**Files:**
- Create: `server/src/auth.mjs`
- Test: `server/test/auth.test.mjs`

**Interfaces:**
- Produces: `loadOrCreateToken(stateDir) -> Promise<string>`, `isAuthorized(req, token) -> boolean`, `isLocalRequest(req, hostIp) -> boolean`

- [ ] **Step 1: Write failing tests**

Create a temp dir, call `loadOrCreateToken(dir)` twice: same 64-hex string both times; `stat.mode & 0o777 === 0o600`. `isAuthorized`: fake req `{headers:{authorization:"Bearer abc"}}` → true; `{headers:{cookie:"a=1; token=abc"}}` → true; wrong token → false; no headers → false. `isLocalRequest`: remoteAddress `127.0.0.1`, `::1`, bind host, `::ffff:<host>` → true; `100.x.y.z` → false.

- [ ] **Step 2: Run test to verify it fails**

Run: `node --test test/auth.test.mjs` → FAIL.

- [ ] **Step 3: Implement `server/src/auth.mjs`**

`loadOrCreateToken`: `node:crypto` `randomBytes(32).toString("hex")`, mkdir recursive, write with `{mode:0o600, flag:"wx"}` catching `EEXIST` by reading existing. `isAuthorized`: exact string compare (`timingSafeEqual` on equal-length buffers). `isLocalRequest`: normalize `::ffff:` prefix, compare against `["127.0.0.1","::1",hostIp]`.

- [ ] **Step 4: Run tests → PASS, commit** `git commit -am "feat: auth helpers"`

---

### Task 3: Agents adapter + transcript lookup

**Files:**
- Create: `server/src/agents.mjs`
- Test: `server/test/agents.test.mjs`

**Interfaces:**
- Produces: `listAgents({run = execFile, claudeBin = CLAUDE_BIN} = {}) -> Promise<Array<{sessionId, pid, cwd, status, waitingFor, kind, name, startedAt}>>` (empty array on any error/5 s timeout; `waitingFor` defaults to null); `findTranscript(sessionId, projectsDir = join(homedir(), ".claude", "projects")) -> Promise<string|null>`

- [ ] **Step 1: Failing tests:** fake `run` returning JSON matching the real shape (`[{pid,cwd,kind,startedAt,sessionId,name,status,waitingFor?}]`); fake `run` throwing → `[]`. `findTranscript`: temp dir with `p1/<id>.jsonl` → path found; missing → null.
- [ ] **Step 2: Run → FAIL**
- [ ] **Step 3: Implement** using `execFile(claudeBin, ["agents","--json"], {timeout:5000})`; `findTranscript` reads project dirs with `readdir` and checks `existsSync(join(projectsDir, proj, sessionId + ".jsonl"))`.
- [ ] **Step 4: Run → PASS, commit** `"feat: agents adapter"`

---

### Task 4: Action store (pending approvals/questions)

**Files:**
- Create: `server/src/actions.mjs`
- Test: `server/test/actions.test.mjs`

**Interfaces:**
- Produces: `class ActionStore { constructor({ waitMs = 280_000 } = {}); request({sessionId, kind, payload}) -> Promise<object|null> /* null on timeout */; list() -> Pending[]; forSession(sessionId) -> Pending[]; resolve(id, body) -> boolean; cancel(id) }` — `onChange` optional callback property invoked on add/resolve/expire. `resolve` validates body shape against the pending (permission: `decision` allow|deny; question: `answers` object with exactly the question texts as keys, string values) and returns `false` for invalid body or unknown id without resolving.

- [ ] **Step 1: Failing tests:** request permission with short `waitMs: 30` → resolves `{decision:"allow"}` on `resolve(id,{decision:"allow"})`; timeout resolves `null`; resolve after timeout → false; two pending resolved independently; invalid question answers (missing key) → returns false and stays pending; `list()` has `id, sessionId, kind, createdAt, expiresAt` (no resolvers).
- [ ] **Step 2: Run → FAIL**
- [ ] **Step 3: Implement** with a `Map<id, entry>`; ids via `randomUUID()`; `setTimeout` cleared on resolve; resolve returns a `decision` object `{behavior:"allow"}` / `{behavior:"deny", message:"Denied from phone", interrupt:false}` for permission, or `{answers}` for question — routes format hook JSON.
- [ ] **Step 4: Run → PASS, commit** `"feat: action store"`

---

### Task 5: Prompt queue + resume spawner

**Files:**
- Create: `server/src/queue.mjs`
- Create: `server/src/resume.mjs`
- Test: `server/test/queue.test.mjs`

**Interfaces:**
- Produces: `class PromptQueue { constructor({ now = Date.now } = {}); enqueue(sessionId, text) -> {id,text,createdAt}; cancel(sessionId, qid) -> boolean; list(sessionId) -> Item[]; size(sessionId) -> number; drain(sessionId) -> Item|null; }`
- Produces: `spawnResume({sessionId, cwd, mode, text, claudeBin = CLAUDE_BIN, onStart, onExit}) -> ChildProcess` spawning `[ "-p", "--resume", sessionId, "--permission-mode", mode ]`, `{cwd, stdio:["pipe","ignore","ignore"], env:{...process.env, CLAUDE_CODE_SESSION_ID: sessionId}}`, writes `text` to stdin then ends stdin, calls `onStart(sessionId)` immediately and `onExit(sessionId)` on `close`.
- Phone-turn registry: `const phoneTurns = new Set()` exported from `resume.mjs` as `isPhoneTurn(sessionId)`, with `markPhoneTurn`/`clearPhoneTurn` called by `spawnResume`'s `onStart`/`onExit` wiring in server.mjs.

- **Step 1: Failing tests:** enqueue two items preserves order; `cancel` removes one, false for unknown. For `spawnResume`, write a `#!/bin/sh` fake executable in the test that does `cat > "$OUT"`; assert the file content equals the text `--not-a-flag\nline2 "quoted" ☃` (passed via stdin, argv untouched), `onStart`/`onExit` called once each, and `onExit` fires only after the process closes.
- [ ] **Step 2: Run → FAIL**
- [ ] **Step 3: Implement `queue.mjs` and `resume.mjs`.** In `spawnResume`, `child.stdin.end(text)` (do not add newline? add none; claude `-p` reads stdin as prompt).
- [ ] **Step 4: Run → PASS, commit** `"feat: prompt queue and resume spawner"`

---

### Task 6: Registry (session snapshot, office window, archive)

**Files:**
- Create: `server/src/registry.mjs`
- Test: `server/test/registry.test.mjs`

**Interfaces:**
- Produces: `class Registry { constructor({ projectsDir, agents, actions, queue, isPhoneTurn, now = Date.now, windowMs = 30*60_000 }); registerHook(sessionId, stdinJson) /* stores transcriptPath, cwd, contextWindow, permissionMode, model */; async refresh() /* polls agents + re-summarizes changed transcripts (cache by mtimeMs+size) */; async snapshot({activityLimit = 20} = {}) -> {sessions: Session[]}; async session(id, {activityLimit = 200} = {}) -> Session|null; async archive(limit = 50) -> ArchiveEntry[]; activeCount() -> number /* sessions with status working|waiting or pending */; permissionMode(sessionId) -> string /* last seen, default "default" */; cwd(sessionId) -> string|null; agentStatus(sessionId) -> "busy"|"idle"|null }`
- Status rule: pending action → `"waiting"` (waitingFor from agents or `"approval"`/`"question"`); else agent status `busy` → `"working"`; else `"idle"`. Include session if in agents list, has pending/queue, is phone turn, or `lastActivity` within window. `archive` = transcripts in projectsDir not in snapshot, sorted by mtime desc: `{id, title, cwd, project, lastActivity}`. `project` = basename(cwd) or project dir name. `context.window` = hook `context_window` when seen else null.

- [ ] **Step 1: Failing tests** with fake `agents` returning `[{sessionId:"a", status:"busy", cwd:"/p/x"}, ...]`, fake transcript files in temp projectsDir, real `ActionStore` and `PromptQueue`:
  - busy session → status working, title/usage from transcript;
  - pending action on idle session → status waiting;
  - session with only 31-min-old transcript and not running → absent from snapshot, present in archive;
  - idle session with 10-min-old transcript → present;
  - `registerHook("a", {context_window: 128000, permission_mode:"acceptEdits", transcript_path})` → `context.window === 128000`;
  - `snapshot({activityLimit:1}).sessions[0].activity.length === 1`, `session("a")` returns up to 200;
  - sidechain-free title etc. delegated to transcript adapter.
- [ ] **Step 2: Run → FAIL**
- [ ] **Step 3: Implement.** `refresh` runs `agents()`; candidate ids = agents ids ∪ hook ids ∪ pending/queue/phone-turn ids; load summaries; build snapshot; archive scans `projectsDir/*/*.jsonl` for ids not included. Track `permissionMode` default `"default"`.
- [ ] **Step 4: Run → PASS, commit** `"feat: session registry"`

---

### Task 7: HTTP server (routes, SSE, hook waiters, queue flush, caffeinate)

**Files:**
- Create: `server/src/http.mjs` (`export function createServer(deps) -> http.Server`)
- Create: `server/src/server.mjs` (main: env config, token, wiring, poll loop every 2 s, caffeinate manager, SIGTERM)
- Test: `server/test/http.test.mjs`

**Interfaces:**
- `deps = { token, hostIp, registry, actions, queue, spawnResume, hookWaitMs = 280_000, heartbeatMs = 15_000, isPhoneTurn, onChange }` (`isPhoneTurn(sessionId) -> boolean` from `resume.mjs`). `createServer` returns a server whose handlers use these.
- Hook routes:
  - `POST /hook/permission-request` body = hook stdin JSON. `registry.registerHook(body.session_id, body)`. Creates pending permission `{sessionId: body.session_id, kind:"permission", toolName: body.tool_name, toolInput: body.tool_input}` and awaits `actions.request`. Result allow → `{"hookSpecificOutput":{"hookEventName":"PermissionRequest","decision":{"behavior":"allow"}}}`; deny → `{"hookSpecificOutput":{"hookEventName":"PermissionRequest","decision":{"behavior":"deny","message":"Denied from phone","interrupt":false}}}`; timeout: if `isPhoneTurn(sessionId)` → deny with message `"No response from phone within 5 minutes"`, else `204` empty body. Respond `Connection: close`; on `req.on("close")` before response, cancel the action.
  - `POST /hook/question`: pending question `{sessionId, kind:"question", questions: body.tool_input.questions}`; answers → `{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"allow","updatedInput":{"questions":questions,"answers":answers}}}`; timeout: phone turn → `{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"deny","permissionDecisionReason":"No response from phone within 5 minutes"}}`, else `204`.
  - `POST /hook/event`: `registerHook` when `session_id` present; if `hook_event_name === "Stop"`, trigger `flush(sessionId)`; always `204`.
- `flush(sessionId)`: if phone turn active or agent busy or pending → return; pop queue item, spawn with `mode = registry.permissionMode(sessionId) ?? "default"`, `cwd = registry.cwd(sessionId)`; on exit, call `flush(sessionId)` again.
- `POST /api/sessions/:id/prompt`: validate non-empty string `text` (400 otherwise). If session is in agents with status busy, or has pending actions, or queue non-empty → enqueue `{queued:true, id}`; else spawn now `{queued:false}`.
- SSE `/api/stream`: headers `text/event-stream`, auth; send `event: state\ndata: JSON\n\n` on connect; `onChange` callback pushes new snapshot (debounced 100 ms) to all clients; heartbeat comment every `heartbeatMs`.
- `/health` → `{ok:true}` (token required).

- [ ] **Step 1: Failing tests** (start server on `127.0.0.1:0` with temp state dir, injected fake agents/spawner, `hookWaitMs: 150`):
  - no token → 401 on `/api/state`, `/health`; bearer token → 200; cookie → 200;
  - `/hook/permission-request` from 127.0.0.1 accepted without token;
  - POST `/api/sessions/a/decision` `{actionId, decision:"allow"}` while hook request is open → hook response JSON allow (fetch hook in parallel); deny path; question answer path echoes `updatedInput.questions` and answers;
  - expiry: interactive → 204 empty; phone turn (mark via injected isPhoneTurn true) → deny JSON;
  - late decision → 404;
  - prompt to busy session → `{queued:true}`, queue listed in snapshot; Stop event flushes spawn with exact stdin text; prompt to idle → `{queued:false}` and spawn called immediately;
  - two hooks in two sessions resolved independently;
  - `/api/archive` lists old transcript.
- [ ] **Step 2: Run → FAIL**
- [ ] **Step 3: Implement `http.mjs`** (route parsing with `new URL(req.url, "http://x")`, JSON body reader with 1 MB cap, auth/local guard, SSE client set) **and `server.mjs`** (env config, `loadOrCreateToken`, `setInterval(refresh, 2000)`, caffeinate: keep `spawn("caffeinate", ["-i"])` while `registry.activeCount() > 0 || actions.list().length > 0`, kill otherwise; log token to stdout first run only).
- [ ] **Step 4: Run → PASS, commit** `"feat: http server"`

---

### Task 8: Hook scripts + settings installer

**Files:**
- Create: `server/hooks/post.mjs` (`export async function postHook(pathname, { host = process.env.CLAUDE_OFFICE_HOST || "100.x.y.z", port = process.env.CLAUDE_OFFICE_PORT || "8765", timeoutMs = 290_000 } = {})` — reads all stdin, POSTs, prints body text if status 200 and body non-empty; any error → print nothing; always resolves)
- Create: `server/hooks/permission-request.mjs`, `server/hooks/question.mjs`, `server/hooks/stop.mjs` (each: `postHook("/hook/...", {timeoutMs})` then `process.exit(0)`)
- Create: `server/install-hooks.mjs` (CLI; `node install-hooks.mjs install|uninstall [--settings <path>]`; default `~/.claude/settings.json`)
- Test: `server/test/hooks.test.mjs`

**Interfaces:**
- Install merges into `settings.hooks`: `PermissionRequest: [{hooks:[{type:"command", command:"<node> /Users/dev/Projects/claude-code-monitor/server/hooks/permission-request.mjs", timeout:300}]}]`, `PreToolUse: [{matcher:"AskUserQuestion", hooks:[{...question.mjs, timeout:300}]}]`, `Stop: [{hooks:[{...stop.mjs, timeout:5}]}]`. Idempotent: removes entries whose `command` contains `claude-office/server/hooks/` first, then appends; keeps unrelated hooks untouched; writes backup `settings.json.bak-claude-office` once before first modification; `uninstall` only removes ours; preserves JSON formatting (2-space).

- [ ] **Step 1: Failing tests:** spawn hook script with env port pointing at a real test server: server returns allow JSON → stdout equals it, exit 0; server closed port → stdout empty, exit 0 within 1 s; server accepts the request then destroys the socket mid-wait → stdout empty, exit 0 within 1 s; installer on temp settings with an existing unrelated `PostToolUse` hook → install preserves it, adds ours, second install does not duplicate; uninstall returns file to original.
- [ ] **Step 2: Run → FAIL**
- [ ] **Step 3: Implement** scripts and installer.
- [ ] **Step 4: Run → PASS, commit** `"feat: hook scripts and installer"`

---

### Task 9: Mac ops (launchd + install script)

**Files:**
- Create: `server/launchd/com.henry.claude-office.plist`
- Create: `server/install.sh` (`bash install.sh install|uninstall`, uses absolute node path, creates `~/.claude-office`, `cp` plist to `~/Library/LaunchAgents/`, `launchctl bootout gui/$(id -u) <plist> 2>/dev/null; launchctl bootstrap gui/$(id -u) ~/Library/LaunchAgents/com.henry.claude-office.plist`; logs `~/.claude-office/server.log`; env `CLAUDE_OFFICE_HOST=100.x.y.z`, `CLAUDE_OFFICE_PORT=8765`)

- [ ] **Step 1: Write plist** (`Label com.henry.claude-office`, `ProgramArguments` `[nodeAbs, server.mjs]`, `RunAtLoad`, `KeepAlive`, `StandardOutPath`/`StandardErrorPath`, `EnvironmentVariables` PATH including node dir and `/Users/dev/.local/bin`).
- [ ] **Step 2: Verify** `plutil -lint server/launchd/com.henry.claude-office.plist` → OK; `bash -n server/install.sh` → OK.
- [ ] **Step 3: Commit** `"chore: launchd and install script"`

---

### Task 10: End-to-end verification on a scratch Claude session

No new code unless bugs found.

- [ ] **Step 1:** Run server in foreground on `127.0.0.1:0` or the tailnet IP with temp state dir; verify `curl -H "Authorization: Bearer $TOKEN" http://100.x.y.z:8765/health` → `{"ok":true}`; without token → 401.
- [ ] **Step 2:** In a temp dir launch `claude` interactively in a throwaway terminal (or `script` pty) asking it to run `ls` (Bash prompt). Confirm pending appears in `/api/state`; POST allow → command runs. Repeat with deny. Trigger an AskUserQuestion ("ask me a multiple choice question with 2 options") → answer via `/api/sessions/:id/decision` with answers → Claude receives it.
- [ ] **Step 3:** Phone-prompt path: POST prompt while session busy → queued → flushed when turn ends → same transcript grows; verify `AskUserQuestion` inside a `-p --resume` turn (if not offered, record finding in spec Risks and continue — approvals via PermissionRequest must still work).
- [ ] **Step 4:** Kill server while a permission prompt is pending → hook exits cleanly, terminal prompt appears.
- [ ] **Step 5:** Install hooks + launchd for real (`node server/install-hooks.mjs install`, `bash server/install.sh install`), confirm service up and `caffeinate` spawns only when a session is active. Commit any fixes.
