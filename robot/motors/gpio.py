"""gpiozero driver for a generic PWM H-bridge. Exact driver model: TBD.

Modes:
  phase_enable: each channel has a `pwm` pin and a `dir` pin.
  in_in:        each channel has `in1` and `in2` (for example DRV8833).
"""

from __future__ import annotations

from .base import MotorController

_KEYS = {"phase_enable": ("pwm", "dir"), "in_in": ("in1", "in2")}


class GpioMotors(MotorController):
    def __init__(
        self,
        left_channels,
        right_channels,
        mode: str = "phase_enable",
        pin_factory=None,
        **safety,
    ) -> None:
        from gpiozero import Motor, PhaseEnableMotor

        if mode not in _KEYS:
            raise ValueError(f"motors.mode must be one of {sorted(_KEYS)}")
        for channel in [*left_channels, *right_channels]:
            if any(channel.get(key) is None for key in _KEYS[mode]):
                raise ValueError(f"motor pins are TBD: set {_KEYS[mode]} for every channel")
        if not left_channels or not right_channels:
            raise ValueError("motor channels are TBD: configure left and right")
        if pin_factory is None:
            from gpiozero.pins.lgpio import LGPIOFactory

            pin_factory = LGPIOFactory()

        def build(channel):
            first, second = (channel[key] for key in _KEYS[mode])
            if mode == "phase_enable":
                device = PhaseEnableMotor(second, first, pwm=True, pin_factory=pin_factory)
            else:
                device = Motor(first, second, pwm=True, pin_factory=pin_factory)
            return device, -1.0 if channel.get("invert") else 1.0

        self._left = [build(channel) for channel in left_channels]
        self._right = [build(channel) for channel in right_channels]
        super().__init__(**safety)

    def _write(self, left: float, right: float) -> None:
        for side, speed in ((self._left, left), (self._right, right)):
            for device, sign in side:
                value = speed * sign
                if value > 0:
                    device.forward(value)
                elif value < 0:
                    device.backward(-value)
                else:
                    device.stop()

    def _off(self) -> None:
        errors = []
        for device, _ in [*self._left, *self._right]:
            try:
                device.stop()
            except Exception as error:  # keep switching the others off
                errors.append(error)
        if errors:
            raise errors[0]

    def close(self) -> None:
        super().close()
        for device, _ in [*self._left, *self._right]:
            device.close()
