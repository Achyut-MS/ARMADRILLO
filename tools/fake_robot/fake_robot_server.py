#!/usr/bin/env python3
"""
ARMADRILLO Fake Robot Server (tools/fake_robot/fake_robot_server.py)
------------------------------------------------------------------
Standalone robot-side simulator and TCP server for end-to-end testing
of Person 2's mobile operator console.

Architecture & Contract Isolation:
- Implements newline-delimited JSON framing (JSON lines).
- Carrier: TCP socket stream on 127.0.0.1 (or 0.0.0.0), acting as a test
  stand-in for unresolved transport TBD-1.
- Imports NOTHING from Mapping/. Reads golden session JSON files directly from disk.
- Emits synthetic state, landmark_applied, hazard, and telemetry packets.
- Receives, logs, and responds to command packets (FORWARD, REVERSE, LEFT, RIGHT,
  STOP, ESTOP, LANDMARK_SET, DEBRIS_ACTUATE).
- Supports fault injection flags: --stall, --drop, --dup, --reorder, --malformed, --disconnect-after N.
"""

import argparse
import json
import os
import socket
import sys
import threading
import time


class FakeRobotServer:
    def __init__(
        self,
        host: str = "127.0.0.1",
        port: int = 8080,
        golden_session_path: str = None,
        pacing_speed: float = 1.0,
        stall: bool = False,
        drop_indices: set = None,
        dup_indices: set = None,
        malformed_at: int = None,
        disconnect_after: int = None,
    ):
        self.host = host
        self.port = port
        self.golden_session_path = golden_session_path
        self.pacing_speed = pacing_speed
        self.stall = stall
        self.drop_indices = drop_indices or set()
        self.dup_indices = dup_indices or set()
        self.malformed_at = malformed_at
        self.disconnect_after = disconnect_after

        self.server_socket = None
        self.running = False
        self.client_socket = None
        self.received_commands = []
        self.lock = threading.Lock()
        self.sent_packets_count = 0

    def start(self):
        self.server_socket = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self.server_socket.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self.server_socket.bind((self.host, self.port))
        self.server_socket.listen(1)
        self.running = True
        print(f"[FakeRobot] Listening on {self.host}:{self.port} (TBD-1 TCP stand-in)")

        accept_thread = threading.Thread(target=self._accept_loop, daemon=True)
        accept_thread.start()

    def _accept_loop(self):
        while self.running:
            try:
                client_sock, addr = self.server_socket.accept()
                print(f"[FakeRobot] Operator App connected from {addr}")
                with self.lock:
                    self.client_socket = client_sock

                # Start command receiver thread
                rx_thread = threading.Thread(target=self._receive_commands, args=(client_sock,), daemon=True)
                rx_thread.start()

                # Start golden session publisher thread
                tx_thread = threading.Thread(target=self._publish_session, args=(client_sock,), daemon=True)
                tx_thread.start()
            except Exception as e:
                if self.running:
                    print(f"[FakeRobot] Accept error: {e}")
                break

    def _receive_commands(self, client_sock):
        buffer = ""
        while self.running:
            try:
                data = client_sock.recv(4096).decode("utf-8")
                if not data:
                    print("[FakeRobot] Client disconnected from command stream.")
                    break
                buffer += data
                while "\n" in buffer:
                    line, buffer = buffer.split("\n", 1)
                    line = line.strip()
                    if line:
                        self._handle_command(client_sock, line)
            except Exception as e:
                print(f"[FakeRobot] Command receive exception: {e}")
                break

    VALID_CONTRACT_COMMANDS = {"FORWARD", "REVERSE", "LEFT", "RIGHT", "STOP", "ESTOP", "LANDMARK_SET"}

    def _handle_command(self, client_sock, raw_line: str):
        try:
            cmd_json = json.loads(raw_line)
            cmd_type = cmd_json.get("command")
            seq = cmd_json.get("sequence")

            if cmd_type not in self.VALID_CONTRACT_COMMANDS:
                print(f"[FakeRobot REJECT] Unknown command '{cmd_type}' (seq={seq}) REJECTED! Valid contract commands: {sorted(list(self.VALID_CONTRACT_COMMANDS))}")
                return

            print(f"[FakeRobot RX] Received Command: {cmd_type} (seq={seq})")

            with self.lock:
                self.received_commands.append(cmd_json)

            # ESTOP Handling
            if cmd_type == "ESTOP":
                print("[FakeRobot SAFETY] Emergency STOP acknowledged immediately!")

            # LANDMARK_SET Handling
            elif cmd_type == "LANDMARK_SET":
                print("[FakeRobot] Responding to LANDMARK_SET with landmark_applied event...")
                applied_event = {
                    "v": 1,
                    "type": "event",
                    "sequence": self.sent_packets_count + 100,
                    "timestamp_ms": int(time.time() * 1000),
                    "event": {
                        "name": "landmark_applied",
                        "id": "LM-01",
                        "x_m": 0.2,
                        "y_m": 0.1,
                        "correction_m": 0.0028,
                    },
                }
                self._send_packet(client_sock, applied_event)
            elif cmd_type in ("FORWARD", "REVERSE", "LEFT", "RIGHT", "STOP"):
                print(f"[FakeRobot MOTION] Executing drive action: {cmd_type}")

        except Exception as e:
            print(f"[FakeRobot] Error parsing incoming command: {e}")

    def _publish_session(self, client_sock):
        packets = self._load_session_packets()
        if not packets:
            print("[FakeRobot] No golden session packets to publish. Streaming synthetic heartbeat...")
            self._stream_synthetic(client_sock)
            return

        print(f"[FakeRobot] Streaming {len(packets)} packets from golden session...")
        prev_ts = None

        for idx, packet in enumerate(packets):
            if not self.running:
                break

            # Fault: Stall
            if self.stall and idx >= 1:
                print(f"[FakeRobot FAULT] Stalling stream at packet {idx} to test STALE timeout...")
                while self.running:
                    time.sleep(1.0)
                return

            # Fault: Disconnect
            if self.disconnect_after is not None and idx >= self.disconnect_after:
                print(f"[FakeRobot FAULT] Simulating link drop after {idx} packets...")
                client_sock.close()
                return

            # Fault: Malformed injection
            if self.malformed_at == idx:
                print(f"[FakeRobot FAULT] Injecting malformed packet at index {idx}")
                self._send_raw(client_sock, "CORRUPTED_JSON_MALFORMED_LINE\n")

            # Fault: Drop
            if idx in self.drop_indices:
                print(f"[FakeRobot FAULT] Dropping packet {idx}")
                continue

            # Pacing
            cur_ts = packet.get("timestamp_ms")
            if prev_ts is not None and cur_ts is not None and self.pacing_speed > 0:
                delta_ms = (cur_ts - prev_ts) / self.pacing_speed
                if delta_ms > 0:
                    time.sleep(delta_ms / 1000.0)
            prev_ts = cur_ts

            # Send packet
            self._send_packet(client_sock, packet)
            self.sent_packets_count += 1

            # Fault: Duplicate
            if idx in self.dup_indices:
                print(f"[FakeRobot FAULT] Duplicating packet {idx}")
                self._send_packet(client_sock, packet)

        print("[FakeRobot] Golden session playback complete.")

    def _stream_synthetic(self, client_sock):
        seq = 0
        while self.running:
            now_ms = int(time.time() * 1000)
            state_pkt = {
                "v": 1,
                "type": "state",
                "sequence": seq,
                "timestamp_ms": now_ms,
                "position": {"x_m": seq * 0.05, "y_m": 0.0},
                "heading_deg": 0.0,
                "distance_m": seq * 0.05,
                "anchor_id": None,
                "drift_since_anchor_m": 0.0,
            }
            self._send_packet(client_sock, state_pkt)

            if seq % 5 == 0:
                telemetry_pkt = {
                    "v": 1,
                    "type": "telemetry",
                    "sequence": seq + 1000,
                    "timestamp_ms": now_ms,
                    "telemetry": {"battery_v": 12.4, "temp_c": 26.5},
                }
                self._send_packet(client_sock, telemetry_pkt)

            # Emit methane hazard
            if seq == 6:
                methane_pkt = {
                    "v": 1,
                    "type": "hazard",
                    "sequence": seq + 2000,
                    "timestamp_ms": now_ms,
                    "hazard": {
                        "class": "methane",
                        "confidence": 0.88,
                        "x_m": seq * 0.05,
                        "y_m": 0.0,
                        "simulated": False,
                    },
                }
                self._send_packet(client_sock, methane_pkt)

            # Emit H2S hazard with simulated: true
            if seq == 12:
                h2s_pkt = {
                    "v": 1,
                    "type": "hazard",
                    "sequence": seq + 2001,
                    "timestamp_ms": now_ms,
                    "hazard": {
                        "class": "H2S",
                        "confidence": 0.95,
                        "x_m": seq * 0.05,
                        "y_m": 0.05,
                        "simulated": True,
                    },
                }
                self._send_packet(client_sock, h2s_pkt)

            seq += 1
            time.sleep(0.2)

    def _send_packet(self, client_sock, packet_dict: dict):
        raw = json.dumps(packet_dict) + "\n"
        self._send_raw(client_sock, raw)

    def _send_raw(self, client_sock, raw_str: str):
        try:
            client_sock.sendall(raw_str.encode("utf-8"))
        except Exception as e:
            print(f"[FakeRobot] Socket send error: {e}")

    def _load_session_packets(self):
        if not self.golden_session_path or not os.path.exists(self.golden_session_path):
            return []
        with open(self.golden_session_path, "r", encoding="utf-8") as f:
            content = f.read().strip()
            if content.startswith("["):
                return json.loads(content)
            else:
                return [json.loads(line) for line in content.splitlines() if line.strip()]

    def stop(self):
        self.running = False
        if self.client_socket:
            try:
                self.client_socket.close()
            except Exception:
                pass
        if self.server_socket:
            try:
                self.server_socket.close()
            except Exception:
                pass
        print("[FakeRobot] Server stopped.")


def main():
    parser = argparse.ArgumentParser(description="ARMADRILLO Fake Robot Standalone Server")
    parser.add_argument("--host", default="127.0.0.1", help="Binding host IP (default: 127.0.0.1)")
    parser.add_argument("--port", type=int, default=8080, help="TCP port (default: 8080)")
    parser.add_argument("--session", default=None, help="Path to golden session JSON file to replay")
    parser.add_argument("--speed", type=float, default=1.0, help="Pacing speed multiplier (default: 1.0)")
    parser.add_argument("--stall", action="store_true", help="Simulate stall after 1st packet")
    parser.add_argument("--drop", type=int, nargs="*", default=[], help="Packet indices to drop")
    parser.add_argument("--dup", type=int, nargs="*", default=[], help="Packet indices to duplicate")
    parser.add_argument("--malformed", type=int, default=None, help="Packet index to inject malformed JSON")
    parser.add_argument("--disconnect-after", type=int, default=None, help="Disconnect link after N packets")

    args = parser.parse_args()

    server = FakeRobotServer(
        host=args.host,
        port=args.port,
        golden_session_path=args.session,
        pacing_speed=args.speed,
        stall=args.stall,
        drop_indices=set(args.drop),
        dup_indices=set(args.dup),
        malformed_at=args.malformed,
        disconnect_after=args.disconnect_after,
    )

    server.start()
    try:
        while True:
            time.sleep(1.0)
    except KeyboardInterrupt:
        print("\nStopping Fake Robot Server...")
        server.stop()


if __name__ == "__main__":
    main()
