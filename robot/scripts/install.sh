#!/usr/bin/env bash
# Install on Raspberry Pi OS Bookworm (Pi 5). Run from anywhere:
#   robot/scripts/install.sh
# Needs the whole repository: the engine is imported from Mapping/.
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
RUN_AS="${SUDO_USER:-$USER}"
[[ -f "$REPO/Mapping/Localization/engine.py" ]] || { echo "Mapping/ is missing" >&2; exit 1; }
[[ "$REPO" != *" "* ]] || { echo "repository path must not contain spaces" >&2; exit 1; }

sudo apt-get update
sudo apt-get install -y python3-venv python3-lgpio python3-picamera2 i2c-tools
sudo raspi-config nonint do_i2c 0
sudo usermod -aG gpio,i2c,video,dialout "$RUN_AS"

# --system-site-packages exposes the apt-only lgpio and picamera2.
python3 -m venv --system-site-packages "$REPO/robot/.venv"
"$REPO/robot/.venv/bin/pip" install -r "$REPO/robot/requirements.txt"
mkdir -p "$REPO/robot/logs" "$REPO/robot/state"

for unit in robot-gateway robot-camera; do
    sed -e "s|@REPO@|$REPO|g" -e "s|@USER@|$RUN_AS|g" "$REPO/robot/scripts/$unit.service" |
        sudo tee "/etc/systemd/system/$unit.service" >/dev/null
done
sudo systemctl daemon-reload
sudo systemctl enable --now robot-gateway.service robot-camera.service
echo "Installed. Logs: journalctl -u robot-gateway -f"
echo "Next: sudo ARMADILLO_PSK=... $REPO/robot/scripts/setup_hotspot.sh"
