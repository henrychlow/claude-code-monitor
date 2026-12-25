# Claude Pulse

Monitor and steer Claude Code sessions running on your Mac from an Android phone over Tailscale.

The phone shows a live view of your sessions in one of four themes you pick in **Settings**. **Minimal** is the default: a clean list of session cards with neutral colors and subtle animations. The other three are pannable map themes:

- **Minimal** (default) — typography-driven session list and detail screens, tiny status dots, animated progress bars, expand-in transitions, no cartoons.
- **Cubicles** — an office floor of cubicles, one per live session (working = typing, waiting = bouncing with a red `!`, idle = `z Z`).
- **Among Us spaceship** — the sessions as crewmates moving around a spaceship.
- **Train network** — a Singapore-MRT-inspired network: working sessions do their tasks at stations, idle sessions sit at depots, and waiting sessions are flagged for attention.

Tap a session (or a place → session picker on the map themes) to open its detail screen: command history with your prompts plus expandable thoughts and tool commands, token and context-fill stats, elapsed time, pending approvals (approve/deny), `AskUserQuestion` prompts (pick options, multi-select, free text), and a pinned prompt box with a queue for follow-up turns. A foreground service streams events and posts notifications.

## Layout

```
server/    Zero-dependency Node 26 server (hooks, transcript tail, SSE, token auth, prompt queue, resume spawner)
android/   Kotlin + Jetpack Compose app (minSdk 26, compileSdk 35, package com.henry.claudeoffice)
docs/      Design spec and implementation plans
```

## How it works

- Global hooks in `~/.claude/settings.json` intercept `PermissionRequest` and `PreToolUse(AskUserQuestion)` and block until the phone answers (280 s, then terminal fallback for interactive sessions / explicit deny for phone-sent turns).
- The server reads `~/.claude/projects/*/*.jsonl` transcripts and polls `claude agents --json` for live sessions.
- Phone prompts are queued and run with `claude -p --resume <session-id>` (prompt on stdin); queued prompts persist in `~/.claude-office/queues.json`.
- The app holds an SSE stream in a foreground service for notifications.
- Server binds only to the Mac's Tailscale IP (default `100.x.y.z:8765`); all phone routes need the shared token from `~/.claude-office/token`. Hook routes are accepted only from local addresses.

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

# start the server at login (LaunchAgent) + auto caffeinate while sessions are active
bash server/install.sh install            # undo: bash server/install.sh uninstall

# install the app (enable Wireless debugging on the phone first)
adb pair <phone-ip>:<port>
adb connect <phone-ip>:<port>
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is built to `android/app/build/outputs/apk/debug/app-debug.apk` (application id `com.henry.claudeoffice`).

In the app: **Settings** → Server URL `http://100.x.y.z:8765`, paste the token from `~/.claude-office/token`, **Test connection**, pick a theme, **Enable monitoring** (allow notifications; exempt the app from battery optimization). Keep the Tailscale VPN on.

## Configuration (server env vars)

| Variable | Default |
|---|---|
| `CLAUDE_OFFICE_HOST` | `100.x.y.z` |
| `CLAUDE_OFFICE_PORT` | `8765` |
| `CLAUDE_OFFICE_STATE_DIR` | `~/.claude-office` |
| `CLAUDE_OFFICE_PROJECTS_DIR` | `~/.claude/projects` |
| `CLAUDE_OFFICE_CLAUDE_BIN` | `/Users/dev/.local/bin/claude` |

## App icon

The launcher icon is an adaptive vector icon (no PNG assets): a soft-blue pulse ring with a center dot (`#8AB4F8`) on the neutral dark `#0F1115` background. It is defined in `android/app/src/main/res/drawable/ic_launcher_foreground.xml`, `android/app/src/main/res/values/colors.xml` and `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher*.xml`. The app was previously called Claude Metro (train theme) and Claude Office.

## Notes / Decisions

- Native Android app instead of a PWA: plain HTTP to the tailnet IP is already encrypted by Tailscale's WireGuard tunnel, and a foreground service replaces Web Push.
- Token is generated once into `~/.claude-office/token` (mode `0600`) and never printed to non-TTY logs; it is never committed to the repo.
- Theme is a purely visual layer over the same session data; switch it any time in Settings without restarting monitoring.
- No dollar-cost estimate — only tokens (input/output/cache read/write) and context fill.
- Only `server/src/transcript.mjs` parses transcript JSONL; that format is internal to Claude Code and may change on upgrades.
- Hook timeout is 300 s in settings; the server waits 280 s.

## Known limitations

- `AskUserQuestion` inside a phone-sent (`claude -p --resume`) turn is not verified; approvals inside such turns work.
- Resuming a session whose terminal is still open can lose messages (Claude Code docs); the app warns, and the server serializes runs per session.
- Nothing works while the Mac is asleep or Tailscale is off; Android 15's 6-hour `dataSync` foreground-service limit and OEM battery savers can stop monitoring.
- Global hooks mean every Claude Code session on the Mac waits up to ~5 min on prompted permissions when the phone does not answer, then falls back to the terminal prompt.
