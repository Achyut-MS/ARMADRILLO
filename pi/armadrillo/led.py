"""RGB LED module on the Pi: always white. It is the robot's only light."""

from __future__ import annotations


class WhiteLight:
    def __init__(self, led) -> None:
        self._led = led
        self._led.color = (1, 1, 1)

    def close(self) -> None:
        self._led.off()
        self._led.close()


def gpio_white_light(red: int, green: int, blue: int) -> WhiteLight:
    from gpiozero import RGBLED
    from gpiozero.pins.lgpio import LGPIOFactory

    # Common ground module (pins -, R, G, B), so active high.
    return WhiteLight(RGBLED(red, green, blue, pwm=False, pin_factory=LGPIOFactory()))
