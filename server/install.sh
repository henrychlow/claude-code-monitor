#!/bin/bash
set -euo pipefail
MODE="${1:-install}"
SRC="/Users/dev/Projects/claude-code-monitor/server/launchd/com.henry.claude-office.plist"
DST="$HOME/Library/LaunchAgents/com.henry.claude-office.plist"
UID_NUM="$(id -u)"
mkdir -p "$HOME/.claude-office" "$HOME/Library/LaunchAgents"
case "$MODE" in
  install)
    cp "$SRC" "$DST"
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
