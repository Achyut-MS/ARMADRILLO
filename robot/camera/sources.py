"""JPEG frame sources. picamera2 is imported only when a real camera is wanted."""

from __future__ import annotations

import io
import logging
import time

log = logging.getLogger(__name__)


class TestPatternSource:
    __test__ = False  # not a pytest class

    def __init__(self, width: int, height: int, label: str = "ARMADRILLO TEST PATTERN") -> None:
        self._size, self._label, self._count = (width, height), label, 0

    def frame(self) -> bytes:
        from PIL import Image, ImageDraw

        width, height = self._size
        image = Image.new("RGB", self._size, "black")
        draw = ImageDraw.Draw(image)
        colours = ("white", "yellow", "cyan", "green", "magenta", "red", "blue")
        for index, colour in enumerate(colours):
            draw.rectangle(
                [index * width // 7, 0, (index + 1) * width // 7, height // 2], fill=colour
            )
        self._count += 1
        marker = (self._count * 8) % width
        draw.rectangle([marker, height * 3 // 4, marker + 8, height], fill="white")
        draw.text((8, height // 2 + 8), f"{self._label}\n{time.strftime('%H:%M:%S')}", fill="white")
        buffer = io.BytesIO()
        image.save(buffer, "JPEG", quality=70)
        return buffer.getvalue()

    def close(self) -> None:
        pass


class PiCameraSource:
    def __init__(self, width: int, height: int) -> None:
        from picamera2 import Picamera2

        self._camera = Picamera2()
        try:
            self._camera.configure(self._camera.create_video_configuration(main={"size": (width, height)}))
            self._camera.start()
            if "AfMode" in self._camera.camera_controls:  # Camera Module 3 has autofocus
                from libcamera import controls

                self._camera.set_controls({"AfMode": controls.AfModeEnum.Continuous})
        except Exception:
            self._camera.close()
            raise

    def frame(self) -> bytes:
        buffer = io.BytesIO()
        self._camera.capture_file(buffer, format="jpeg")
        return buffer.getvalue()

    def close(self) -> None:
        self._camera.close()


def open_source(simulate: bool, width: int, height: int):
    if not simulate:
        try:
            return PiCameraSource(width, height)
        except Exception as error:  # ImportError, no camera, camera busy
            log.warning("camera unavailable (%s); serving test pattern", error)
            return TestPatternSource(width, height, label="NO CAMERA - TEST PATTERN")
    return TestPatternSource(width, height)
