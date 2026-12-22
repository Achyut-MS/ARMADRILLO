#!/usr/bin/env bash
# One-time setup on Raspberry Pi OS Bookworm (Pi 4). Needs internet.
#
#   git clone <repo url> ~/Armadrillo_UNO && cd ~/Armadrillo_UNO && git checkout uno
#   ARMADRILLO_PSK='choose-a-password' deploy/install.sh
#
# After this, plugging in the Pi is enough: the UNO sketch is flashed, the hotspot
# and the robot start by themselves at every boot.
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUN_AS="${SUDO_USER:-$USER}"
[[ "$REPO" != *" "* ]] || { echo "repository path must not contain spaces" >&2; exit 1; }
PSK="${ARMADRILLO_PSK:-}"
(( ${#PSK} >= 8 )) || { echo "set ARMADRILLO_PSK (hotspot password, 8+ characters)" >&2; exit 1; }

sudo apt-get update
sudo apt-get install -y git curl python3-venv python3-lgpio python3-picamera2 i2c-tools network-manager
sudo raspi-config nonint do_i2c 0
sudo usermod -aG gpio,i2c,video,dialout "$RUN_AS"

# --system-site-packages exposes the apt-only lgpio and picamera2.
python3 -m venv --system-site-packages "$REPO/pi/.venv"
"$REPO/pi/.venv/bin/pip" install -r "$REPO/pi/requirements.txt"
mkdir -p "$REPO/pi/logs" "$REPO/pi/state"

if ! command -v arduino-cli >/dev/null; then
    curl -fsSL https://raw.githubusercontent.com/arduino/arduino-cli/master/install.sh |
        sudo BINDIR=/usr/local/bin sh
fi
arduino-cli core update-index
arduino-cli core install arduino:avr

for unit in armadrillo-flash armadrillo-gateway armadrillo-camera; do
    sed -e "s|@REPO@|$REPO|g" -e "s|@USER@|$RUN_AS|g" "$REPO/deploy/$unit.service" |
        sudo tee "/etc/systemd/system/$unit.service" >/dev/null
done
sudo systemctl daemon-reload
sudo systemctl enable armadrillo-flash armadrillo-gateway armadrillo-camera

sudo ARMADRILLO_PSK="$PSK" "$REPO/deploy/setup_hotspot.sh" || echo "hotspot setup failed: run deploy/setup_hotspot.sh" >&2
sudo systemctl start armadrillo-flash || true
sudo systemctl start armadrillo-gateway armadrillo-camera
echo "Installed. Logs: journalctl -u armadrillo-gateway -f"
