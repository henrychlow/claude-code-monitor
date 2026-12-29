#!/bin/bash
set -euo pipefail
umask 077
MODE="${1:-install}"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
SRC="$SCRIPT_DIR/launchd/com.henry.claude-pulse.plist"
DST="$HOME/Library/LaunchAgents/com.henry.claude-pulse.plist"
UID_NUM="$(id -u)"
STATE_DIR="$HOME/.claude-pulse"
LOG_FILE="$STATE_DIR/server.log"
mkdir -p "$STATE_DIR" "$HOME/Library/LaunchAgents"
chmod 700 "$STATE_DIR"
case "$MODE" in
  install)
    NODE_BIN="${CLAUDE_PULSE_NODE_BIN:-$(command -v node || true)}"
    [ -n "$NODE_BIN" ] || { echo "node not found on PATH" >&2; exit 1; }
    PORT="${CLAUDE_PULSE_PORT:-8765}"
    case "$PORT" in
      ''|*[!0-9]*) echo "invalid CLAUDE_PULSE_PORT: $PORT" >&2; exit 1 ;;
    esac
    if [ "$PORT" -lt 1 ] || [ "$PORT" -gt 65535 ]; then
      echo "invalid CLAUDE_PULSE_PORT: $PORT" >&2
      exit 1
    fi
    HOST="${CLAUDE_PULSE_HOST:-}"
    if [ -n "$HOST" ]; then
      case "$HOST" in
        0.0.0.0|::|\[::\]|\*) echo "refusing wildcard CLAUDE_PULSE_HOST: $HOST" >&2; exit 1 ;;
      esac
      if ! [[ "$HOST" =~ ^[A-Za-z0-9][A-Za-z0-9.:_-]*$ ]]; then
        echo "invalid CLAUDE_PULSE_HOST: $HOST" >&2
        exit 1
      fi
    fi
    if [ -f "$LOG_FILE" ]; then
      chmod 600 "$LOG_FILE" 2>/dev/null || true
      LOG_SIZE="$(wc -c < "$LOG_FILE" | tr -d ' ')"
      if [ "${LOG_SIZE:-0}" -ge 5242880 ]; then
        mv -f "$LOG_FILE" "$LOG_FILE.1"
      fi
    fi
    python3 -I - "$SRC" "$DST" "$NODE_BIN" "$PROJECT_DIR/server/src/server.mjs" "$HOST" "$PORT" "$(dirname "$NODE_BIN"):$HOME/.local/bin:/opt/homebrew/bin:/usr/bin:/bin:/usr/sbin:/sbin" "$LOG_FILE" <<'PY'
import sys
from xml.sax.saxutils import escape
src, dst, node, server, host, port, path, log = sys.argv[1:9]
s = open(src).read()
host_env = ""
if host:
    host_env = "    <key>CLAUDE_PULSE_HOST</key>\n    <string>" + escape(host) + "</string>\n"
for k, v in {
    "__NODE_BIN__": escape(node),
    "__SERVER_MJS__": escape(server),
    "__HOST_ENV__": host_env,
    "__PORT__": escape(port),
    "__PATH__": escape(path),
    "__LOG__": escape(log),
}.items():
    s = s.replace(k, v)
tmp = dst + ".tmp"
open(tmp, "w").write(s)
import os
os.replace(tmp, dst)
PY
    chmod 600 "$DST"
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
