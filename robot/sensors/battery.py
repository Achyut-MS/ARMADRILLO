"""Battery voltage hook. Source TBD: with no reader the key is omitted."""

import logging

log = logging.getLogger(__name__)


class Battery:
    def __init__(self, read_volts=None, divider_ratio: float = 1.0) -> None:
        self._read, self._ratio = read_volts, divider_ratio

    def read(self) -> dict:
        if self._read is None:
            return {}
        try:
            volts = self._read()
        except Exception:
            log.exception("battery read failed")
            return {}
        return {} if volts is None else {"battery_v": round(volts / self._ratio, 2)}
