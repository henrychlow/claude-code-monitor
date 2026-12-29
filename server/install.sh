#!/bin/bash
set -euo pipefail
MODE="${1:-install}"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
SRC="$SCRIPT_DIR/launchd/com.henry.claude-pulse.plist"
DST="$HOME/Library/LaunchAgents/com.henry.claude-pulse.plist"
UID_NUM="$(id -u)"
mkdir -p "$HOME/.claude-pulse" "$HOME/Library/LaunchAgents"
chmod 700 "$HOME/.claude-pulse"
case "$MODE" in
  install)
    NODE_BIN="${CLAUDE_PULSE_NODE_BIN:-$(command -v node || true)}"
    [ -n "$NODE_BIN" ] || { echo "node not found on PATH" >&2; exit 1; }
    TS_BIN="$(command -v tailscale || true)"
    [ -n "$TS_BIN" ] || TS_BIN="/Applications/Tailscale.app/Contents/MacOS/Tailscale"
    HOST="${CLAUDE_PULSE_HOST:-$("$TS_BIN" ip -4 2>/dev/null | head -1 || true)}"
    [ -n "$HOST" ] || HOST="127.0.0.1"
    python3 -I - "$SRC" "$DST" "$NODE_BIN" "$PROJECT_DIR/server/src/server.mjs" "$HOST" "$(dirname "$NODE_BIN"):$HOME/.local/bin:/opt/homebrew/bin:/usr/bin:/bin:/usr/sbin:/sbin" "$HOME/.claude-pulse/server.log" <<'PY'
import sys
src, dst, node, server, host, path, log = sys.argv[1:8]
s = open(src).read()
for k, v in {"__NODE_BIN__": node, "__SERVER_MJS__": server, "__HOST__": host, "__PATH__": path, "__LOG__": log}.items():
    s = s.replace(k, v)
open(dst, "w").write(s)
PY
    launchctl bootout "gui/$UID_NUM" "$DST" 2>/dev/null || true
    launchctl bootstrap "gui/$UID_NUM" "$DST"
    echo "installed: $DST"
    ;;
  uninstall)
    launchctl bootout "gui/$UID_NUM" "$DST" 2>/dev/null || true
    rm -f "$DST"
    echo "uninstalled"
    ;;
  *)
    echo "usage: install.sh install|uninstall"
    exit 2
    ;;
esac
