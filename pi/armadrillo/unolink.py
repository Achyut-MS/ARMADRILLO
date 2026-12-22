"""USB serial link to the Arduino UNO (115200 baud, newline-terminated ASCII).

Pi -> UNO:
    M <left> <right>   motor speeds, integers -255..255, sent at least every 100 ms
                       while driving. The UNO stops by itself 250 ms after the last one.
    S                  stop now
UNO -> Pi:
    READY              the sketch (re)started
    G <raw>            MQ-4 on A0, 0..1023, about 10 per second

Stdlib only. Reconnects by itself when the UNO is unplugged or resets.
"""

from __future__ import annotations

import glob
import logging
import os
import termios
import threading
import time
from typing import Callable, Optional

log = logging.getLogger(__name__)

RETRY_S = 2.0
FULL_SCALE = 255
ADC_MAX = 1023
ADC_REF_V = 5.0


def find_port() -> Optional[str]:
    for pattern in ("/dev/serial/by-id/*", "/dev/ttyACM*", "/dev/ttyUSB*"):
        found = sorted(glob.glob(pattern))
        if found:
            return found[0]
    return None


class SerialPort:
    """A blocking-read serial port with a short timeout (so threads can stop)."""

    def __init__(self, path: str) -> None:
        self._fd = os.open(path, os.O_RDWR | os.O_NOCTTY)
        iflag, oflag, cflag, lflag, _, _, cc = termios.tcgetattr(self._fd)
        cflag = (cflag & ~(termios.CSIZE | termios.PARENB | termios.CSTOPB | termios.HUPCL)) | (
            termios.CS8 | termios.CREAD | termios.CLOCAL
        )
        cc[termios.VMIN], cc[termios.VTIME] = 0, 2  # return after 0.2 s with no data
        termios.tcsetattr(
            self._fd, termios.TCSANOW, [0, 0, cflag, 0, termios.B115200, termios.B115200, cc]
        )

    def read(self, size: int = 256) -> bytes:
        return os.read(self._fd, size)

    def write(self, data: bytes) -> None:
        os.write(self._fd, data)

    def close(self) -> None:
        os.close(self._fd)


def to_pwm(speed: float) -> int:
    return round(max(-1.0, min(1.0, speed)) * FULL_SCALE)


class UnoLink:
    def __init__(
        self,
        port: Optional[str] = None,
        opener: Callable[[str], object] = SerialPort,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._path, self._opener, self._clock = port, opener, clock
        self._serial = None
        self._write_lock = threading.Lock()
        self._closed = threading.Event()
        self._gas_raw: Optional[int] = None
        self._gas_at = 0.0
        self.restarts = 0
        self._thread: Optional[threading.Thread] = None

    # -- state ---------------------------------------------------------------

    @property
    def connected(self) -> bool:
        return self._serial is not None

    @property
    def gas_raw(self) -> Optional[int]:
        return self._gas_raw

    def gas_age_s(self) -> float:
        return self._clock() - self._gas_at if self._gas_raw is not None else float("inf")

    def read_gas_volts(self, channel: int = 0) -> float:
        """MQ-4 analog output in volts. Raises when the UNO has gone quiet."""

        if self.gas_age_s() > 2.0:
            raise OSError("no recent MQ-4 reading from the UNO")
        return self._gas_raw / ADC_MAX * ADC_REF_V

    # -- commands ------------------------------------------------------------

    def drive(self, left: float, right: float) -> None:
        self._send(f"M {to_pwm(left)} {to_pwm(right)}")

    def stop(self) -> None:
        self._send("S")

    def _send(self, line: str) -> None:
        with self._write_lock:
            if self._serial is None:
                raise OSError("UNO not connected")
            try:
                self._serial.write(line.encode("ascii") + b"\n")
            except OSError:
                self._drop()
                raise

    # -- connection ----------------------------------------------------------

    def start(self) -> None:
        self._thread = threading.Thread(target=self._run, name="uno-link", daemon=True)
        self._thread.start()

    def close(self) -> None:
        try:
            self.stop()
        except OSError:
            pass
        self._closed.set()
        if self._thread:
            self._thread.join(timeout=1.0)
        self._drop()

    def _drop(self) -> None:
        serial, self._serial = self._serial, None
        if serial is not None:
            try:
                serial.close()
            except OSError:
                pass

    def _run(self) -> None:
        buffer = bytearray()
        while not self._closed.is_set():
            if self._serial is None:
                path = self._path or find_port()
                try:
                    if path is None:
                        raise OSError("no USB serial device found")
                    self._serial = self._opener(path)
                    buffer.clear()
                    log.info("UNO on %s", path)
                except OSError as error:
                    log.warning("UNO not available: %s", error)
                    self._closed.wait(RETRY_S)
                    continue
            try:
                data = self._serial.read(256)
            except OSError as error:
                log.warning("UNO read failed: %s", error)
                self._drop()
                continue
            if not data:
                continue
            buffer += data
            *lines, rest = bytes(buffer).split(b"\n")
            buffer = bytearray(rest[-256:])
            for line in lines:
                self._handle(line.strip().decode("ascii", errors="replace"))

    def _handle(self, line: str) -> None:
        if line.startswith("G "):
            try:
                raw = int(line[2:])
            except ValueError:
                return
            if 0 <= raw <= ADC_MAX:
                self._gas_raw, self._gas_at = raw, self._clock()
        elif line == "READY":
            self.restarts += 1
            log.info("UNO ready")
        elif line:
            log.info("uno: %s", line)
