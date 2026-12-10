#!/usr/bin/env python3
"""Connect to a running robot gateway, print packets, and optionally send commands.

    python -m robot.scripts.bringup.client_check --host 10.42.0.1 --port 8080
"""

from __future__ import annotations

import argparse
import json
import socket
import sys
import time
from typing import Optional


def run_client_check(
    host: str,
    port: int,
    commands: list[str],
    wait_s: float = 1.5,
) -> tuple[bool, list[dict]]:
    packets: list[dict] = []
    with socket.create_connection((host, port), timeout=5.0) as sock:
        sock.settimeout(0.5)
        for seq, cmd in enumerate(commands):
            pkt = {
                "v": 1,
                "type": "command",
                "sequence": seq,
                "timestamp_ms": time.time_ns() // 1_000_000,
                "command": cmd,
            }
            sock.sendall((json.dumps(pkt) + "\n").encode("utf-8"))

        deadline = time.monotonic() + wait_s
        reader = sock.makefile("r", encoding="utf-8")
        while time.monotonic() < deadline:
            try:
                line = reader.readline()
            except socket.timeout:
                continue
            if not line:
                break
            pkt = json.loads(line)
            packets.append(pkt)
            print(f"RX {pkt}")
    return len(packets) > 0, packets


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Check live gateway connection and packet stream.")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--wait-s", type=float, default=1.5)
    parser.add_argument("--cmd", action="append", default=["STOP"], help="command(s) to send")
    args = parser.parse_args(argv)

    try:
        ok, packets = run_client_check(args.host, args.port, args.cmd, wait_s=args.wait_s)
    except OSError as error:
        print(f"FAIL  Gateway connection error ({args.host}:{args.port}): {error}")
        return 1

    if not ok:
        print("FAIL  Connected to gateway, but received 0 packets.")
        return 1
    print(f"PASS  Received {len(packets)} packet(s) from {args.host}:{args.port}.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
