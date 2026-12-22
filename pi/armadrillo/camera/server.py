"""MJPEG over HTTP at /stream. Runs in its own process, apart from the gateway."""

from __future__ import annotations

import http.server
import logging
import threading

log = logging.getLogger(__name__)


class MjpegServer:
    def __init__(
        self, open_source, host: str = "0.0.0.0", port: int = 8081, fps: float = 15,
        retry_s: float = 2.0,
    ) -> None:
        self._open_source = open_source
        self._period_s = 1.0 / fps
        self._retry_s = retry_s
        self._frame = None
        self._number = 0
        self._new_frame = threading.Condition()
        self._closed = threading.Event()
        self._http = http.server.ThreadingHTTPServer((host, port), self._handler())
        self._http.daemon_threads = True
        self.port = self._http.server_address[1]

    def start(self) -> None:
        for target in (self._capture, self._http.serve_forever):
            threading.Thread(target=target, daemon=True).start()
        log.info("camera stream on port %s at /stream", self.port)

    def close(self) -> None:
        self._closed.set()
        self._publish(None)
        self._http.shutdown()
        self._http.server_close()

    def _publish(self, frame) -> None:
        with self._new_frame:
            self._frame = frame
            self._number += 1
            self._new_frame.notify_all()

    def _capture(self) -> None:
        while not self._closed.is_set():
            source = None
            try:
                source = self._open_source()
                while not self._closed.wait(self._period_s):
                    self._publish(source.frame())
            except Exception:
                log.exception("camera capture failed; retrying")
                self._publish(None)  # ends open streams so the app shows NO VIDEO
                self._closed.wait(self._retry_s)
            finally:
                if source is not None:
                    try:
                        source.close()
                    except Exception:
                        log.exception("camera close failed")

    def _handler(self):
        server = self

        class Handler(http.server.BaseHTTPRequestHandler):
            timeout = 10  # drop viewers that stop reading

            def do_GET(self):
                if self.path.split("?")[0] != "/stream":
                    self.send_error(404)
                    return
                self.send_response(200)
                self.send_header("Content-Type", "multipart/x-mixed-replace; boundary=frame")
                self.send_header("Cache-Control", "no-cache, private")
                self.end_headers()
                seen = server._number
                try:
                    while not server._closed.is_set():
                        with server._new_frame:
                            if not server._new_frame.wait_for(lambda: server._number != seen, 5):
                                return
                            seen, frame = server._number, server._frame
                        if frame is None:
                            return
                        self.wfile.write(
                            b"--frame\r\nContent-Type: image/jpeg\r\nContent-Length: "
                            + str(len(frame)).encode()
                            + b"\r\n\r\n" + frame + b"\r\n"
                        )
                except (ConnectionError, TimeoutError):
                    pass

            def log_message(self, *args):
                pass

        return Handler
