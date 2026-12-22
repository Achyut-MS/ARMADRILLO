from .base import MotorController


class SimulatedMotors(MotorController):
    """No hardware; `outputs` is what the simulated robot follows."""

    def _write(self, left: float, right: float) -> None:
        pass

    def _off(self) -> None:
        pass
