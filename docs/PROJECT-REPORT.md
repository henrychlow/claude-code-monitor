# Claude Pulse — Project Handoff Report

> Historical pre-Liquid-Glass handoff report (2026-12-25), kept for context. It describes earlier themes and architecture; see `README.md`, `DESIGN.md` and `PRODUCT.md` for current behavior.

Date: 2026-12-25
Repo: `/Users/dev/Projects/claude-pulse` (local git repo on branch `main`, no remote configured)
Last commit: `9aa6442 feat: Claude Pulse rename + icon, Singapore MRT theme, cubicle theme, theme picker, among-us overscroll fix, README`

This document is a full handoff for another model/person picking up the project: what the user wanted, what was decided, how the code works, what was tried and fixed, and what is still open.

---

## 1. What the app is

An Android app ("Claude Pulse", previously "Claude Pulse") that lets the user remotely monitor and control Claude Code sessions running on their Mac from their phone over Tailscale. It consists of:

- **Server** (`server/`): a zero-dependency Node 26 HTTP server bound to the Mac's Tailscale IP (`100.x.y.z:8765`). It reads Claude Code transcripts, polls `claude agents --json`, intercepts permission and multiple-choice prompts through Claude Code hooks, streams live state over SSE, queues phone prompts and runs them via `claude -p --resume`, and generates notifications state for the Android app.
- **Android app** (`android/`): Kotlin + Jetpack Compose app (package `com.henry.claudepulse`, minSdk 26, compileSdk 35). Shows a visual world of the live sessions, lets the user tap into a session to see the full command history (including their own prompts), token/context usage, elapsed time, approve/deny tool permissions, answer AskUserQuestion prompts, and send/queue new prompts. Three selectable visual themes: Singapore-MRT-inspired train network (default), Among Us spaceship, and office cubicles.

## 2. User's requirements and thoughts (chronological)

The user is hands-on and opinionated about UI/UX; they iterate quickly on feedback and prefer:
- Direct access to the running app on their phone over Tailscale ("wherever I am"), native Android app rather than a PWA.
- Token usage shown without fake dollar costs.
- Seeing what Claude is doing (transcript/thoughts + tool calls), not raw terminal ANSI output.
- A playful visual "world" of sessions rather than a dashboard list. They tried and rejected: plain office cubicles (too simple/ugly), Among Us spaceship (design rejected as "boring" after several fixes), and finally settled on a Singapore MRT-inspired train network, while keeping the previous two themes selectable in Settings.
- Honest reporting of limitations and risks; they explicitly said "grill me if in doubt, never make assumptions" during design and "from now on I'll choose the recommended option for whatever question you ask me" (since then decisions were taken as the recommended choice).
- They asked for subagents to parallelize work, and for this handoff report.

Original request (verbatim summary): create an app to remotely monitor Claude Code progress, token usage, and respond to action requests from Android over Tailscale. They pasted an outline proposing a PWA + local server; through questioning this became a native Android app + hook-driven server.

Requirement evolution:
1. **Grilling phase** (with grill-me + brainstorming skills): decided native Android app not PWA; shared token auth pasted in app settings; direct HTTP on Tailscale IP (WireGuard encrypts); foreground service + persistent SSE for notifications; global hooks in `~/.claude/settings.json` for all sessions on this Mac; queue + `claude -p --resume` for phone input (no tmux); 5-minute answer window then terminal fallback (interactive) or explicit deny (phone-sent turns); LaunchAgent auto-start + caffeinate while sessions active; office window = running/waiting/last 30 min + archive screen; tokens + context fill, no cost estimate; code-drawn Canvas art.
2. **First build**: server + base Android app (list/detail/prompt/approve). Verified end-to-end with real Claude Code via hooks (allow, deny, AskUserQuestion, resume).
3. **UI complaint #1**: "the ui is ugly… use openui or apple design skill… claude mascot… accessories… customise desks… animations… cubicals fill entire screen… prompt box separate from messages." → Added code-drawn mascot, cubicles, accessories, animations; moved prompt bar to a pinned bottom bar; found the prompt issue was UI placement (box buried at bottom of scroll), not the server (server path verified working).
4. **UI complaint #2**: "make the app Among Us themed… map of the spaceship… idle sessions chilling in cafeteria… working ones doing tasks… pan around… click a room → command history/prompt/tokens… show my own prompts in history… expand each thought/command collapsed by default… border at top so phone menu bar doesn't clash… session names don't match Mac names… full path with ~… background too light, theme appropriately." → Built Skeld map + crewmates; server now emits `user` activity items; transcripts' `custom-title` records used for names; prettyPath shortens `/Users/dev` → `~`; dark space theme; top inset border.
5. **Map fixes**: "map starts too small; zoom drifts to top-left and can't drag down; text overlaps (cafeteria); only show session names when cafeteria ≥ 70% screen width; remove green border; remove 'THE SKELD' and dot; cafeteria tap → zoom transition + blurred session picker; map size must not reset when exiting settings; shorten room names (CT, elec, comms); rooms more spaced out." → All implemented: cover-zoom initial centered on cafeteria, centered clamp + 30% overscroll margin, name threshold, zoom-then-blur picker, `MapViewState` hoisted above navigation, 1980×1340 map with 14 short-labelled rooms.
6. **Theme replacement + extras**: "think of other ideas other than among us spaceship and office; too boring" → offered 6 themes (wizard academy, beehive, metro, coral reef, cyberpunk, diner); user picked **train network inspired by Singapore MRT**, plus asked for: **Settings picker** between cubicle office / Among Us spaceship / train network; fix among-us downward drag (overscroll); **app icon + rename**; **GitHub-ready** (.git/.gitignore/README); deploy subagents for speed.
7. Current request: export this detailed report.

## 3. Environment facts (verified on this Mac)

| Item | Value |
|---|---|
| Repo | `/Users/dev/Projects/claude-pulse` |
| Tailscale IP | `100.x.y.z` |
| Server port | `8765` (env `CLAUDE_PULSE_HOST`, `CLAUDE_PULSE_PORT`) |
| State dir | `~/.claude-pulse/` (`token` 0600, `queues.json`, `server.log`) |
| Claude Code | v2.1.358, binary `/Users/dev/.local/bin/claude`, model `deepseek-v4.1-flash` via `ANTHROPIC_BASE_URL=https://opencode.ai/inference/anthropic` (in `~/.claude/settings.json` `env`) |
| Node | v26.15.1 at `/Users/dev/.nvm/versions/node/v26.15.1/bin/node` |
| Hosts | No tmux. LaunchAgent `~/Library/LaunchAgents/com.henry.claude-pulse.plist` installed and running (`launchctl kickstart -k gui/$(id -u)/com.henry.claude-pulse` restarts it). Global hooks installed in `~/.claude/settings.json` (backup `settings.json.bak-claude-pulse`). |
| Android build | `JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home`, `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools` (platforms android-35, build-tools 35.0.0). No Android Studio. Gradle wrapper 8.9, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01. `local.properties` has sdk.dir. |
| APK | `android/app/build/outputs/apk/debug/app-debug.apk` (install: phone Wireless debugging → `adb pair`/`adb connect`, `adb install -r …`). No phone was attached to adb during development, so **on-device visual/UX verification was never done** — this is the biggest open risk. |
| Remote Control | Claude Code's built-in mobile Remote Control is unavailable on non-Anthropic endpoints (OpenCode gateway), so a custom app was necessary. |

## 4. Architecture

### Server modules (`server/src/`, zero npm deps, Node built-ins only)

| File | Role |
|---|---|
| `server.mjs` | Entry: env config, token load/create, wires modules, poll loop every 2 s (agents refresh → snapshot → notify SSE; flushes queues), caffeinate manager while busy/pending, SIGTERM cleanup. Prints token only to TTY (log-safe message otherwise). |
| `auth.mjs` | `loadOrCreateToken` (32 bytes hex, 0600), `isAuthorized` (Bearer or `token` cookie, timing-safe), `isLocalRequest` (loopback or bind IP), `startupTokenMessage`. |
| `transcript.mjs` | **Only module that parses Claude Code JSONL transcripts** (internal format, may change on upgrade). Extracts title, customTitle (`type:"custom-title"` lines), cwd, activity items (kinds: `user` prompts, `text`, `thought`, `tool`, `result`), usage totals (deduped per `message.id` but all content blocks from split response lines kept), context tokens (last response input+cache), startedAt/turnStartedAt/lastActivity. Skips sidechain lines and `isMeta` lines; ignores partial trailing lines. `maxActivity: 0` skips accumulating activity. |
| `agents.mjs` | `listAgents()` runs `claude agents --json` (pid/cwd/status/waitingFor/name/sessionId), returns [] on error; `findTranscript(sessionId)` searches `~/.claude/projects/*/<id>.jsonl`. |
| `actions.mjs` | `ActionStore`: pending permission/question actions with resolvers + timeout; `resolve(id, body)` validates (permission: allow/deny; question: answers object keyed by exact question texts with non-empty string values). No decision on timeout (`null`). |
| `queue.mjs` | `PromptQueue`: per-session prompt FIFO, persisted atomically to `queues.json` (when `file` passed). |
| `resume.mjs` | `spawnResume`: spawns `claude -p --resume <id> --permission-mode <mode>` with prompt on **stdin** (no flag injection), cwd = session cwd, tracks phone turns (`phoneTurns` set → `isPhoneTurn`). |
| `registry.mjs` | `Registry`: merges agents list, hook registrations (context_window normalized to number from `{context_window_size}`), transcripts (cached by mtime+size), pending actions, queues, phone turns. Produces `Session` snapshots (office window = agent/pending/queue/phoneTurn/recent ≤30 min; `session(id)` also returns archived; `archive()` lists non-office transcripts). Title priority: transcript `customTitle` → agent `name` → first-prompt title → id prefix. `cwd(id)` checks hooks → summaries → agents. `isBusy(id)` = busy or waiting. `activeCount()` for caffeinate. |
| `http.mjs` | `createServer(deps)`: routes below; SSE broadcast with 100 ms debounce + heartbeat; hook waiters; queue flush logic; local-only guard on `/hook/*`; token on all other routes. |
| `hooks/post.mjs` + `permission-request.mjs` / `question.mjs` / `stop.mjs` | Thin stdin→HTTP proxies: POST stdin JSON to server, print server's 200 body if non-empty, exit 0; any error/timeout → silent exit 0 (Claude falls back to normal prompt). Timeouts 290 s (permission/question) and 2 s (stop event), under 300 s hook timeouts in settings. |
| `install-hooks.mjs` | `node install-hooks.mjs install|uninstall [--settings path]`: merges global hooks (`PermissionRequest`, `PreToolUse` matcher `AskUserQuestion`, `Stop`), idempotent, backup `.bak-claude-pulse`, preserves unrelated hooks. |
| `launchd/com.henry.claude-pulse.plist`, `install.sh` | LaunchAgent (RunAtLoad, KeepAlive, env, logs to `~/.claude-pulse/server.log`), install/uninstall script. |
| `test/*.test.mjs` | 46 `node:test` tests (transcript, auth, agents, actions, queue, registry, http, hooks). Run: `cd server && node --test test/` → 46/46 pass. |

### HTTP contract

- **Phone routes** (require `Authorization: Bearer <token>` or `Cookie: token=<token>`; 401 otherwise):
  - `GET /health` → `{ok:true}`
  - `GET /api/state` → `{sessions:[Session]}` (activity last 20)
  - `GET /api/stream` → SSE: `event: state` + full snapshot on connect and on any change; `: ping` heartbeat every 15 s
  - `GET /api/sessions/:id` → Session with last 200 activity items (works for archived sessions too)
  - `GET /api/archive` → `{sessions:[{id,title,cwd,project,lastActivity}]}` newest first, max 50
  - `POST /api/sessions/:id/decision` `{actionId, decision?:"allow"|"deny", answers?:Record<string,string>}` → 200 / 400 invalid / 404 unknown-or-expired
  - `POST /api/sessions/:id/prompt` `{text}` → `{queued:boolean, id?:string}`; queues if agent busy/waiting, pending action, active phone turn or non-empty queue; else spawns now; 404 unknown session; 409 if cwd unknown
  - `DELETE /api/sessions/:id/queue/:qid` → 204 / 404
- **Hook routes** (no token; accepted only if socket remote address is loopback or the bind IP; else 403):
  - `POST /hook/permission-request` (hook stdin JSON) → waits up to ActionStore waitMs (280 s). Allow: `{"hookSpecificOutput":{"hookEventName":"PermissionRequest","decision":{"behavior":"allow"}}}`; deny: `{...,"decision":{"behavior":"deny","message":"Denied from phone","interrupt":false}}`; timeout: phone turn → deny with message "No response from phone within 5 minutes"; interactive → 204 empty (Claude shows terminal prompt).
  - `POST /hook/question` (hook stdin JSON with `tool_input.questions`) → answer: `{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"allow","updatedInput":{"questions":<original>,"answers":{...}}}}`; timeout phone turn → PreToolUse deny with reason; interactive → 204.
  - `POST /hook/event` (Stop hook) → registers hook session metadata; `Stop` triggers queue flush; 204.
- **Session JSON**: `{id,title,cwd,project,status:"working"|"waiting"|"idle",waitingFor,activity:[{at,kind,text,tool?,error?}],usage:{input,output,cacheRead,cacheWrite},context:{tokens,window:number|null},startedAt,turnStartedAt,lastActivity,pending:[Pending],queue:[{id,text,createdAt}]}`.
  - Pending permission: `{id,sessionId,kind:"permission",toolName,toolInput,createdAt,expiresAt}`.
  - Pending question: `{id,sessionId,kind:"question",questions:[{question,header,options:[{label,description}],multiSelect}],createdAt,expiresAt}`.

### Claude Code hook/CLI facts relied on (verified against docs v2.1.358 and live tests)

- `PermissionRequest` hook fires when a tool needs permission; stdin includes `session_id`, `transcript_path`, `cwd`, `tool_name`, `tool_input`, `permission_mode`, `model`, `context_window` (object `{context_window_size}` in practice — normalized). Default timeout 600 s, configurable per hook.
- `PreToolUse` matcher `AskUserQuestion` can answer by returning `permissionDecision:"allow"` + `updatedInput` containing the original `questions` plus `answers` keyed by exact question text (multi-select = labels joined `", "`, free text = raw string). Confirmed live: `toolUseResult.answers` matched the phone's answer.
- `claude agents --json` lists live sessions with pid/cwd/sessionId/name/status/waitingFor.
- `claude -p --resume <id> --permission-mode <mode>` with prompt on stdin appends to the same transcript and runs hooks with the same session id. Verified live: prompt delivered ("resumed-ok"), permission inside a resumed turn approved through hooks, follow-up transcript growth. AskUserQuestion inside a `-p --resume` turn was **not verified** (docs say headless `-p` may need a permission host) — open risk.
- Renamed sessions are stored in transcripts as `{"type":"custom-title","customTitle":"..."}` records (and `claude agents --json` `name`); the first user message is only the auto title.
- Live E2E verification performed earlier: Bash `touch` allow → ran; deny → blocked; interactive AskUserQuestion answered via hook → `Which color do you pick? = Red`; phone prompt resumed session; permission inside phone-resumed turn approved (temporarily installed global hooks then uninstalled; later hooks installed for real).

### Android app (`android/app/src/main/java/com/henry/claudepulse/`)

| File | Role |
|---|---|
| `MainActivity.kt` | Single-activity Compose. `WindowCompat.setDecorFitsSystemWindows(false)`, dark status-bar icons, root `Column(statusBarsPadding)` with `SpaceDark` background (no coloured border now). `ClaudePulseApp`: `Repository`, remembers `screen` (`"office"`, `"session:<id>"`, `"archive"`, `"settings"`), `themeKey` persisted, `spaceshipState`/`metroState` (`MapViewState`) hoisted so pan/zoom survives navigation. Office routes by `AppTheme.fromKey(themeKey)` to `CubicleOfficeScreen` / `OfficeScreen` (Among Us) / `MetroOfficeScreen`. Notification deep-link extra `"sessionId"`. Requests POST_NOTIFICATIONS on API 33+. |
| `SettingsStore.kt` | SharedPreferences `"claude_pulse"`: `serverUrl` (default `http://100.x.y.z:8765`), `token`, `themeKey` (default `"metro"`). `normalizeBaseUrl`. `enum AppTheme` (METRO / SPACESHIP / CUBICLES with key/label/blurb/fromKey). |
| `Models.kt` | `@Serializable` `Snapshot`, `Session`, `Activity`, `Usage`, `ContextInfo`, `Pending` (flat: id, sessionId, kind, toolName, toolInput JsonElement?, questions, createdAt, expiresAt), `Question`, `Option`, `QueuedPrompt`, `ArchiveEntry`, `ArchiveResponse`, `PromptResponse`, `AppJson` (ignoreUnknownKeys). `visiblePending()` filters to permission + non-empty question kinds. |
| `Answers.kt` | `buildAnswers(questions, picks, other)` (Other text overrides; multi-select joined in option order `", "`), `canSubmit` (requires questions non-empty & all answered). |
| `Sse.kt` | `SseReader` line parser for SSE events. |
| `Api.kt` | OkHttp REST + `openStream()` SSE call; `decisionJson()`; `ApiException(code, message)`; `health`, `state`, `session`, `archive`, `decision`, `prompt`, `deleteQueued`. |
| `Repository.kt` | `StateFlow<Snapshot?>` + `StateFlow<String>` connection (`connecting`/`live`/`reconnecting`/`offline: msg`/`disconnected`/`no token`); SSE loop with backoff 2→15 s; `stop()`/`reset()`; suspend action wrappers. |
| `MonitorService.kt` | Foreground service (`dataSync`), channels `pending` (HIGH) / `ongoing` (LOW); holds SSE via Repository; notifies per session with pending action via `visiblePending`, `setOnlyAlertOnce(true)`, deep link PendingIntent; cancels stale tracked ids; starts only if token non-blank. |
| `ui/Theme.kt` | Among Us dark palette + `CrewColors` (12 crew colors) + `crewColorFor(id)` + `ClaudePulseTheme` (darkColorScheme). |
| `ui/AmongUs.kt` | Shared helpers: `MAP_W=1980`, `MAP_H=1340`, `RoomDef`, `ROOMS` (14 rooms with short labels CAFE, MED, U.ENG, L.ENG, REACT, CT, ELEC, STOR, ADMIN, O2, NAV, WEAP, SHLD, COMMS), `CAFETERIA`, `CORRIDORS` (17 segments), `roomIdFor(session)` (idle/waiting → cafeteria; working → deterministic task room by id hash), `PlacedCrew`, `crewPlacements(sessions)` (cafeteria ring around table; others grid), `prettyPath` (`/Users/dev` → `~`), `activitySummary`, `groupEnd(activity, userIndex)`, `activityLabel`, `contrastText`. |
| `ui/SkeldMap.kt` | Among Us theme: `MapViewState` (zoom/pan/inited), `SkeldMap` composable (cover-zoom initial centered on cafeteria, pan/zoom gestures with 30% overscroll margin clamp, focus animation on room tap (420 ms FastOutSlowInEasing) then `onFocusSettled`, animate back when focus cleared, tap hit-test rooms, starfield `drawSpace`, ship rendering with corridor/room/props/crewmate/labels; session labels only when Cafeteria width on screen ≥ 72% of viewport). |
| `ui/OfficeScreen.kt` | Among Us screen wrapper: `SkeldMap`, floating top-right Archive/Settings buttons (connection warning only if not live; no title/dot), empty message, hint, room picker overlay after zoom (blur 18 dp behind, scrim + card listing crewmates with color dot, title, prettyPath, status). |
| `ui/Metro.kt` | Singapore MRT data: `MrtLine` + `MRT_LINES` (NS/EW/NE/CC/DT/TE with real-ish colors), `MrtStation` + `MRT_STATIONS` (22: 21 regular incl. interchanges + `BISHAN DEPOT` isDepot), `METRO_W=2000`, `METRO_H=1300`, `METRO_ZONE_W=440`, `MRT_EDGES`, `metroStationFor`, `PlacedTrain`, `metroPlacements`. |
| `ui/MetroMap.kt` | `MetroMap(...)` mirrors SkeldMap: navy dot-grid background, colored line strokes with dark underlay, station pills with line-code badges + names, trains per session (crewColorFor) with working jitter/speed lines/green signal/task bar, waiting flashing red "!" + amber door light, idle parked at depot with Zzz; labels shown when `zoom*density ≥ 0.55`; same focus animation / overscroll clamp / station tap (`onStationTap`). |
| `ui/MetroOfficeScreen.kt` | Metro screen wrapper (my integration): `MetroMap` + same header overlay + zoom→blur station picker ("CODE · NAME", "Pick a train"). |
| `ui/CubicleOffice.kt` | Cubicile office theme built by subagent: `CubicleStyle`/`cubicleStyleFor(id)` (accessory 0..7, wall 0..5, desk 0..3, floor 0..2, accent 0..4, 2 distinct items 0..7), `cubicleCols(n, portrait)`, `CubicleOfficeScreen` — full-screen grid of exactly N cubicles (weighted rows), warm palette, orange Claude mascot with accessories/desk items/animations, per-cell overlays (title, `prettyPath`, status, elapsed, tokens). |
| `ui/SessionScreen.kt` | Dark-themed session detail: crew-colored title bar, Back; info card (prettyPath cwd, status, turn/session elapsed ticking); pending permission cards (red "EMERGENCY — needs approval", pretty JSON, Approve green / Deny); question cards (yellow, radio/checkbox, Other field, Submit via buildAnswers/canSubmit); token stats + context bar; "Command history" list: `user` items as right-aligned bubbles in crew color + "Expand/Collapse thoughts & commands" toggle for group (`groupEnd`), other items collapsed by default with one-line `activitySummary` and ▸/▾ toggle to full text (take 6000); queued prompts; **pinned bottom `PromptBar`** (outside the scrolling list) with queue list, dark OutlinedTextField, Send, feedback line ("Sent to Claude"/"Queued for next turn"/error; failed send restores draft). |
| `ui/ArchiveScreen.kt` | Dark, crew-color dot list; fetch with Retry; tap → session screen (archived sessions now load and can be prompted). |
| `ui/SettingsScreen.kt` | Dark settings: **Theme section** (radio list of AppTheme with labels/blurbs, calls onTheme), **Server section** (URL + token with Show/Hide, Save, Test connection, Enable/Disable monitoring). |
| `ui/Time.kt` | `parseIso`, `formatClock`, `compact(n)` (1.2k/3.4M), `formatElapsed(ms)`. |
| `res/` | `xml/network_security_config.xml` allows cleartext only for `100.x.y.z`; adaptive launcher icon: `mipmap-anydpi-v26/ic_launcher(.round).xml` → `@color/ic_launcher_background` (#0B1F3A) + `drawable/ic_launcher_foreground.xml` (white train, green stripe, line dots); `strings.xml` `app_name = "Claude Pulse"`; manifest icon/roundIcon wired, MonitorService declared `foregroundServiceType="dataSync"`. |
| Tests | `app/src/test/...`: ModelsTest, AnswersTest (+VisiblePendingTest), SseTest, DecisionBodyTest, BaseUrlTest, OfficeStyleTest replaced by `AmongUsTest` (room/placement/path/groupEnd/summary), `MetroTest` (9), `CubicleTest` (3). Total 33/33 passing. |

### Interaction flows

- **Permission prompt**: Claude calls hook → `permission-request.mjs` POSTs to server (waits) → server creates pending, pushes SSE → app shows card/notification → user taps Approve/Deny → `POST /api/sessions/:id/decision` → server returns hook JSON → Claude proceeds or denies. No answer in 280 s: interactive → empty (terminal prompt); phone turn → explicit deny.
- **AskUserQuestion**: same, via PreToolUse hook; answers map returned as `updatedInput.answers`.
- **Phone prompt**: Send → `POST /api/sessions/:id/prompt`. If busy/waiting/pending/queued → in `queues.json` (flushed on Stop hook, on resume exit, or poll tick). Otherwise spawn `claude -p --resume` detached with prompt on stdin. Resumed turns fire hooks so their approvals/questions also reach the phone. UI notes "Sent turns run detached — your terminal won't mirror them."
- **Notifications**: foreground MonitorService holds SSE; high-importance notification per session with visible pending action; tapping opens that session via intent extra.
- **Map theme flow**: tap occupied room/station → camera animates to it → `onFocusSettled` → map blurred, picker card lists sessions in that place → tap session → detail; dismiss/back animates camera back. Empty places do nothing.
- **Map view persistence**: `MapViewState` remembered in `ClaudePulseApp` (separate instances for spaceship and metro) so navigating to Settings/Archive/Session and back keeps zoom/pan.

## 5. Iteration history / bugs fixed

1. **Design + plans**: grilling → design doc `docs/superpowers/specs/2026-12-25-claude-pulse-design.md`, plans `docs/superpowers/plans/2026-12-25-claude-pulse-server.md` and `-android.md` (builder check done; decisions recorded).
2. **Server build (TDD)**: transcript adapter → auth → agents → actions → queue/resume → registry → http/SSE → hooks/installer → launchd.
3. **Live E2E**: found & fixed `context_window` object shape (`{context_window_size}`) — normalized to number; verified allow/deny/AskUserQuestion/resume/phone-turn-permission.
4. **Android v1**: gradle scaffold, models, api/repo, settings, office canvas, session screen, archive, MonitorService. Fixed: duplicate Color name, missing formatters, test imports.
5. **Whole-branch review (fresh opus reviewer)** found Critical/Important issues; fixed with RED→GREEN tests:
   - Critical: transcript dedupe by `message.id` dropped blocks when one response spans several lines → now dedupe blocks by signature per id while still summing usage once.
   - `session(id)` used office-window filter → archived sessions 404'd; now `includeOutside` fetch works; prompt to archived works.
   - `cwd()` ignored agent cwd → spawn ENOENT; fixed + 409 guard.
   - Token printed into launchd log on fresh install → only printed to TTY.
   - Prompt queue lost on restart → persisted `queues.json`.
   - Unknown pending `kind` rendered as answerable question → `visiblePending` filter + `canSubmit` false for empty questions.
   - Notifications re-alerting every snapshot → `setOnlyAlertOnce(true)`; stale/unknown pending filtered.
   - Repository reset when token blank; draft restored on failed send; archive Retry; token Show/Hide.
   - Agent status `waiting` treated as busy; `isMeta` top-level; `maxActivity:0` slice bug; installer missing-settings crash.
   - Deferred minors list recorded (MonitorService `posted` in-memory; monitoring flag not synced; malformed JSON → 500; no Connection: close; Android 15 6h dataSync limit; no device verification).
6. **UI overhaul 1**: mascot cubicles with accessories/animation; pinned prompt bar; diagnosed phone prompt issue = prompt box below fold (server verified working).
7. **Among Us overhaul**: Skeld map/crewmates/user prompts/custom titles/prettyPath/expandable history/dark theme/top border. Server added `user` activity + `custom-title`.
8. **Map fixes**: cover zoom, centered clamp + later 30% overscroll margin, name threshold, zoom-blur picker, persisted MapViewState, short labels, spaced ship. Web lookup of Skeld was blocked (Cloudflare/empty DDG) so map drawn from knowledge.
9. **Current**: MRT theme + cubicle theme + theme picker + icon + rename to "Claude Pulse" + README/.gitignore + among-us drag fix, built with 3 parallel subagents (metro, cubicle, icon/readme) and integrated by me.

## 6. Setup / commands

```bash
# server tests (46)
cd /Users/dev/Projects/claude-pulse/server && node --test test/

# android tests (33) + build APK
cd /Users/dev/Projects/claude-pulse/android && \
  JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ANDROID_HOME=/opt/homebrew/share/android-commandlinetools \
  ./gradlew testDebugUnitTest assembleDebug --console=plain

# install hooks globally (already installed on this Mac)
node /Users/dev/Projects/claude-pulse/server/install-hooks.mjs install   # uninstall to remove

# server LaunchAgent (already installed/running)
bash /Users/dev/Projects/claude-pulse/server/install.sh install          # uninstall to stop
launchctl kickstart -k gui/$(id -u)/com.henry.claude-pulse                 # restart after server code changes

# install app on phone (Wireless debugging on)
adb connect <phone-ip>:<port>
adb install -r /Users/dev/Projects/claude-pulse/android/app/build/outputs/apk/debug/app-debug.apk
```

Token: `~/.claude-pulse/token` (mode 0600). In app: Settings → URL `http://100.x.y.z:8765`, paste token, Test connection, Enable monitoring (allow notifications, exempt from battery optimization), pick Theme. Phone must have Tailscale VPN on.

## 7. Known limitations / open items / next steps for the next model

**Never verified visually on a device** (no phone attached to adb during any iteration): all three themes' art/layout/label spacing/zoom feel, the MRT map's tap hit boxes (estimated from name length), train/crewmate crowding when many sessions share a place, blur/picker timing, notification look, IME + prompt bar interaction. First priority: get the APK onto the phone and iterate on feedback/screenshots.

**Functional risks / gaps:**
- `AskUserQuestion` inside a phone-sent `-p --resume` turn is untested/unverified (may need a permission host flag).
- Resuming a session whose terminal is still open can lose messages per Claude docs (user accepted; serialized + UI note).
- Transcript JSONL is internal and may change across Claude Code upgrades; only `transcript.mjs` parses it.
- MRT map: with >6–9 sessions on one station, extra train rows clamp at top edge and may overlap; station pill widths in tap test are estimated.
- Deferred minors (from review): MonitorService `posted` set in-memory (stale notifications after service kill); Settings `monitoring` flag is local UI state and not synced; service doesn't notice token cleared while running; malformed JSON body → 500 not 400; hook responses omit `Connection: close`; Android 15 6-hour `dataSync` foreground limit / OEM battery savers; Settings toggle state.
- Mac sleep / Tailscale down at login → unreachable; caffeinate only while sessions busy/pending.
- Hooks are global: every Claude session on this Mac that prompts waits up to 280 s for the phone then falls back to terminal (interactive) or denies (phone turn); installed live now, so be aware while coding on the Mac (e.g., ask permissions in another session minimally).

**Likely next steps:**
1. Install on phone, screenshot each theme, tune label sizes/positions/overlap, zoom thresholds, picker animation, status bar inset.
2. Verify AskUserQuestion in phone-sent turns; if unavailable, try CLI permission-host flag or document limitation.
3. Optional polish: train movement along lines between stations (currently jitter at assigned station), sound/haptics, bold MRT line-map styling, per-theme default favicon/icon switching, lint/CI (none set up), GitHub remote + push (repo currently local only), LICENSE if made public.
4. Consider adding CI workflow (server `node --test`, Android `./gradlew testDebugUnitTest`) — not yet added; `.gitignore`/README are Git-ready already.

## 8. Theme ideas considered (for reference)

Wizard Academy tower, Beehive & garden, Metro/train network (chosen), Coral reef aquarium, Cyberpunk hacker den, Overcooked diner kitchen. User rejected "Among Us spaceship" and "office cubicles" as boring on their own but asked to keep all three selectable.

## 9. User interaction preferences

- Asked to be grilled thoroughly during design; afterwards delegated decisions ("I'll choose the recommended option for whatever question you ask me").
- Wants honesty about unverified things; dislikes fake precision (no dollar cost), wants full paths with `~`, session names matching Mac Claude Code, own prompts visible, collapsible thoughts/commands, pinned prompt input, panel style matching theme, and generous spacing on maps.
- Requested subagents for parallel work; this project's final UI themes were built by parallel subagents with contracts defined by the coordinator.

---

## 10. Post-report update: Minimal UI (current default)

After this report was written, the user asked to drop the cartoonish visuals: "just create a simple ui… clean and minimalist, with animations". Implementation (this repo now):

- `SettingsStore.kt`: added `AppTheme.MINIMAL("minimal", "Minimal", "Clean session list with subtle motion — no cartoons")`, made it the default (`themeKey` default and `fromKey` fallback). Settings theme picker auto-lists it via `AppTheme.entries`; the other three themes remain selectable.
- `ui/MinimalTheme.kt`: `MinimalTheme` — neutral dark palette (`#0F1115` background, `#171A20` surface, `#8AB4F8` single accent, `#E88B8B` error) via `darkColorScheme` tokens; `AppThemeWrapper(theme, content)` selects MinimalTheme for MINIMAL and `ClaudePulseTheme` otherwise. `ClaudePulseApp` wraps its whole navigation in `AppThemeWrapper`, so Settings/Archive adapt to the selected theme's color scheme where they use tokens (they still hardcode some dark constants).
- `ui/MinimalHome.kt`: `MinimalHomeScreen` — typography-driven session list: TopAppBar with "Sessions" + `ConnectionLine` (Crossfade + pulsing dot), staggered `AnimatedVisibility` fade/slide card entrance, `animateItemPlacement` for list order, `animateContentSize` cards, pulsing status dots, animated context progress bar (`animateFloatAsState`), "needs you" chip, breathing empty-state dot, 1s elapsed ticker. Cards show title, `prettyPath(cwd)`, status, elapsed, in/out tokens, context bar.
- `ui/MinimalSessionScreen.kt` (built by subagent): neutral detail screen with the same functionality as `SessionScreen` — pending permission/question cards, token/context stats, activity history with `user` bubbles + collapsed/expandable thought/command rows, pinned prompt bar with queue — styled with `MaterialTheme.colorScheme` tokens and restrained animations (AnimatedVisibility, animateFloatAsState, pulsing dot, animateItemPlacement), no cartoon copy or art.
- `MainActivity.kt`: office routing now has `AppTheme.MINIMAL → MinimalHomeScreen`; session routing uses `MinimalSessionScreen` when MINIMAL, else the existing themed `SessionScreen`.
- README updated with Minimal as default.

Everything else (server contract, hooks, SSE, queue, resume, notifications, tests) is unchanged. The existing cartoon themes are untouched and still reachable in Settings — no code deleted.

## 11. Post-report update: rename to Claude Pulse, minimal icon, consistency pass

- App renamed from "Claude Pulse" to **"Claude Pulse"** (`strings.xml` app_name; README title). Launcher foreground redrawn as a minimalist soft-blue pulse ring + center dot (`#8AB4F8`) on `#0F1115`; `colors.xml` background updated.
- Thinking is explicitly separate from steps: new pure helper `stepIndices(activity, userIndex)` (AmongUs.kt, tested in `StepIndicesTest`) returns only non-`thought` indices after a user prompt. The per-prompt "Show steps/Hide steps" toggle in both `MinimalSessionScreen` and `SessionScreen` now expands/collapses only commands/results/text; `thought` rows stay collapsed by default and expand individually (label now "Thinking").
- Theme consistency: `SettingsScreen` and `ArchiveScreen` rewritten to use `MaterialTheme.colorScheme` tokens instead of hardcoded Among Us `CrewCyan`/`PanelDark`/etc. — fixes green/cyan accents on Settings buttons ("Back", "Show", "Test connection", radios, "Disable monitoring") and makes Settings/Archive match the active theme (Minimal neutral dark by default). Archive dots use `onSurfaceVariant` instead of per-session crew colors.
- `MainActivity`: status-bar strip background now comes from the selected theme (`MaterialTheme.colorScheme.background`) inside `AppThemeWrapper` rather than hardcoded `SpaceDark`; the wrapper now owns the root `Column` with `statusBarsPadding`.
- Tests still green (Android 34 unit tests incl. new StepIndicesTest, server 46); APK rebuilt.

## 12. Post-report update: single Liquid Glass theme

- All alternate themes removed: deleted `AmongUs.kt`, `SkeldMap.kt`, `OfficeScreen.kt`, `Metro.kt`, `MetroMap.kt`, `MetroOfficeScreen.kt`, `CubicleOffice.kt`, `SessionScreen.kt`, `Theme.kt`, plus their tests (`AmongUsTest`, `MetroTest`, `CubicleTest`). Shared text/history helpers moved to `ui/ActivityText.kt` with `ActivityTextTest.kt`.
- `SettingsStore.kt`: `AppTheme` enum and `themeKey` removed. `SettingsScreen` theme picker removed. `MainActivity` now always routes to `MinimalHomeScreen` / `MinimalSessionScreen` wrapped in `MinimalTheme` with an `AuroraBackground` behind the whole app (root scaffold background transparent, status-bar strip follows the theme).
- `ui/Glass.kt` added (Liquid Glass design system): `AuroraBackground` (slow drifting blue/violet/teal radial blobs), `GlassSurface` (translucent white vertical gradient, gradient rim border, top specular highlight, spring press-scale when clickable), `GlassButton` (Primary gradient / Secondary glass / Danger styles, spring press + glow), `GlassTextButton`, `glassFieldColors()` (transparent glass text fields), `LiquidProgress` (animated gradient bar with moving sheen), plus palette tokens `GlassBg/GlassAccent/GlassAccent2/GlassTeal/GlassDanger/GlassText/GlassMuted`.
- `MinimalHome`, `SettingsScreen`, `ArchiveScreen` and `MinimalSessionScreen` restyled onto glass components and transparent backgrounds so the aurora shows through.

README updated accordingly (single Liquid Glass UI).
