"""Yaw-only IMU drivers. Every driver returns degrees, counter-clockwise positive.

BNO055 is the default. MPU-6050 (named in docs/hardware) is gyro-only: its
heading drifts and the robot must be still during start-up calibration.
"""

from __future__ import annotations

import logging
import threading
import time
from typing import Callable

log = logging.getLogger(__name__)


def _signed(high: int, low: int) -> int:
    value = (high << 8) | low
    return value - 0x10000 if value & 0x8000 else value


class YawReference:
    """Zero the first reading (+X is the initial line of travel)."""

    def __init__(self, read_raw: Callable[[], float], invert: bool = False) -> None:
        self._read = read_raw
        self._sign = -1.0 if invert else 1.0
        self._zero = None

    def __call__(self) -> float:
        raw = self._read()
        if self._zero is None:
            self._zero = raw
        return (self._sign * (raw - self._zero)) % 360.0


class Bno055:
    CHIP_ID, EULER_HEADING, OPR_MODE = 0x00, 0x1A, 0x3D

    def __init__(self, bus, address: int = 0x28, sleep=time.sleep) -> None:
        self._bus, self._address = bus, address
        if bus.read_byte_data(address, self.CHIP_ID) != 0xA0:
            raise RuntimeError(f"no BNO055 at address {address:#x}")
        bus.write_byte_data(address, self.OPR_MODE, 0x00)  # config mode
        sleep(0.025)
        bus.write_byte_data(address, self.OPR_MODE, 0x08)  # IMU fusion, no magnetometer
        sleep(0.02)

    def read_yaw_deg(self) -> float:
        low, high = self._bus.read_i2c_block_data(self._address, self.EULER_HEADING, 2)
        return -_signed(high, low) / 16.0  # chip heading is clockwise positive


class Mpu6050:
    WHO_AM_I, PWR_MGMT_1, GYRO_CONFIG, GYRO_Z = 0x75, 0x6B, 0x1B, 0x47
    LSB_PER_DEG_S = 131.0  # +-250 deg/s range
    STALE_S = 0.5

    def __init__(
        self, bus, address: int = 0x68, clock=time.monotonic, sleep=time.sleep,
        calibration_samples: int = 300, calibration_interval_s: float = 0.01,
        max_calibration_spread_deg_s: float = 2.0, background: bool = True,
    ) -> None:
        self._bus, self._address, self._clock = bus, address, clock
        if bus.read_byte_data(address, self.WHO_AM_I) != 0x68:
            raise RuntimeError(f"no MPU-6050 at address {address:#x}")
        bus.write_byte_data(address, self.PWR_MGMT_1, 0x00)
        bus.write_byte_data(address, self.GYRO_CONFIG, 0x00)
        sleep(0.1)
        samples = []
        for _ in range(calibration_samples):
            samples.append(self._rate())
            sleep(calibration_interval_s)
        spread = (max(samples) - min(samples)) if samples else 0.0
        if spread > max_calibration_spread_deg_s:
            raise RuntimeError(
                f"MPU-6050 calibration aborted: robot moved (gyro spread {spread:.2f} > "
                f"{max_calibration_spread_deg_s:.2f} deg/s)"
            )
        self._bias = sum(samples) / len(samples)
        self._yaw = 0.0
        self._last = clock()
        self._closed = threading.Event()
        if background:
            threading.Thread(target=self._run, name="mpu6050", daemon=True).start()

    def _rate(self) -> float:
        high, low = self._bus.read_i2c_block_data(self._address, self.GYRO_Z, 2)
        return _signed(high, low) / self.LSB_PER_DEG_S

    def sample(self) -> None:
        rate = self._rate() - self._bias
        now = self._clock()
        self._yaw += rate * (now - self._last)
        self._last = now

    def _run(self) -> None:
        while not self._closed.wait(0.01):
            try:
                self.sample()
            except OSError as error:
                log.warning("MPU-6050 read failed: %s", error)

    def read_yaw_deg(self) -> float:
        if self._clock() - self._last > self.STALE_S:
            raise OSError("MPU-6050 yaw is stale")
        return self._yaw

    def close(self) -> None:
        self._closed.set()
