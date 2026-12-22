"""Rotating packet log. File I/O runs on a listener thread, not the event loop."""

import logging
import logging.handlers
import queue
from pathlib import Path


class PacketLog:
    def __init__(self, path, max_bytes: int = 5_000_000, backups: int = 5) -> None:
        path = Path(path)
        path.parent.mkdir(parents=True, exist_ok=True)
        self._file = logging.handlers.RotatingFileHandler(
            path, maxBytes=max_bytes, backupCount=backups, encoding="utf-8"
        )
        self._file.setFormatter(logging.Formatter("%(asctime)s %(message)s"))
        self._queue: queue.SimpleQueue = queue.SimpleQueue()
        self._listener = logging.handlers.QueueListener(self._queue, self._file)
        self._listener.start()

    def _write(self, text: str) -> None:
        self._queue.put(logging.makeLogRecord({"msg": text}))

    def inbound(self, line: str) -> None:
        self._write(f"RX {line}")

    def outbound(self, line: str) -> None:
        self._write(f"TX {line}")

    def close(self) -> None:
        self._listener.stop()
        self._file.close()
