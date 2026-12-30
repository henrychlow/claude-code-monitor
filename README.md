# Claude Pulse

Monitor and steer Claude Code sessions running on your Mac from an Android phone over Tailscale.

The phone shows a live view of your sessions in a single minimalist **Liquid Glass** UI: a clean list of session cards floating over a slowly drifting aurora backdrop, with translucent frosted panels, specular rims, spring press animations and animated gradient progress bars. (The earlier map themes — cubicles, Among Us spaceship, Singapore MRT — were removed.)

Tap a session to open its detail screen: command history with your prompts plus expandable thoughts and tool commands, token and context-fill stats, elapsed time, pending approvals (approve/deny), `AskUserQuestion` prompts (pick options, multi-select, free text), and a pinned prompt box with a queue for follow-up turns. A foreground service streams events and posts notifications.

## Layout

```
server/    Zero-dependency Node 26 server (hooks, transcript tail, SSE, token auth, prompt queue, resume spawner)
android/   Kotlin + Jetpack Compose app (minSdk 26, compileSdk 35, package com.henry.claudepulse)
docs/      Design system and historical notes/plans
```

## How it works

- Global hooks in `~/.claude/settings.json` intercept `PermissionRequest` and `PreToolUse(AskUserQuestion)` and block until the phone answers (280 s, then terminal fallback for interactive sessions / explicit deny for phone-sent turns).
- The server reads `~/.claude/projects/*/*.jsonl` transcripts and polls `claude agents --json` for live sessions.
- Phone prompts are queued per session (capped at 50; a full queue returns HTTP 429) and run with `claude -p --resume=<session-id> --permission-mode <mode> --output-format stream-json --verbose` (prompt on stdin); queued prompts persist in `~/.claude-pulse/queues.json`. Phone turns append to a stable per-session log (`~/.claude-pulse/turns/*.log`) shown in one live Terminal window per session on the Mac, so later prompts continue in the same window instead of opening a new one each time; closing the window makes the next prompt reopen it. Set `CLAUDE_PULSE_SHOW_TERMINAL=0` to disable the window.
- The app holds an SSE stream in a foreground service for notifications.
- Server binds to `CLAUDE_PULSE_HOST` when set, otherwise the Mac's Tailscale IPv4 (`tailscale ip -4`, including the Tailscale app path), falling back to `127.0.0.1`; wildcard bind hosts are refused. `install.sh` no longer bakes the Tailscale IP into the LaunchAgent (set `CLAUDE_PULSE_HOST` explicitly to override). All phone routes need the shared token from `~/.claude-pulse/token` as `Authorization: Bearer <token>` (cookies are not accepted). Hook routes are accepted only from loopback or local bind-address interfaces, require the same bearer token (read by the hook scripts from `~/.claude-pulse/token`), and reject browser `Origin`/`Referer` headers. Hook scripts only contact allowlisted hosts (loopback, Tailscale CGNAT/IPv6, `*.ts.net`); invalid or poisoned host/port values send nothing.

## Setup

Requirements: macOS, Node 26, Claude Code, Tailscale; for the app: JDK 17 and Android SDK (`platforms/android-35`, `build-tools/35.0.0`). On a non-standard Node install, set `CLAUDE_PULSE_NODE_BIN` to that Node binary before running the installer/hook installer.

```bash
# server tests
cd server && node --test test/

# Android unit tests + debug APK
cd android && JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ANDROID_HOME=/opt/homebrew/share/android-commandlinetools \
  ./gradlew testDebugUnitTest assembleDebug

# install hooks globally for all Claude Code sessions on this Mac
node server/install-hooks.mjs install     # undo: node server/install-hooks.mjs uninstall
# upgrading from a pre-hook-auth version: re-run install once (see Hook auth migration below)

# start the server at login (LaunchAgent) + auto caffeinate while sessions are active
bash server/install.sh install            # undo: bash server/install.sh uninstall

# install the app (enable Wireless debugging on the phone first)
adb pair <phone-ip>:<port>
adb connect <phone-ip>:<port>
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is built to `android/app/build/outputs/apk/debug/app-debug.apk` (application id `com.henry.claudepulse`).

In the app: **Settings** → Server URL `http://<tailscale-ip>:8765`, paste the token from `~/.claude-pulse/token`, **Test connection**, **Enable monitoring** (allow notifications; exempt the app from battery optimization). Keep the Tailscale VPN on.

### Hook auth migration

Hook routes now require `Authorization: Bearer <token>` in addition to the local-address check. `server/hooks/post.mjs` reads the token from `$CLAUDE_PULSE_STATE_DIR/token` (default `~/.claude-pulse/token`, mode `0600`) and sends it automatically, so no token is stored in `~/.claude/settings.json`. After upgrading, make sure the new server has created that token file and re-run `node server/install-hooks.mjs install` once: it backs up `~/.claude/settings.json` to `.bak-claude-pulse` and idempotently replaces legacy and current hook entries (existing commands that already point at the updated repo scripts keep working once the new server is running). The hook client only connects to loopback, Tailscale (`100.64.0.0/10`, `fd7a:115c:a1e0::/48`), or `*.ts.net` hosts; an invalid host/port or unreachable/redirecting server sends nothing so Claude falls back to its normal flow, while an HTTP error from the server (for example a rejected token) becomes an explicit deny for permission/question hooks. If you call a hook route manually, pass `Authorization: Bearer $(cat ~/.claude-pulse/token)` and no browser `Origin`/`Referer` header.

## Configuration (server env vars)

| Variable | Default |
|---|---|
| `CLAUDE_PULSE_HOST` | `tailscale ip -4` (or the Tailscale app binary), falling back to `127.0.0.1`; wildcard hosts are refused |
| `CLAUDE_PULSE_PORT` | `8765` |
| `CLAUDE_PULSE_STATE_DIR` | `~/.claude-pulse` |
| `CLAUDE_PULSE_PROJECTS_DIR` | `~/.claude/projects` |
| `CLAUDE_PULSE_CLAUDE_BIN` | `~/.local/bin/claude` |
| `CLAUDE_PULSE_SHOW_TERMINAL` | enabled; set `0` to disable the live Terminal window |
| `CLAUDE_PULSE_NODE_BIN` | installer only: `node` on `PATH` for `install.sh`; current Node executable for `install-hooks.mjs` |

`install.sh` writes `CLAUDE_PULSE_HOST` (only when explicitly set), `CLAUDE_PULSE_PORT` and `PATH` into the LaunchAgent plist; add any other variables to the plist yourself when running under launchd.

## App icon

The launcher icon is an adaptive vector icon (no PNG assets): a Signal Blue (`#7FB3FF`) pulse ring with a center dot on the Midnight Ink (`#070A12`) background. It is defined in `android/app/src/main/res/drawable/ic_launcher_foreground.xml`, `android/app/src/main/res/values/colors.xml` and `android/app/src/main/res/mipmap-anydpi/ic_launcher*.xml`.

## Notes / Decisions

- Native Android app instead of a PWA: plain HTTP to the tailnet IP is already encrypted by Tailscale's WireGuard tunnel, and a foreground service replaces Web Push.
- Token is generated once into `~/.claude-pulse/token` (mode `0600`, state dir `0700`); empty token files fail startup loudly and loose permissions are repaired on load. The token is never printed to non-TTY logs and never committed to the repo. `queues.json` and turn logs are `0600`; executable `.command` turn launchers are `0700`, and turn logs/launchers older than 7 days are pruned when the next phone turn starts.
- Prompt queues are capped at 50 per session; a full queue returns HTTP 429. `POST /api/sessions/<id>/prompt` accepts an `Idempotency-Key` header (also `X-Idempotency-Key` or body `idempotencyKey`) to return the cached response for duplicate retries for 5 minutes instead of enqueueing/spawning twice.
- Hook permissions/transcripts are validated: `permission_mode` is allowlisted, `transcript_path` must stay under `CLAUDE_PULSE_PROJECTS_DIR`, and `cwd` must be an existing directory. Phone-triggered turns never pass `--permission-mode bypassPermissions` (they fall back to `default` so approvals stay visible on the phone).
- If `claude agents --json` fails, the server keeps the last known agent list and pauses queued/direct spawning until a fresh probe succeeds; queued prompts remain persisted and visible instead of being lost.
- No dollar-cost estimate — only tokens (input/output/cache read/write) and context fill.
- Only `server/src/transcript.mjs` parses transcript JSONL; that format is internal to Claude Code and may change on upgrades.
- Hook timeout is 300 s in settings; the server waits 280 s.

## Known limitations

- `AskUserQuestion` inside a phone-sent (`claude -p --resume`) turn is not verified; approvals inside such turns work.
- Resuming a session whose terminal is still open can lose messages (Claude Code docs); the app warns, and the server serializes runs per session.
- Nothing works while the Mac is asleep or Tailscale is off; Android 15's 6-hour `dataSync` foreground-service limit and OEM battery savers can stop monitoring.
- Global hooks mean every Claude Code session on the Mac waits up to ~5 min on prompted permissions when the phone does not answer, then falls back to the terminal prompt.
