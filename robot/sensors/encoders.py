"""Quadrature encoders via gpiozero + lgpio.

One tick is one full quadrature cycle as counted by gpiozero, so
`geometry.ticks_per_revolution` must be given in the same unit.
"""

from __future__ import annotations


class QuadratureEncoders:
    def __init__(self, left, right, pin_factory=None) -> None:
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

        self._left = [build(wheel) for wheel in left]
        self._right = [build(wheel) for wheel in right]

    def read_ticks(self) -> tuple[int, int]:
        """Cumulative ticks per side, averaged over that side's encoders."""

        return tuple(
            round(sum(device.steps * sign for device, sign in side) / len(side))
            for side in (self._left, self._right)
        )

    def close(self) -> None:
        for device, _ in [*self._left, *self._right]:
            device.close()
