"""RGB status light: red = ESTOP or gas alert, white = LED switched on in the
app, blue = driving, green = ready."""

from __future__ import annotations


class StatusLed:
    def __init__(self, led) -> None:
        self._led = led

    def show(self, estop: bool, gas_alert: bool, driving: bool, headlamp: bool = False) -> None:
        if estop or gas_alert:
            color = (1, 0, 0)
        elif headlamp:
            color = (1, 1, 1)
        elif driving:
            color = (0, 0, 1)
        else:
            color = (0, 1, 0)
        if self._led.color != color:
            self._led.color = color

    def close(self) -> None:
        self._led.off()
        self._led.close()


def gpio_status_led(red: int, green: int, blue: int) -> StatusLed:
    from gpiozero import RGBLED
    from gpiozero.pins.lgpio import LGPIOFactory

    # Common ground module (pins -, R, G, B), so active high.
    return StatusLed(RGBLED(red, green, blue, pwm=False, pin_factory=LGPIOFactory()))
