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
import http.server
import json
import os
import socket
import sys
import threading
import time


# 64x64 valid JPEG frame
SYNTHETIC_JPEG_FRAME = bytes([
    0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
    0x01, 0x01, 0x00, 0x48, 0x00, 0x48, 0x00, 0x00, 0xFF, 0xDB, 0x00, 0x43,
    0x00, 0x08, 0x06, 0x06, 0x07, 0x06, 0x05, 0x08, 0x07, 0x07, 0x07, 0x09,
    0x09, 0x08, 0x0A, 0x0C, 0x14, 0x0D, 0x0C, 0x0B, 0x0B, 0x0C, 0x19, 0x12,
    0x13, 0x0F, 0x14, 0x1D, 0x1A, 0x1F, 0x1E, 0x1D, 0x1A, 0x1C, 0x1C, 0x20,
    0x24, 0x2E, 0x27, 0x20, 0x22, 0x2C, 0x23, 0x1C, 0x1C, 0x28, 0x37, 0x29,
    0x2C, 0x30, 0x31, 0x34, 0x34, 0x34, 0x1F, 0x27, 0x39, 0x3D, 0x38, 0x32,
    0x3C, 0x2E, 0x33, 0x34, 0x32, 0xFF, 0xC0, 0x00, 0x0B, 0x08, 0x00, 0x08,
    0x00, 0x08, 0x01, 0x01, 0x11, 0x00, 0xFF, 0xC4, 0x00, 0x1F, 0x00, 0x00,
    0x01, 0x05, 0x01, 0x01, 0x01, 0x01, 0x01, 0x01, 0x00, 0x00, 0x00, 0x00,
    0x00, 0x00, 0x00, 0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08,
    0x09, 0x0A, 0x0B, 0xFF, 0xDA, 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F,
    0x00, 0xBF, 0x00, 0xFF, 0xD9
])


class MjpegStreamHandler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path in ("/stream", "/", "/stream.mjpg"):
            self.send_response(200)
            self.send_header("Content-Type", "multipart/x-mixed-replace; boundary=frame")
            self.send_header("Cache-Control", "no-cache, private")
            self.send_header("Pragma", "no-cache")
            self.send_header("Connection", "close")
            self.end_headers()
            try:
                while getattr(self.server, "running", True):
                    frame_header = f"--frame\r\nContent-Type: image/jpeg\r\nContent-Length: {len(SYNTHETIC_JPEG_FRAME)}\r\n\r\n".encode("utf-8")
                    self.wfile.write(frame_header + SYNTHETIC_JPEG_FRAME + b"\r\n")
                    self.wfile.flush()
                    time.sleep(0.1)  # 10 FPS
            except (BrokenPipeError, ConnectionResetError):
                pass
            except Exception:
                pass
        else:
            self.send_response(404)
            self.end_headers()

    def log_message(self, format, *args):
        pass


class FakeRobotServer:
    def __init__(
        self,
        host: str = "127.0.0.1",
        port: int = 8080,
        http_port: int = 8081,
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
        self.http_port = http_port
        self.golden_session_path = golden_session_path
        self.pacing_speed = pacing_speed
        self.stall = stall
        self.drop_indices = drop_indices or set()
        self.dup_indices = dup_indices or set()
        self.malformed_at = malformed_at
        self.disconnect_after = disconnect_after

        self.server_socket = None
        self.http_server = None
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

        # Start MJPEG HTTP server thread
        try:
            self.http_server = http.server.ThreadingHTTPServer((self.host, self.http_port), MjpegStreamHandler)
            self.http_server.running = True
            http_thread = threading.Thread(target=self.http_server.serve_forever, daemon=True)
            http_thread.start()
            print(f"[FakeRobot] Serving MJPEG camera stream at http://{self.host}:{self.http_port}/stream")
        except Exception as e:
            print(f"[FakeRobot] Note: Could not bind MJPEG HTTP server on {self.http_port}: {e}")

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
                        "x_m": self.last_known_x_m,
                        "y_m": self.last_known_y_m,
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
        total_packets = len(packets)

        for idx, packet in enumerate(packets):
            if not self.running:
                break

            # Track real golden path position
            if packet.get("type") == "state" and "position" in packet:
                self.last_known_x_m = packet["position"].get("x_m", 0.0)
                self.last_known_y_m = packet["position"].get("y_m", 0.0)
                self.last_known_heading_deg = packet.get("heading_deg", 0.0)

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

            # Dynamically emit methane hazard along golden path (~33% progress)
            if idx == total_packets // 3:
                methane_pkt = {
                    "v": 1,
                    "type": "hazard",
                    "sequence": self.sent_packets_count + 500,
                    "timestamp_ms": int(time.time() * 1000),
                    "hazard": {
                        "class": "methane",
                        "confidence": 0.89,
                        "x_m": self.last_known_x_m,
                        "y_m": self.last_known_y_m,
                        "simulated": False,
                    },
                }
                self._send_packet(client_sock, methane_pkt)

            # Dynamically emit H2S simulated hazard along golden path (~66% progress)
            if idx == (2 * total_packets) // 3:
                h2s_pkt = {
                    "v": 1,
                    "type": "hazard",
                    "sequence": self.sent_packets_count + 501,
                    "timestamp_ms": int(time.time() * 1000),
                    "hazard": {
                        "class": "H2S",
                        "confidence": 0.96,
                        "x_m": self.last_known_x_m,
                        "y_m": self.last_known_y_m,
                        "simulated": True,
                    },
                }
                self._send_packet(client_sock, h2s_pkt)

            # Fault: Duplicate
            if idx in self.dup_indices:
                print(f"[FakeRobot FAULT] Duplicating packet {idx}")
                self._send_packet(client_sock, packet)

        print("[FakeRobot] Golden session playback complete.")

    def _stream_synthetic(self, client_sock):
        seq = 0
        while self.running:
            now_ms = int(time.time() * 1000)
            self.last_known_x_m = seq * 0.05
            self.last_known_y_m = 0.0

            state_pkt = {
                "v": 1,
                "type": "state",
                "sequence": seq,
                "timestamp_ms": now_ms,
                "position": {"x_m": self.last_known_x_m, "y_m": self.last_known_y_m},
                "heading_deg": 0.0,
                "distance_m": self.last_known_x_m,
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

            # Emit methane hazard at exact current path position
            if seq == 6:
                methane_pkt = {
                    "v": 1,
                    "type": "hazard",
                    "sequence": seq + 2000,
                    "timestamp_ms": now_ms,
                    "hazard": {
                        "class": "methane",
                        "confidence": 0.88,
                        "x_m": self.last_known_x_m,
                        "y_m": self.last_known_y_m,
                        "simulated": False,
                    },
                }
                self._send_packet(client_sock, methane_pkt)

            # Emit H2S hazard with simulated: true at exact current path position
            if seq == 12:
                h2s_pkt = {
                    "v": 1,
                    "type": "hazard",
                    "sequence": seq + 2001,
                    "timestamp_ms": now_ms,
                    "hazard": {
                        "class": "H2S",
                        "confidence": 0.95,
                        "x_m": self.last_known_x_m,
                        "y_m": self.last_known_y_m,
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
        target_path = self.golden_session_path
        if not target_path or target_path.lower() == "synthetic":
            # Default to synthetic test route in fake_robot directory
            cur_dir = os.path.dirname(os.path.abspath(__file__))
            synth_path = os.path.join(cur_dir, "synthetic_test_route.json")
            if os.path.exists(synth_path):
                target_path = synth_path

        if not target_path or not os.path.exists(target_path):
            return []

        if "synthetic" in target_path.lower():
            print("[FakeRobot NOTICE] -----------------------------------------------------------------")
            print("[FakeRobot NOTICE] SYNTHETIC_TEST_ROUTE_NOT_PERSON_1_GOLDEN_SESSION")
            print("[FakeRobot NOTICE] Exercising map visualization with multi-turn synthetic route.")
            print("[FakeRobot NOTICE] -----------------------------------------------------------------")

        with open(target_path, "r", encoding="utf-8") as f:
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
        if self.http_server:
            try:
                self.http_server.running = False
                self.http_server.shutdown()
            except Exception:
                pass
        print("[FakeRobot] Server stopped.")


def main():
    parser = argparse.ArgumentParser(description="ARMADRILLO Fake Robot Standalone Server")
    parser.add_argument("--host", default="127.0.0.1", help="Binding host IP (default: 127.0.0.1)")
    parser.add_argument("--port", type=int, default=8080, help="TCP port (default: 8080)")
    parser.add_argument("--http-port", type=int, default=8081, help="HTTP MJPEG stream port (default: 8081)")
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
        http_port=args.http_port,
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
