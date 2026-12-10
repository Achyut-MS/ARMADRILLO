"""PCF8591 8-bit single-ended I2C ADC driver (100 kHz bus, 3.3 V reference).

Resolution note: 8-bit conversion over 3.3 V gives ~12.9 mV per step at the ADC
input (~25.9 mV per step at the MQ-4 sensor output across a 0.5 divider). That is
well suited for threshold alerts (e.g. clean-air rise alerts), and poor for
precise ppm curves; never claim calibrated ppm without configured calibration.
"""

from __future__ import annotations


class Pcf8591:
    """Reads single-ended channels AIN0..AIN3 (control bytes 0x00..0x03).

    On PCF8591, the first byte returned after selecting a channel is the stale
    result of the previous conversion, so every read discards that first byte
    before averaging ``samples`` fresh conversions.
    """

    def __init__(
        self,
        bus,
        address: int = 0x48,
        vref: float = 3.3,
        samples: int = 16,
    ) -> None:
        if samples < 1:
            raise ValueError("samples must be >= 1")
        self._bus = bus
        self._address = address
        self._vref = float(vref)
        self._samples = int(samples)

    def _read_averaged_raw(self, channel: int) -> float:
        if not 0 <= channel <= 3:
            raise ValueError(f"PCF8591 channel must be 0..3, got {channel}")
        control = channel & 0x03  # single-ended input, auto-increment off, AOUT off (0x02 for AIN2)
        self._bus.read_byte_data(self._address, control)  # discard first (stale) byte
        total = 0
        for _ in range(self._samples):
            total += int(self._bus.read_byte_data(self._address, control)) & 0xFF
        return total / self._samples

    def read_raw(self, channel: int) -> int:
        """Select ``channel`` (0..3), discard the stale byte, and average ``samples`` reads."""

        return round(self._read_averaged_raw(channel))

    def read_volts(self, channel: int) -> float:
        """Return averaged ADC node voltage in volts (0..vref)."""

        return (self._read_averaged_raw(channel) / 255.0) * self._vref
