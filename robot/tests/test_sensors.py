import pytest
from gpiozero.pins.mock import MockFactory

from robot.sensors.ads1115 import Ads1115
from robot.sensors.battery import Battery
from robot.sensors.encoders import QuadratureEncoders
from robot.sensors.gas import GasMonitor, GasSensor
from robot.sensors.imu import Bno055, Mpu6050, YawReference


class FakeClock:
    now = 0.0

    def __call__(self):
        return self.now


def spin(factory, a, b, cycles):
    """Drive one quadrature pair; positive cycles = A leads B."""
    first, second = (a, b) if cycles > 0 else (b, a)
    for _ in range(abs(cycles)):
        factory.pin(first).drive_low()
        factory.pin(second).drive_low()
        factory.pin(first).drive_high()
        factory.pin(second).drive_high()


def test_encoders_count_both_directions_average_a_side_and_invert():
    factory = MockFactory()
    encoders = QuadratureEncoders(
        left=[{"a": 21, "b": 26}, {"a": 22, "b": 23}],
        right=[{"a": 24, "b": 25, "invert": True}],
        pin_factory=factory,
    )
    spin(factory, 21, 26, 10)
    spin(factory, 22, 23, 12)
    spin(factory, 24, 25, -5)
    assert encoders.read_ticks() == (11, 5)
    encoders.close()


def test_encoders_refuse_undecided_pins():
    with pytest.raises(ValueError, match="TBD"):
        QuadratureEncoders(left=[{"a": None, "b": None}], right=[{"a": 1, "b": 2}])


class FakeBus:
    def __init__(self, registers=None):
        self.registers = dict(registers or {})
        self.writes = []

    def read_byte_data(self, address, register):
        return self.registers[register]

    def write_byte_data(self, address, register, value):
        self.writes.append((register, value))

    def read_i2c_block_data(self, address, register, length):
        return self.registers[register]

    def write_i2c_block_data(self, address, register, data):
        self.writes.append((register, list(data)))


def test_bno055_enters_imu_mode_and_reports_ccw_yaw():
    bus = FakeBus({0x00: 0xA0, 0x1A: [0xA0, 0x05]})  # 1440 / 16 = 90 deg clockwise
    imu = Bno055(bus, sleep=lambda _: None)
    assert bus.writes[-1] == (0x3D, 0x08)
    assert imu.read_yaw_deg() == -90.0


def test_wrong_chip_is_refused():
    with pytest.raises(RuntimeError):
        Bno055(FakeBus({0x00: 0x00}), sleep=lambda _: None)


def test_mpu6050_integrates_gyro_z():
    clock = FakeClock()
    bus = FakeBus({0x75: 0x68, 0x47: [0x00, 0x00]})
    imu = Mpu6050(bus, clock=clock, sleep=lambda _: None, calibration_samples=3, background=False)
    bus.registers[0x47] = [0x05, 0x1E]  # 1310 LSB = 10 deg/s
    clock.now = 2.0
    imu.sample()
    assert imu.read_yaw_deg() == pytest.approx(20.0)


def test_mpu6050_3s_calibration_aborts_if_robot_moves():
    class SequenceBus(FakeBus):
        def __init__(self, samples):
            super().__init__({0x75: 0x68})
            self._samples = iter(samples)

        def read_i2c_block_data(self, address, register, length):
            if register == Mpu6050.GYRO_Z:
                val = next(self._samples)
                return [(val >> 8) & 0xFF, val & 0xFF]
            return super().read_i2c_block_data(address, register, length)

    # Stationary 300 samples (~1 deg/s bias = 131 LSB) succeed
    sleeps = []
    imu = Mpu6050(
        SequenceBus([131] * 300),
        clock=FakeClock(),
        sleep=sleeps.append,
        background=False,
    )
    assert len(sleeps) == 301  # 0.1s wakeup + 300 * 0.01s (~3.0s)
    assert imu._bias == pytest.approx(1.0)

    # Moving during calibration (jump of 1310 LSB = 10 deg/s > 2.0 threshold) aborts
    with pytest.raises(RuntimeError, match="robot moved"):
        Mpu6050(
            SequenceBus([0, 0, 1310]),
            clock=FakeClock(),
            sleep=lambda _: None,
            calibration_samples=3,
            max_calibration_spread_deg_s=2.0,
            background=False,
        )


def test_yaw_reference_makes_start_heading_zero_and_can_invert():
    values = iter([350.0, 10.0])
    yaw = YawReference(lambda: next(values))
    assert yaw() == 0.0 and yaw() == 20.0
    values = iter([0.0, 30.0])
    yaw = YawReference(lambda: next(values), invert=True)
    assert yaw() == 0.0 and yaw() == 330.0


def test_ads1115_single_shot_conversion():
    bus = FakeBus({0x00: [0x20, 0x00]})  # 8192 * 4.096 / 32768
    adc = Ads1115(bus, sleep=lambda _: None)
    assert adc.read_volts(1) == pytest.approx(1.024)
    assert bus.writes == [(0x01, [0xD3, 0x83])]


def sensor(volts, **overrides):
    # Rs = RL * (5 / v - 1); with v = 2.5, Rs = RL = R0, ratio 1, ppm = a.
    settings = dict(
        name="methane", hazard_class="methane", channel=0, divider_ratio=0.5,
        load_resistor_ohm=20000, supply_v=5.0, r0_ohm=20000, curve_a=100.0, curve_b=-1.0,
        threshold_ppm=300.0, preheat_s=0,
    )
    settings.update(overrides)
    return GasSensor(**settings), (lambda channel: volts[0])


def test_gas_telemetry_uses_unit_named_keys_and_divider():
    config, read = sensor([1.25])
    values, hazards = GasMonitor([config], read).read()
    assert values == {"methane_v": 2.5, "methane_ppm": 100.0}
    assert hazards == []


def test_uncalibrated_sensor_reports_volts_only():
    config, read = sensor([1.25], r0_ohm=None)
    values, hazards = GasMonitor([config], read).read()
    assert values == {"methane_v": 2.5} and hazards == []


def test_preheat_suppresses_ppm_and_hazards():
    clock = FakeClock()
    config, read = sensor([2.4], preheat_s=1200)
    monitor = GasMonitor([config], read, clock=clock)
    values, hazards = monitor.read()
    assert "methane_ppm" not in values and hazards == []
    assert values["methane_preheat_remaining_s"] == 1200
    clock.now = 1200
    assert monitor.read()[1][0].hazard_class == "methane"


def test_hazard_fires_once_per_excursion_and_again_after_rearm():
    volts = [2.4]  # Vout 4.8 V -> ratio 1/24 -> 2400 ppm
    config, read = sensor(volts)
    monitor = GasMonitor([config], read)
    assert len(monitor.read()[1]) == 1
    assert monitor.read()[1] == []
    monitor.rearm()
    assert len(monitor.read()[1]) == 1
    volts[0] = 0.5
    monitor.read()
    volts[0] = 2.4
    hazard = monitor.read()[1][0]
    assert (hazard.confidence, hazard.simulated) == (1.0, False)


def test_simulated_adc_hazards_are_marked_simulated():
    config, read = sensor([2.4], simulated=True)
    values, hazards = GasMonitor([config], read).read()
    assert hazards[0].simulated and values["methane_simulated"] is True


def test_h2s_test_mode_injects_curve_without_touching_the_real_sensor():
    clock = FakeClock()
    config, _ = sensor([0.0], name="h2s", hazard_class="H2S", preheat_s=9999, r0_ohm=None)

    def broken(channel):
        raise AssertionError("test mode must not read the ADC")

    test_mode = dict(curve=[[0, 0.5], [10, 4.5]], r0_ohm=20000, curve_a=100.0, curve_b=-1.0,
                     threshold_ppm=300.0)
    monitor = GasMonitor([config], broken, clock=clock, test_modes={"h2s": test_mode})
    values, hazards = monitor.read()
    assert values["h2s_v"] == 0.5 and values["h2s_simulated"] is True and hazards == []
    clock.now = 10
    values, hazards = monitor.read()
    assert values["h2s_v"] == 4.5
    assert (hazards[0].hazard_class, hazards[0].simulated) == ("H2S", True)


def test_one_failing_channel_does_not_hide_the_other():
    methane, _ = sensor([0])
    h2s, _ = sensor([0], name="h2s", hazard_class="H2S", channel=1)

    def read(channel):
        if channel == 0:
            raise OSError("bus error")
        return 1.25

    assert GasMonitor([methane, h2s], read).read()[0] == {"h2s_v": 2.5, "h2s_ppm": 100.0}


def test_battery_is_omitted_when_absent():
    assert Battery(None).read() == {}
    assert Battery(lambda: 4.0, divider_ratio=0.25).read() == {"battery_v": 16.0}


def test_calibration_gives_r0_from_clean_air_reading():
    from robot.sensors.gas import clean_air_r0

    # 2.5 V of 5 V with RL 20 k -> Rs 20 k; datasheet clean-air Rs/R0 of 4 -> R0 5 k.
    assert clean_air_r0(2.5, 5.0, 20000, 4.0) == 5000
    with pytest.raises(ValueError):
        clean_air_r0(0.0, 5.0, 20000, 4.0)
