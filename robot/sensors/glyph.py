"""MQ-4 read by a Glyph S3 (ESP32-S3) over USB serial.

The firmware (firmware/glyph_mq4) prints `MQ4_MV <millivolts>` several times a
second: the voltage at its ADC pin, after the divider. Used in place of the
ADS1115; only channel 0 exists.
"""

from __future__ import annotations

import logging
import os
import select
import threading
import time
try:
    import tty
except ImportError:
    tty = None
from typing import Callable, Optional

log = logging.getLogger(__name__)

STALE_S = 2.0
RETRY_S = 1.0


def parse_line(line: str) -> Optional[float]:
    parts = line.split()
    if len(parts) != 2 or parts[0] != "MQ4_MV" or not parts[1].isdigit():
        return None
    millivolts = int(parts[1])
    return millivolts / 1000.0 if millivolts <= 3600 else None


class GlyphAdc:
    """read_volts(0) returns the latest reading, or raises OSError if stale.

    A reader thread reconnects if the board is unplugged. `port=None` starts no
    thread (tests feed bytes directly).
    """

    def __init__(self, port: Optional[str], clock: Callable[[], float] = time.monotonic) -> None:
        self._clock = clock
        self._buffer = b""
        self._latest: Optional[tuple[float, float]] = None  # (volts, when)
        self._closed = threading.Event()
        self._thread = None
        if port:
            self._thread = threading.Thread(target=self._run, args=(port,), name="glyph", daemon=True)
            self._thread.start()

    def feed(self, data: bytes) -> None:
        *lines, self._buffer = (self._buffer + data).split(b"\n")
        self._buffer = self._buffer[-64:]  # never grow on noise without newlines
        for line in lines:
            volts = parse_line(line.decode("ascii", errors="replace"))
            if volts is not None:
                self._latest = (volts, self._clock())

    def read_volts(self, channel: int) -> float:
        if channel != 0:
            raise OSError(f"Glyph S3 reader has no channel {channel}")
        latest = self._latest
        if latest is None or self._clock() - latest[1] > STALE_S:
            raise OSError("no recent reading from the Glyph S3")
        return latest[0]

    def _run(self, port: str) -> None:
        failing = False
        while not self._closed.is_set():
            try:
                if tty is None:
                    raise OSError("POSIX tty is required for serial port reading")
                fd = os.open(port, os.O_RDONLY | os.O_NOCTTY | os.O_NONBLOCK)
                try:
                    tty.setraw(fd)
                    failing = False
                    while not self._closed.is_set():
                        if select.select([fd], [], [], 0.2)[0]:
                            data = os.read(fd, 256)
                            if not data:
                                raise OSError("serial port closed")
                            self.feed(data)
                finally:
                    os.close(fd)
            except OSError as error:  # includes termios setup on a non-tty
                if not failing:
                    log.warning("Glyph S3 at %s: %s", port, error)
                failing = True
                self._closed.wait(RETRY_S)
            except Exception:
                log.exception("Glyph S3 reader failed")
                self._closed.wait(RETRY_S)

    def close(self) -> None:
        self._closed.set()
        if self._thread:
            self._thread.join(timeout=1.0)
