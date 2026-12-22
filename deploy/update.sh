#!/usr/bin/env bash
# Pull the latest code from GitHub, re-flash the UNO if its sketch changed, restart.
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
git -C "$REPO" pull --ff-only
"$REPO/pi/.venv/bin/pip" install -q -r "$REPO/pi/requirements.txt"
sudo systemctl stop armadrillo-gateway armadrillo-camera
"$REPO/deploy/flash_uno.sh" --if-changed
sudo systemctl start armadrillo-gateway armadrillo-camera
echo "updated and restarted"
