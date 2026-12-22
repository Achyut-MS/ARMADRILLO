#!/usr/bin/env bash
# Compile the UNO sketch and upload it from the Pi. No laptop needed.
#
#   deploy/flash_uno.sh              always flash
#   deploy/flash_uno.sh --if-changed flash only if the sketch changed since the last flash
#                                    (used at boot; exits 0 when no UNO is plugged in)
#
# The gateway holds the serial port, so stop it first (deploy/update.sh does).
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SKETCH="$REPO/uno/armadrillo_uno"
FQBN="arduino:avr:uno"
STATE="$REPO/pi/state/uno.sha"
mode="${1:-}"

hash="$(cat "$SKETCH"/* | sha256sum | cut -d' ' -f1)"
if [[ "$mode" == "--if-changed" && -f "$STATE" && "$(cat "$STATE")" == "$hash" ]]; then
    echo "UNO sketch unchanged, not flashing"
    exit 0
fi

port="$(arduino-cli board list | awk '/arduino:avr:uno/ {print $1; exit}')"
[[ -n "$port" ]] || port="$(ls /dev/ttyACM* 2>/dev/null | head -n1 || true)"
if [[ -z "$port" ]]; then
    echo "no UNO found on USB, not flashing" >&2
    [[ "$mode" == "--if-changed" ]] && exit 0
    exit 1
fi

echo "flashing $SKETCH to $port"
arduino-cli compile --fqbn "$FQBN" "$SKETCH"
arduino-cli upload --fqbn "$FQBN" -p "$port" "$SKETCH"
mkdir -p "$(dirname "$STATE")"
echo "$hash" > "$STATE"
echo "UNO flashed"
