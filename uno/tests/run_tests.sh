#!/usr/bin/env bash
# Compiles and runs the hardware-free UNO logic on a PC.
set -euo pipefail
cd "$(dirname "$0")"
g++ -std=c++17 -Wall -Wextra -Werror -o /tmp/armadrillo_uno_tests test_protocol.cpp
/tmp/armadrillo_uno_tests
