#!/usr/bin/env bash
# Check boot-time GPIO pull/level state on all 8 DRV8833 motor IN pins.
# GPIO5 and GPIO6 commonly default high at boot on Raspberry Pi 5; fit 10k
# pull-down resistors on motor IN lines and keep the kill switch open until
# robot-gateway is running.
set -euo pipefail

MOTOR_PINS=(12 5 13 6 18 16 19 20)

if ! command -v pinctrl >/dev/null 2>&1; then
    echo "FAIL  pinctrl command not found (run on Raspberry Pi 5 OS)" >&2
    exit 1
fi

echo "Checking boot GPIO states for motor pins: ${MOTOR_PINS[*]}"
output="$(pinctrl get "${MOTOR_PINS[@]}" 2>&1)" || {
    echo "FAIL  pinctrl get failed: $output" >&2
    exit 1
}

echo "$output"
high_pins=()
while IFS= read -r line; do
    if [[ "$line" =~ ([0-9]+):.*(\|\ hi|pu) ]]; then
        pin="${BASH_REMATCH[1]}"
        high_pins+=("$pin")
        echo "WARN  GPIO$pin is pulled high / driven hi at boot ($line)"
    fi
done <<< "$output"

if (( ${#high_pins[@]} > 0 )); then
    echo "FAIL  Pins pulled high at boot: ${high_pins[*]} (GPIO5 & GPIO6 commonly default high — fit 10k pull-downs and keep kill switch pressed until gateway starts)"
    exit 1
fi

echo "PASS  All motor GPIO pins are low/safe at boot."
