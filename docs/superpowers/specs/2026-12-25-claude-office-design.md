# Claude Office — remote Claude Code monitor for Android over Tailscale

Date: 2026-12-25
Status: draft — awaiting user approval

## Intent

Monitor and steer Claude Code sessions running on this Mac from an Android phone, wherever the phone is, as long as Tailscale is connected. The phone shows a cartoon "office": one cubicle per live session with an orange Claude blob. Tapping a cubicle opens the session: what Claude is doing (transcript stream), token usage, elapsed time, pending actions (permission approvals, multiple-choice questions), and a text box to send or queue the next prompt.

## Environment facts (verified on this machine)

- Tailscale IP: `100.x.y.z`. No tmux installed. Node v26.15.1. openjdk@17 and Android SDK components (`/opt/homebrew/share/android-commandlinetools`: platforms, build-tools, platform-tools; `adb` on PATH). No Android Studio.
- Claude Code 2.1.358. `~/.claude/settings.json` sets `ANTHROPIC_BASE_URL=https://opencode.ai/inference/anthropic`, model `deepseek-v4.1-flash`. Built-in Remote Control is unsupported on non-Anthropic endpoints.
- Transcripts: `~/.claude/projects/<project>/<session-id>.jsonl`. Assistant lines carry `message.usage` (`input_tokens`, `output_tokens`, `cache_read_input_tokens`, `cache_creation_input_tokens`), `message.content` blocks (`text`, `tool_use`, `tool_result`), `timestamp`, `cwd`, `isSidechain`. Format is internal and may change on upgrade.
- `PermissionRequest` hook: stdin has `session_id`, `transcript_path`, `cwd`, `tool_name`, `tool_input`, `permission_mode`, `model`, `context_window` (v2.1.345+). Stdout allow: `{"hookSpecificOutput":{"hookEventName":"PermissionRequest","decision":{"behavior":"allow"}}}`; deny: `{"behavior":"deny","message":"...","interrupt":false}`. No output / timeout → normal terminal prompt. Default timeout 600 s, configurable per hook.
- `PreToolUse` hook with matcher `AskUserQuestion`: return `permissionDecision: "allow"` plus `updatedInput` containing the original `questions` array and `answers` map (key = exact question text; value = option label, comma-joined labels for multi-select, free text as-is).
- `claude agents --json`: lists sessions with a running process: `pid`, `cwd`, `sessionId`, `status` (`busy|waiting|idle`), `waitingFor`, `kind`, `name`.
- `claude -p --resume <session-id> "<prompt>"`: appends to the same transcript, fires the same hooks with the same `session_id`. Pitfalls: pass the session's `cwd` and explicit `--permission-mode`; serialize per session; docs warn two processes on one session can lose messages; AskUserQuestion inside `-p` may require a permission host (unverified).

## Goals

- Show every Claude Code session on this Mac that is running, waiting on the user, or had activity in the last 30 minutes as a cubicle; older sessions reachable from an archive screen.
- Live view per session: transcript stream (Claude text, tool calls with inputs, tool results summarized), token counts (input, output, cache-read, cache-write), context fill, elapsed time (current turn and session), pending actions.
- Approve/deny permission prompts and answer AskUserQuestion multiple-choice questions (including multi-select and free text) from the phone.
- Send a free-text prompt: runs immediately if the session is idle, queues until the current turn ends if busy. Queued prompts visible and removable.
- Phone notification when a session needs attention.
- Everything reachable only over the tailnet from the Mac's Tailscale IP; token authentication on all phone endpoints.

## Non-goals

- Raw terminal mirror (ANSI screen), file editing, git UI beyond what the transcript shows.
- Cost estimation in dollars.
- iOS, multi-user, Play Store distribution, cloud relay.
- Supporting Windows/Linux hosts.

## Anti-goals

- Silent auto-approve or auto-deny of permissions.
- Server reachable off the tailnet or without the token.
- Server down or phone unreachable changing normal Claude behavior (hooks must fall back to the terminal prompt).
- Writing the token into transcripts, logs, or the repo.

## Approaches considered

1. **Hooks + transcript + `claude agents --json` + `-p --resume` (chosen).** Works for every session started after hooks are installed, no wrapper or tmux. Limits: transcript format internal; phone-sent turns run detached and are not mirrored in an open terminal; concurrency warnings on resume.
2. **PTY wrapper (tmux / node-pty).** True same-TTY input and output, but only sessions launched through the wrapper, plus a tmux dependency. Rejected: user wants all sessions.
3. **Built-in Remote Control (claude.ai mobile).** Not available on the OpenCode gateway; no custom office UI or token accounting. Rejected.
4. **Existing OSS (Happy Coder, Omnara).** No cartoon office UI, no per-session token accounting as specified, extra relay infrastructure. Not used.

## Decisions made with the user

| Topic | Decision |
|---|---|
| Client | Native Android app (Kotlin + Jetpack Compose), not a PWA |
| Transport | Direct HTTP to `http://100.x.y.z:<port>` inside Tailscale WireGuard; no Tailscale Serve |
| Auth | Long random shared token generated by the server, pasted into the app's Settings screen; app sends it on every request (`Authorization: Bearer`; server also accepts a cookie of the same name) |
| Session scope | All Claude Code sessions on this Mac, via hooks installed globally in `~/.claude/settings.json` |
| Phone input | Queue + `claude -p --resume <id>`; no tmux |
| Idle-but-open session | Phone prompt resumes immediately; app shows a note that the open terminal won't mirror it |
| No answer in time (interactive session) | ~5 min phone wait, then hook returns no decision → terminal prompt takes over |
| No answer in time (phone-sent `-p` turn) | ~5 min phone wait, then hook returns explicit deny ("No response from phone within 5 minutes"); turn ends, session goes idle, shown in transcript and app |
| Notifications | Android foreground service holding a persistent connection (SSE) to the server; local notification on pending action; requires Tailscale VPN on |
| Mac uptime | launchd LaunchAgent starts the server at login; server runs `caffeinate` only while a session is active or waiting |
| Office rule | Cubicle while running, waiting, or active in the last ~30 min; archive screen lists older sessions |
| Token stats | Input, output, cache-read, cache-write, context fill; no dollar cost |
| Office art | Code-drawn vector cartoon in Compose Canvas; no image assets |
| Answering questions | Approve/deny permission prompts; answer AskUserQuestion multiple-choice (multi-select + free text) |

## Architecture

```
Android app (Kotlin/Compose)                Mac
┌──────────────────────────┐   Tailscale   ┌──────────────────────────────────┐
│ Office screen (Canvas)    │◄── SSE ──────│ claude-office server (Node 26,  │
│ Session detail            │── REST ─────►│ zero deps, bound 100.x.y.z) │
│ Settings (URL + token)    │              │  ├─ hook endpoints (local only)  │
│ Foreground MonitorService │              │  ├─ session registry             │
└──────────────────────────┘              │  ├─ prompt queue + resume spawner │
                                          │  └─ state dir ~/.claude-office/  │
                                          └───────▲──────────────▲──────────┘
                                                  │ stdin/stdout │ poll 2 s
                                     Claude Code hooks     claude agents --json
                                     (PermissionRequest,   + transcript JSONL
                                      PreToolUse AskUserQuestion,
                                      Stop)
```

### Server (`~/Projects/claude-office/server/`)

- Node 26 built-in `http` only; no npm dependencies. Listens on `100.x.y.z:8765` (port configurable).
- State dir `~/.claude-office/`: `token` (32 random bytes hex, mode 0600, created on first run and printed once), `queues.json`.
- Phone routes (require token): `GET /api/state`, `GET /api/stream` (SSE), `GET /api/archive`, `POST /api/sessions/:id/decision`, `POST /api/sessions/:id/prompt`, `DELETE /api/sessions/:id/queue/:qid`, `GET /health`.
- Hook routes (accepted only when the connecting socket address equals the server's own tailnet IP; no token so hooks work without reading the secret): `POST /hook/permission-request`, `POST /hook/question`, `POST /hook/event`.
- Hook scripts `server/hooks/*.mjs`: read stdin JSON, POST to the server with a timeout slightly under the hook timeout, write the server's response (if any) to stdout, exit 0. Any error (server down, timeout) → exit 0 with no output → Claude's normal prompt flow.
- Hook registration in `~/.claude/settings.json`: `PermissionRequest` (all tools, timeout 300 s) and `PreToolUse` matcher `AskUserQuestion` (timeout 300 s), plus `Stop` (non-blocking, to trigger queue flush promptly). Installed only after the server is verified; hooks must not block when the server is down.
- Session registry merges: `claude agents --json` poll (process alive, status, waitingFor, cwd), hook events (session_id, transcript_path, model, context_window, permission_mode), transcript tails (activity items, usage totals, last activity time). One adapter module parses transcripts; nothing else reads JSONL.
- Pending actions: each blocking hook request stays open in the server until the phone answers or the wait expires (~280 s, under the 300 s hook timeout). Server pushes pending action into state/SSE; phone decision resolves it and the hook response is written back. On expiry: for an interactive session the hook responds with nothing (Claude shows its terminal prompt); for a phone-sent `-p` turn (detached, no terminal) the hook responds with an explicit deny (`decision.behavior = deny`, message "No response from phone within 5 minutes") and the turn ends. Hooks know which case they are in because the server marks the resumed process's session as phone-initiated while it runs (and clears the mark on process exit).
- Prompt queue: `POST prompt` → if session `status` is busy/waiting or has a pending action, append to that session's queue (flushed in order); otherwise spawn now. Flush trigger: `Stop` hook event, or poll detects session became idle. Spawn: `claude -p --resume <session-id> --permission-mode <last seen mode, default default> "<text>"` with `cwd` = session cwd, detached, one at a time per session, deduped by idempotency key. Phone-sent turns fire the same hooks, so approvals/questions inside them also reach the phone.
- Context fill = last assistant `message.usage` input + cache_read + cache_creation over `context_window` from hook stdin; if window unknown, show raw count only.
- Cubicle window: running, waiting, pending action, or last activity ≤ 30 min. Archive = other sessions with a transcript, newest first, with title (first user message, truncated), project dir name, last activity.

### Hooks contract details

- PermissionRequest pending item: tool name, tool_input (rendered), project/cwd, session title, requested-at, expires-at.
- AskUserQuestion pending item: `questions` verbatim (question, header, options with label + description, multiSelect); UI allows picking an option or typing an "Other" string; answer map keyed by exact question text; returned as `updatedInput: {questions, answers}` with `permissionDecision: "allow"`.
- Permission decision: allow → `{"hookSpecificOutput":{"hookEventName":"PermissionRequest","decision":{"behavior":"allow"}}}`; deny → same with `{"behavior":"deny","message":"Denied from phone"}`.

### Android app (`~/Projects/claude-office/android/`)

- Kotlin + Jetpack Compose (Material 3), minSdk 26, OkHttp (HTTP + SSE), kotlinx.serialization. Built with Gradle wrapper; `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`, `JAVA_HOME` = openjdk@17. Installed via `adb` (USB or wireless debugging).
- Cleartext allowed only for `100.x.y.z` via `network_security_config.xml`.
- Screens: Office (grid of cubicles; Canvas-drawn orange Claude blob and desk; states: working = typing bob, waiting = bounce + alert badge, idle = Zzz; each cubicle shows project/session title, token total, elapsed), Session detail (activity stream, token breakdown, context bar, elapsed turn + session, action-needed card, prompt box, queued prompts list), Archive (list, tap to open read-only detail with prompt box), Settings (server URL + token + test connection).
- `MonitorService`: foreground service holding SSE; posts a notification with session title when a pending action appears; tapping opens that session. Reconnects with backoff; stops when token unset.
- Token stored in app-private SharedPreferences; never logged.

### Ops

- `~/Library/LaunchAgents/com.henry.claude-office.plist` (RunAtLoad, KeepAlive, logs to `~/.claude-office/server.log`).
- Server spawns/stops `caffeinate -i` while any session is running or waiting or has a pending action.

## Testing

- Server unit tests (`node --test`): transcript adapter (usage sums, context fill, activity extraction, sidechain filtering), queue serialization, auth (401 without token, 200 with), hook route rejecting non-local sources, hook timeout fallback returns empty, cubicle window rules. Use short timeouts in tests.
- End-to-end on a scratch Claude session in a temp dir: trigger a Bash permission prompt → appears on phone state → allow and deny; trigger AskUserQuestion → answer single, multi-select, Other → verify `toolUseResult.answers`; send prompt to busy session → queued → flushed on Stop; send to idle → resumed same transcript; server stopped → session prompts in terminal normally.
- Android: unit tests for state/JSON mapping; assemble debug APK; install via adb; verify on phone over mobile data with Tailscale on; curl from a non-tailnet host fails (connection refused/timeout).

## Risks and open items

- Transcript JSONL is an internal format; upgrades can break parsing. Isolated in one adapter.
- `claude -p --resume` while the original `claude` process is still alive on the same session: Claude docs warn messages can be lost when two processes write one session. User chose immediate resume with a UI note; server never runs two resumed turns at once for a session.
- AskUserQuestion inside a `-p --resume` turn may not be offered without a permission host; must be verified first, and if missing, document that questions only reach the phone for interactive sessions (or add the needed flag once confirmed).
- Mac sleep stops hooks, SSE and notifications; caffeinate covers active/waiting sessions only.
- Android OEM battery optimizations may kill the foreground service; user should exempt the app.
- Hooks are global after install; every Claude session on the Mac will pause up to 5 min on prompted permissions when the phone is not answering (then falls back to terminal).

## Left to the builder

- Exact visual layout/animation of the office; Compose version pins and gradle config.
- Polling cadence and SSE event shape.
- How the registry picks the first user message as a session title, and how many archive entries to load.
- Exact wording of UI notes/warnings.
