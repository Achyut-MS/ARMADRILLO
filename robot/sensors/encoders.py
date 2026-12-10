"""Four-belt encoder readers and diagnostics (quadrature, single_channel, simulated, disabled).

On this excavator-style 4-belt chassis, each belt has its own motor/encoder.
Left side ticks = mean of the two left belts; right side ticks = mean of the two right belts.
`ticks_per_revolution` is never assumed from slot count — it comes from floor calibration.
"""

from __future__ import annotations

import threading
import time
from typing import Callable, Iterable, Optional

ENCODER_MODES = ("quadrature", "single_channel", "simulated", "disabled")


def encoder_mode(cfg: dict) -> str:
    """Resolve the active encoder mode from config."""

    if cfg.get("simulate_all"):
        return "simulated"
    enc = cfg.get("encoders", {})
    mode = enc.get("mode")
    if mode is not None and mode not in ENCODER_MODES:
        raise ValueError(f"encoders.mode must be one of {ENCODER_MODES}, got {mode!r}")
    if mode == "disabled":
        return "disabled"
    if enc.get("simulate", True):
        return "simulated"
    return mode or "quadrature"


class QuadratureEncoders:
    """Two-channel quadrature encoders via gpiozero + lgpio."""

    def __init__(self, left, right, pin_factory=None, debounce_s: float = 0.0) -> None:
        if not left or not right or any(
            wheel.get("a") is None or wheel.get("b") is None for wheel in [*left, *right]
        ):
            raise ValueError("encoder pins are TBD: set a and b for every encoder")
        from gpiozero import RotaryEncoder

        if pin_factory is None:
            from gpiozero.pins.lgpio import LGPIOFactory

            pin_factory = LGPIOFactory()

        def build(wheel):
            device = RotaryEncoder(wheel["a"], wheel["b"], max_steps=0, pin_factory=pin_factory)
            return device, -1 if wheel.get("invert") else 1

        self._debounce_s = float(debounce_s)
        self._left = [build(wheel) for wheel in left]
        self._right = [build(wheel) for wheel in right]

    def read_belt_ticks(self) -> tuple[list[int], list[int]]:
        return (
            [int(device.steps * sign) for device, sign in self._left],
            [int(device.steps * sign) for device, sign in self._right],
        )

    def read_ticks(self) -> tuple[int, int]:
        """Cumulative ticks per side, averaged over that side's encoders."""

        left_belts, right_belts = self.read_belt_ticks()
        return (
            round(sum(left_belts) / len(left_belts)),
            round(sum(right_belts) / len(right_belts)),
        )

    def close(self) -> None:
        for device, _ in [*self._left, *self._right]:
            device.close()


class SingleChannelEncoders:
    """Single-channel IR slot counters; sign comes from commanded motor direction."""

    def __init__(
        self,
        left,
        right,
        motor_outputs: Callable[[], tuple[float, float]],
        debounce_s: float = 0.002,
        clock: Callable[[], float] = time.monotonic,
        pin_factory=None,
    ) -> None:
        if not left or not right or any(wheel.get("a") is None for wheel in [*left, *right]):
            raise ValueError("encoder pins are TBD: set a for every single-channel encoder")
        from gpiozero import DigitalInputDevice

        if pin_factory is None:
            from gpiozero.pins.lgpio import LGPIOFactory

            pin_factory = LGPIOFactory()

        self._motor_outputs = motor_outputs
        self._debounce_s = float(debounce_s)
        self._clock = clock
        self._lock = threading.Lock()
        self._last_dir = [1, 1]  # left, right fallback when coasting at 0 command
        self._devices = []
        self._left_counts = [0] * len(left)
        self._right_counts = [0] * len(right)
        self._last_edge = [[-1e9] * len(left), [-1e9] * len(right)]

        for side_idx, (belts, counts) in enumerate(((left, self._left_counts), (right, self._right_counts))):
            for belt_idx, wheel in enumerate(belts):
                device = DigitalInputDevice(wheel["a"], pull_up=False, pin_factory=pin_factory)
                invert_sign = -1 if wheel.get("invert") else 1

                def on_edge(s_idx=side_idx, b_idx=belt_idx, inv=invert_sign, target=counts):
                    now = self._clock()
                    cmd_pair = self._motor_outputs()
                    cmd = cmd_pair[s_idx]
                    with self._lock:
                        if now - self._last_edge[s_idx][b_idx] < self._debounce_s:
                            return
                        self._last_edge[s_idx][b_idx] = now
                        if cmd > 0:
                            self._last_dir[s_idx] = 1
                        elif cmd < 0:
                            self._last_dir[s_idx] = -1
                        target[b_idx] += self._last_dir[s_idx] * inv

                device.when_activated = on_edge
                self._devices.append(device)

    def read_belt_ticks(self) -> tuple[list[int], list[int]]:
        with self._lock:
            return list(self._left_counts), list(self._right_counts)

    def read_ticks(self) -> tuple[int, int]:
        left_belts, right_belts = self.read_belt_ticks()
        return (
            round(sum(left_belts) / len(left_belts)),
            round(sum(right_belts) / len(right_belts)),
        )

    def close(self) -> None:
        for device in self._devices:
            device.close()


class FourBeltDiagnostics:
    """Computes side-averaged ticks plus mismatch and stall telemetry flags."""

    def __init__(
        self,
        read_belt_ticks: Callable[[], tuple[Iterable[int], Iterable[int]]],
        motor_outputs: Callable[[], tuple[float, float]],
        mismatch_threshold: float = 0.25,
        stall_timeout_s: float = 1.0,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._read_belts = read_belt_ticks
        self._motor_outputs = motor_outputs
        self._mismatch_threshold = float(mismatch_threshold)
        self._stall_timeout_s = float(stall_timeout_s)
        self._clock = clock
        self._lock = threading.Lock()
        self._prev_left: Optional[list[int]] = None
        self._prev_right: Optional[list[int]] = None
        self._last_progress_time: Optional[float] = None
        self._mismatch = 0
        self._stalled = 0

    @property
    def encoder_mismatch(self) -> int:
        with self._lock:
            return self._mismatch

    @property
    def encoder_stalled(self) -> int:
        with self._lock:
            return self._stalled

    def read_ticks(self) -> tuple[int, int]:
        left_raw, right_raw = self._read_belts()
        left_belts = [int(v) for v in left_raw]
        right_belts = [int(v) for v in right_raw]
        now = self._clock()
        left_cmd, right_cmd = self._motor_outputs()
        commanded = left_cmd != 0.0 or right_cmd != 0.0

        with self._lock:
            mismatch = 0
            any_changed = False
            if self._prev_left is not None and self._prev_right is not None:
                left_deltas = [cur - prev for cur, prev in zip(left_belts, self._prev_left)]
                right_deltas = [cur - prev for cur, prev in zip(right_belts, self._prev_right)]
                any_changed = any(d != 0 for d in (*left_deltas, *right_deltas))
                if commanded:
                    for side_cmd, deltas in ((left_cmd, left_deltas), (right_cmd, right_deltas)):
                        if side_cmd != 0.0 and len(deltas) >= 2:
                            mags = [abs(d) for d in deltas]
                            peak = max(mags)
                            if peak >= 2 and (peak - min(mags)) / peak > self._mismatch_threshold:
                                mismatch = 1
            self._prev_left = left_belts
            self._prev_right = right_belts
            self._mismatch = mismatch

            if not commanded:
                self._last_progress_time = None
                self._stalled = 0
            elif any_changed or self._last_progress_time is None:
                self._last_progress_time = now
                self._stalled = 0
            elif now - self._last_progress_time > self._stall_timeout_s:
                self._stalled = 1

        return (
            round(sum(left_belts) / len(left_belts)),
            round(sum(right_belts) / len(right_belts)),
        )
