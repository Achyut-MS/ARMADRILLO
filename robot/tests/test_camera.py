import io
import time
import urllib.error
import urllib.request

import pytest
from PIL import Image

from robot.camera.server import MjpegServer
from robot.camera.sources import TestPatternSource, open_source


def read_frame(response):
    assert response.readline() == b"--frame\r\n"
    headers = {}
    while (line := response.readline()) != b"\r\n":
        key, value = line.decode().split(":", 1)
        headers[key] = value.strip()
    data = response.read(int(headers["Content-Length"]))
    assert response.readline() == b"\r\n"
    return headers, data


def get(server, path="/stream"):
    return urllib.request.urlopen(f"http://127.0.0.1:{server.port}{path}", timeout=3)


def test_stream_serves_jpeg_frames_with_the_test_pattern():
    server = MjpegServer(lambda: TestPatternSource(320, 240), host="127.0.0.1", port=0, fps=20)
    server.start()
    try:
        with get(server) as response:
            assert response.headers["Content-Type"] == "multipart/x-mixed-replace; boundary=frame"
            for _ in range(3):
                headers, data = read_frame(response)
                assert headers["Content-Type"] == "image/jpeg"
                assert Image.open(io.BytesIO(data)).size == (320, 240)
        with pytest.raises(urllib.error.HTTPError):
            get(server, "/other")
    finally:
        server.close()


def test_capture_failure_is_contained_and_source_is_reopened():
    opened = []

    class Flaky(TestPatternSource):
        def frame(self):
            if len(opened) == 1:
                raise OSError("camera unplugged")
            return super().frame()

    def factory():
        opened.append(1)
        return Flaky(64, 48)

    server = MjpegServer(factory, host="127.0.0.1", port=0, fps=20, retry_s=0.05)
    server.start()
    try:
        time.sleep(0.3)
        with get(server) as response:
            read_frame(response)
        assert len(opened) == 2
    finally:
        server.close()


def test_missing_camera_falls_back_to_labelled_test_pattern(caplog):
    source = open_source(simulate=False, width=64, height=48)
    assert isinstance(source, TestPatternSource)
    assert "camera unavailable" in caplog.text
