# Claude Pulse

Monitor and steer Claude Code sessions running on your Mac from an Android phone over Tailscale.

The phone shows a live view of your sessions in a single minimalist **Liquid Glass** UI: a clean list of session cards floating over a slowly drifting aurora backdrop, with translucent frosted panels, specular rims, spring press animations and animated gradient progress bars. (The earlier map themes — cubicles, Among Us spaceship, Singapore MRT — were removed.)

Tap a session to open its detail screen: command history with your prompts plus expandable thoughts and tool commands, token and context-fill stats, elapsed time, pending approvals (approve/deny), `AskUserQuestion` prompts (pick options, multi-select, free text), and a pinned prompt box with a queue for follow-up turns. A foreground service streams events and posts notifications.

## Layout

```
server/    Zero-dependency Node 26 server (hooks, transcript tail, SSE, token auth, prompt queue, resume spawner)
android/   Kotlin + Jetpack Compose app (minSdk 26, compileSdk 35, package com.henry.claudepulse)
docs/      Design spec and implementation plans
```

## How it works

- Global hooks in `~/.claude/settings.json` intercept `PermissionRequest` and `PreToolUse(AskUserQuestion)` and block until the phone answers (280 s, then terminal fallback for interactive sessions / explicit deny for phone-sent turns).
- The server reads `~/.claude/projects/*/*.jsonl` transcripts and polls `claude agents --json` for live sessions.
- Phone prompts are queued and run with `claude -p --resume <session-id> --output-format stream-json` (prompt on stdin); queued prompts persist in `~/.claude-pulse/queues.json`. Each phone turn also opens a live Terminal window on the Mac tailing the turn log (`~/.claude-pulse/turns/*.log`), so you can watch Claude work from the computer; set `CLAUDE_PULSE_SHOW_TERMINAL=0` to disable the window.
- The app holds an SSE stream in a foreground service for notifications.
- Server binds only to the Mac's Tailscale IP (default `<tailscale-ip>:8765`); all phone routes need the shared token from `~/.claude-pulse/token` as `Authorization: Bearer <token>` (cookies are not accepted). Hook routes are accepted only from local addresses and also require the same bearer token, which the hook scripts read from `~/.claude-pulse/token`; browser `Origin`/`Referer` requests to hook routes are rejected.

## Setup

Requirements: macOS, Node 26, Claude Code, Tailscale; for the app: JDK 17 and Android SDK (`platforms/android-35`, `build-tools/35.0.0`).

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

Hook routes now require `Authorization: Bearer <token>` in addition to the local-address check. `server/hooks/post.mjs` reads the token from `~/.claude-pulse/token` (mode `0600`; `CLAUDE_PULSE_STATE_DIR` is honored) and sends it automatically, so no token is stored in `~/.claude/settings.json`. Existing installed hook commands point at the updated scripts and keep working once the new server is running with the token file; re-run `node server/install-hooks.mjs install` once to refresh/migrate hook entries (it idempotently replaces both legacy and current paths). If you call a hook route manually, pass `Authorization: Bearer $(cat ~/.claude-pulse/token)` and no browser `Origin`/`Referer` header.

## Configuration (server env vars)

| Variable | Default |
|---|---|
| `CLAUDE_PULSE_HOST` | `$(tailscale ip -4)` |
| `CLAUDE_PULSE_PORT` | `8765` |
| `CLAUDE_PULSE_STATE_DIR` | `~/.claude-pulse` |
| `CLAUDE_PULSE_PROJECTS_DIR` | `~/.claude/projects` |
| `CLAUDE_PULSE_CLAUDE_BIN` | `~/.local/bin/claude` |

## App icon

The launcher icon is an adaptive vector icon (no PNG assets): a soft-blue pulse ring with a center dot (`#8AB4F8`) on the neutral dark `#0F1115` background. It is defined in `android/app/src/main/res/drawable/ic_launcher_foreground.xml`, `android/app/src/main/res/values/colors.xml` and `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher*.xml`. 
## Notes / Decisions

- Native Android app instead of a PWA: plain HTTP to the tailnet IP is already encrypted by Tailscale's WireGuard tunnel, and a foreground service replaces Web Push.
- Token is generated once into `~/.claude-pulse/token` (mode `0600`, state dir `0700`); empty token files fail startup loudly and loose permissions are repaired on load. The token is never printed to non-TTY logs and never committed to the repo. `queues.json`, turn logs and `.command` files are `0600`.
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
