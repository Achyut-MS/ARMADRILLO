#!/usr/bin/env bash
# Compiles and runs the host tests and the Python cross-check. Needs g++ and the
# ArduinoJson library (arduino-cli lib install ArduinoJson).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
json="${ARDUINOJSON_DIR:-$HOME/Arduino/libraries/ArduinoJson/src}"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
g++ -std=c++17 -Wall -Wextra -I"$here/../wroom_main" -I"$json" "$here/test_core.cpp" -o "$out/test_core"
"$out/test_core"
python3 "$here/crosscheck.py" "$out/test_core"
