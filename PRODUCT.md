# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Primary user: a solo developer monitoring and steering their own Claude Code sessions running on their Mac, from their Android phone over Tailscale while away from the desk. Confirmed: this is a personal single-user tool, not a multi-user or team product.

## Product Purpose

Claude Pulse makes Claude Code sessions on the Mac remotely observable and controllable from an Android phone. Two co-equal jobs (user-confirmed "Both equal"):
1. **Stay unblocked remotely** — answer permission prompts and AskUserQuestion multiple-choice prompts, and send follow-up prompts (immediately or queued) without being at the desk.
2. **Situational awareness** — see what each session is doing (activity history including the user's own prompts, collapsed thinking/tool steps), token burn and context fill, elapsed time, and pending actions.

Success: the user can leave the Mac working and handle approvals, questions, and steering from the phone over the tailnet, while understanding progress and token usage at a glance.

## Positioning

A personal, self-hosted mobile control plane for Claude Code that works with third-party model gateways (where Anthropic's built-in Remote Control is unavailable): Claude Code hooks + local session JSONL transcripts are the data source, phone prompts run via `claude -p --resume`, and phone turns stream into one live Terminal window per session on the Mac (later prompts continue in the same window) so computer and phone stay in sync. No cloud relay, no accounts.

## Operating Context

- Mac (macOS) running Claude Code (including via custom `ANTHROPIC_BASE_URL` gateways), Node 26, Tailscale; server installed as a launchd LaunchAgent bound to the Mac's Tailscale IP, with global Claude Code hooks installed in `~/.claude/settings.json`.
- Android phone with Tailscale VPN on; APK sideloaded with adb (debug-signed); foreground service holds SSE for notifications.
- State lives locally in `~/.claude-pulse/` (token, queue, host/port, turn logs); the phone is configured with the server URL and shared token pasted in Settings.
- User cares about watching phone-prompted turns on the Mac too, token/context visibility, and their own prompts appearing in history.

## Capabilities and Constraints

Confirmed capabilities:
- Live session list (status, elapsed, token totals, context fill, pending count) with SSE updates and foreground notifications.
- Session detail: own prompts grouped with expandable thinking/tool/result steps (collapsed by default; "Expand all" per prompt), token and context stats, elapsed time, approve/deny permission cards, AskUserQuestion answer UI (single, multi-select, Other), pinned prompt bar with queue.
- Hooks: `PermissionRequest`, `PreToolUse(AskUserQuestion)`, `Stop`; 280 s answer window (terminal fallback for interactive sessions; explicit deny for phone-sent turns); local-only, bearer-authenticated hook routes and a loopback/Tailscale/`*.ts.net` host allowlist on the hook client.
- Phone prompts queued (cap 50 per session) and run with `claude -p --resume` (+ stream-json, never `bypassPermissions`), with one live Terminal tail window per session on the Mac (reused across turns, reopened if closed); archive of older sessions; persisted queues survive restarts and pause spawning while agent discovery is stale.
- Single minimalist UI theme ("Claude Pulse"); app package `com.henry.claudepulse`, version 1.2.0.

Confirmed durable constraints:
- Single-user, self-hosted on the Mac; no cloud relay or accounts; Android client connects only over Tailscale.
- Local Claude Code hooks + transcripts are the source of truth (transcript JSONL is an internal format; parsing isolated).
- Debug-signed sideload APK (not Play Store).
- Personal data hygiene: no personal IPs/paths/tokens committed to the public repository.

Open / not in scope (confirmed not planned now): multi-host (Linux/Windows) support, Play Store distribution, multi-user support. `AskUserQuestion` inside phone-sent `-p --resume` turns remains unverified.

## Brand Commitments

- Product/app name: **Claude Pulse** (everything — folder, package, service label, docs — named Claude Pulse; no legacy theme names).
- Aesthetic commitment chosen by the user: clean, minimalist "Liquid Glass" styling with subtle, restrained animations; no cartoonish/map themes.
- Voice: plain, neutral, factual (no cute copy in UI).

## Evidence on Hand

- Working Android app + Node server in this repository (`README.md`, `docs/PROJECT-REPORT.md`, `docs/superpowers/specs + plans`).
- Live-tested flows: permission allow/deny, AskUserQuestion answers, phone prompt resume, live stream-json turn log, notifications state.
- 100 server tests (`node --test`), 35 Android unit tests; debug APK at `android/app/build/outputs/apk/debug/app-debug.apk`. No design mockups or marketing assets exist.

## Product Principles

1. Both jobs are co-equal: unblocking the session and seeing what it's doing/token burn each get first-class treatment.
2. Never silently lose or mislead: failed sends restore the draft, unanswered prompts fall back safely, phone turns are visibly mirrored on the Mac.
3. Tailnet-only and self-hosted: no third-party relays, tokens stay local, no personal data in the public repo.
4. Local truth: derive everything from Claude Code's own hooks and session data; keep the server dependency-free and the phone a thin client.
5. Quiet by default, legible at a glance: status, cost, and what needs attention should read instantly on a phone.

## Accessibility & Inclusion

No specific standard or user need has been established. Practical constraints: phone use happens with one hand while away from the desk; respects system status-bar and navigation insets and the dark theme; 48dp minimum touch targets; wraps button/text-action labels and stacks stats at large font scales; collapses the prompt bar helper line and queue depth in short/IME layouts; honours Android's Remove animations setting (animator duration scale 0) with static or short-fade fallbacks while keeping state and colour feedback.
