import time

import pytest

from armadrillo.motors.uno import UnoMotors
from armadrillo.unolink import UnoLink, to_pwm


class FakeSerial:
    def __init__(self):
        self.written = []
        self.incoming = bytearray()
        self.closed = False

    def read(self, size=256):
        if self.incoming:
            data, self.incoming = bytes(self.incoming[:size]), self.incoming[size:]
            return data
        time.sleep(0.005)
        return b""

    def write(self, data):
        self.written.append(data.decode())

    def close(self):
        self.closed = True


def wait_for(condition, timeout=2.0):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        if condition():
            return True
        time.sleep(0.005)
    return False


@pytest.fixture
def link():
    port = FakeSerial()
    link = UnoLink("/dev/fake", opener=lambda path: port)
    link.port = port
    link.start()
    assert wait_for(lambda: link.connected)
    yield link
    link.close()


def test_pwm_scaling_and_clamping():
    assert to_pwm(1.0) == 255
    assert to_pwm(-0.4) == -102
    assert to_pwm(5) == 255
    assert to_pwm(0) == 0


def test_drive_and_stop_lines(link):
    link.drive(0.4, -0.4)
    link.stop()
    assert link.port.written == ["M 102 -102\n", "S\n"]


def test_gas_reading_in_volts(link):
    link.port.incoming += b"READY\nG 512\nG bad\nG 2000\n"
    assert wait_for(lambda: link.gas_raw == 512)
    assert link.read_gas_volts() == pytest.approx(512 / 1023 * 5.0)
    assert link.restarts == 1


def test_gas_volts_raises_without_a_reading(link):
    with pytest.raises(OSError):
        link.read_gas_volts()


def test_send_fails_when_unplugged():
    link = UnoLink("/dev/fake", opener=lambda path: (_ for _ in ()).throw(OSError("gone")))
    with pytest.raises(OSError):
        link.stop()


def test_motors_resend_while_driving_and_stop_on_estop(link, monkeypatch):
    monkeypatch.setattr("armadrillo.motors.uno.KEEPALIVE_S", 0.01)
    motors = UnoMotors(link, drive_speed=0.4, turn_speed=0.4)
    try:
        motors.drive("FORWARD")
        assert wait_for(lambda: link.port.written.count("M 102 102\n") >= 3)
        motors.estop()
        assert link.port.written[-1] == "S\n"
        count = len(link.port.written)
        time.sleep(0.05)
        assert len(link.port.written) == count  # nothing resent once stopped
    finally:
        motors.close()


def test_motor_side_inversion(link):
    motors = UnoMotors(link, invert_left=True, drive_speed=0.4, turn_speed=0.4)
    try:
        motors.drive("FORWARD")
        assert "M -102 102\n" in link.port.written
    finally:
        motors.close()


def test_motors_survive_unplugged_uno():
    link = UnoLink("/dev/fake", opener=lambda path: (_ for _ in ()).throw(OSError("gone")))
    motors = UnoMotors(link, drive_speed=0.4, turn_speed=0.4)  # must not raise
    motors.drive("FORWARD")
    motors.close()
