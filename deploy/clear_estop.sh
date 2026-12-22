#!/usr/bin/env bash
# Clear the ESTOP latch. Local only (shell on the robot); no network command can.
# Check that the robot is safe to move first.
set -euo pipefail

pid="$(systemctl show -p MainPID --value armadrillo-gateway 2>/dev/null || echo 0)"
if [[ "$pid" == "0" || -z "$pid" ]]; then
    pid="$(pgrep -f -- '^[^ ]*python[0-9.]* (-u )?-m armadrillo( |$)' | head -n1 || true)"
fi
[[ -n "$pid" ]] || { echo "gateway is not running" >&2; exit 1; }
sudo kill -USR1 "$pid"
echo "ESTOP clear requested (pid $pid)"
