"""ADS1115 single-ended, single-shot reads (+-4.096 V range, 128 SPS)."""

import time


class Ads1115:
    CONVERSION, CONFIG = 0x00, 0x01

    def __init__(self, bus, address: int = 0x48, sleep=time.sleep) -> None:
        self._bus, self._address, self._sleep = bus, address, sleep

    def read_volts(self, channel: int) -> float:
        # start, AINx vs GND, PGA +-4.096 V, single shot, 128 SPS, comparator off
        config = 0x8000 | ((4 + channel) << 12) | 0x0200 | 0x0100 | 0x0083
        self._bus.write_i2c_block_data(self._address, self.CONFIG, [config >> 8, config & 0xFF])
        self._sleep(0.01)
        high, low = self._bus.read_i2c_block_data(self._address, self.CONVERSION, 2)
        raw = (high << 8) | low
        if raw & 0x8000:
            raw -= 0x10000
        return raw * 4.096 / 32768.0
