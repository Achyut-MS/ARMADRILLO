"""Builds the stack from config and runs the periodic loops."""

from __future__ import annotations

import asyncio
import logging
from concurrent.futures import ThreadPoolExecutor

from person1_localization import EncoderGeometry, EngineConfig
from person1_localization.sensors import RealEncoderSource, RealImuSource

from .config.loader import resolve
from .gateway.packetlog import PacketLog
from .gateway.server import Gateway
from .localization.service import LocalizationService, load_landmarks
from .localization.simulated import SimulatedRobot
from .sensors.gas import GasMonitor, GasSensor

log = logging.getLogger(__name__)


def simulated(cfg: dict, section: str) -> bool:
    return bool(cfg["simulate_all"] or cfg[section]["simulate"])


def build_motors(cfg: dict):
    m = cfg["motors"]
    safety = dict(
        watchdog_ms=m["watchdog_ms"],
        drive_speed=m["drive_speed"],
        turn_speed=m["turn_speed"],
        latch_path=resolve(cfg["paths"]["estop_latch"]),
    )
    if simulated(cfg, "motors"):
        from .motors.simulated import SimulatedMotors

        return SimulatedMotors(**safety)
    from .motors.gpio import GpioMotors

    return GpioMotors(m["left_channels"], m["right_channels"], mode=m["mode"], **safety)


def _geometry(cfg: dict) -> EncoderGeometry:
    keys = ("wheel_radius_m", "ticks_per_revolution", "track_width_m")
    measured = {key: cfg["geometry"][key] for key in keys}
    if all(value is not None for value in measured.values()):
        return EncoderGeometry(**measured)
    if not simulated(cfg, "encoders"):
        raise ValueError("geometry is TBD: measure it before using real encoders")
    return EncoderGeometry(**{key: cfg["simulation"][key] for key in keys})


def _open_bus(number: int):
    from smbus2 import SMBus

    return SMBus(number)


def landmarks_for(cfg: dict) -> dict:
    """Surveyed landmarks; simulation-only ones are added when encoders are fake."""

    surveyed = load_landmarks(resolve(cfg["localization"]["landmarks_file"]))
    if not simulated(cfg, "encoders"):
        return surveyed
    fake = {name: tuple(xy) for name, xy in cfg["simulation"]["landmarks"].items()}
    return {**fake, **surveyed}


def build_drill(cfg: dict):
    from .motors.drill import Drill, GpioOutput, SimulatedOutput

    drill = cfg["drill"]
    watchdog = cfg["motors"]["watchdog_ms"]
    if simulated(cfg, "drill"):
        return Drill(SimulatedOutput(), watchdog_ms=watchdog, simulated=True)
    if drill["in1"] is None or drill["in2"] is None:
        raise ValueError("drill pins are TBD: set drill.in1 and drill.in2")
    return Drill(GpioOutput(drill["in1"], drill["in2"]), watchdog_ms=watchdog)


def build_localization(cfg: dict, motors) -> LocalizationService:
    geometry = _geometry(cfg)
    sim = cfg["simulation"]
    robot = SimulatedRobot(
        lambda: motors.outputs, geometry, sim["max_speed_m_s"], sim["max_turn_deg_s"]
    )
    if simulated(cfg, "encoders"):
        read_ticks = robot.read_ticks
    else:
        from .sensors.encoders import QuadratureEncoders

        read_ticks = QuadratureEncoders(cfg["encoders"]["left"], cfg["encoders"]["right"]).read_ticks

    if simulated(cfg, "imu"):
        read_yaw = robot.read_yaw_deg
    else:
        from .sensors import imu

        settings = cfg["imu"]
        driver = {"bno055": imu.Bno055, "mpu6050": imu.Mpu6050}[settings["model"]]
        address = {} if settings["address"] is None else {"address": settings["address"]}
        device = driver(_open_bus(settings["i2c_bus"]), **address)
        read_yaw = imu.YawReference(device.read_yaw_deg, invert=settings["invert"])

    loc = cfg["localization"]
    return LocalizationService(
        EngineConfig(geometry, update_rate_hz=loc["update_rate_hz"], max_tick_delta=loc["max_tick_delta"]),
        RealEncoderSource(read_ticks),
        RealImuSource(read_yaw),
        landmarks_for(cfg),
    )


def build_gas(cfg: dict) -> tuple:
    """Returns (monitor or None, adc or None). Gas failure never stops driving."""

    gas = cfg["gas"]
    sim = simulated(cfg, "gas")
    adc = None
    try:
        if sim:
            volts = cfg["gas_simulation"]["adc_volts"]
            read = volts.__getitem__
        elif gas.get("source") == "glyph":
            from .sensors import glyph

            adc = glyph.GlyphAdc(gas["serial_port"])
            read = adc.read_volts
        elif gas.get("source") == "pcf8591":
            from .sensors.pcf8591 import Pcf8591

            adc = Pcf8591(
                _open_bus(gas["i2c_bus"]),
                gas["adc_address"],
                samples=int(gas.get("pcf8591_samples", 16)),
            )
            read = adc.read_volts
        else:
            from .sensors.ads1115 import Ads1115

            adc = Ads1115(_open_bus(gas["i2c_bus"]), gas["adc_address"])
            read = adc.read_volts
        sensors = []
        for entry in gas["sensors"]:
            settings = {k: v for k, v in entry.items() if k not in ("clean_air_ratio", "fitted")}
            # A sensor that is not wired up exists only for its test mode.
            if not sim and not entry.get("fitted", True):
                if not (gas["h2s_test_mode"] and entry["name"] == "h2s"):
                    continue
            if sim:
                settings.update(cfg["gas_simulation"]["calibration"], simulated=True)
            missing = [k for k in ("divider_ratio", "load_resistor_ohm") if settings[k] is None]
            if "divider_ratio" in missing:
                log.error("gas sensor %s disabled: divider_ratio is TBD", entry["name"])
                continue
            rise_alert = settings.get("alert_rise_v") is not None
            if missing:
                settings["r0_ohm"] = None  # no ppm
                settings["load_resistor_ohm"] = 0
            untuned = [k for k in ("r0_ohm", "curve_a", "curve_b", "threshold_ppm") if settings[k] is None]
            if untuned and not rise_alert:
                log.warning("gas sensor %s: TBD %s, no hazards from it", entry["name"], untuned)
            sensors.append(GasSensor(**settings))
        tests = {}
        if gas["h2s_test_mode"]:
            log.warning("H2S TEST MODE: h2s values are synthetic")
            tests["h2s"] = cfg["h2s_test"]
        monitor = GasMonitor(
            sensors, read, confidence=gas["hazard_confidence"],
            rearm_fraction=gas["rearm_fraction"], test_modes=tests,
        )
        return monitor, adc
    except Exception:
        log.exception("gas subsystem unavailable")
        return None, None


def build_status_led(cfg: dict):
    """Returns the light or None. A light failure never stops driving."""

    led = cfg.get("status_led")
    if not led or simulated(cfg, "status_led"):
        return None
    try:
        from .status_led import gpio_status_led

        return gpio_status_led(led["red"], led["green"], led["blue"])
    except Exception:
        log.exception("status light unavailable")
        return None


def build_battery(cfg: dict, adc):
    from .sensors.battery import Battery

    battery = cfg["battery"]
    if simulated(cfg, "battery"):
        volts = battery["sim_volts"]
        return Battery(None if volts is None else lambda: volts)
    if (
        battery["source"] != "ads1115"
        or not hasattr(adc, "read_volts")
        or cfg["gas"].get("source") not in (None, "ads1115")
        or battery["divider_ratio"] is None
    ):
        return Battery(None)
    return Battery(lambda: adc.read_volts(battery["channel"]), battery["divider_ratio"])


class RobotApp:
    def __init__(
        self, cfg, motors, localization, gas, battery, packet_log, status_led=None, adc=None,
        drill=None,
    ) -> None:
        self.status_led, self.adc, self.drill = status_led, adc, drill
        self.cfg, self.motors, self.localization = cfg, motors, localization
        self.gas, self.battery, self.packet_log = gas, battery, packet_log
        gateway = cfg["gateway"]
        self.gateway = Gateway(
            motors, localization, host=gateway["host"], port=gateway["port"],
            packet_log=packet_log, on_connect=gas.rearm if gas else None, drill=drill,
        )
        engine_hz, state_hz = cfg["localization"]["update_rate_hz"], gateway["state_rate_hz"]
        if engine_hz % state_hz:
            raise ValueError("gateway.state_rate_hz must divide localization.update_rate_hz")
        self._publish_every = engine_hz // state_hz
        self._tasks: list[asyncio.Task] = []
        # Separate threads: a slow gas read must not delay localization.
        self._pose_thread = ThreadPoolExecutor(1, "pose")
        self._sensor_thread = ThreadPoolExecutor(1, "sensors")

    async def start(self) -> None:
        self.motors.start_watchdog()
        if self.drill:
            self.drill.start_watchdog()
        await self.gateway.start()
        self._tasks = [asyncio.create_task(self._pose_loop()), asyncio.create_task(self._sensor_loop())]
        if self.status_led:
            self._tasks.append(asyncio.create_task(self._light_loop()))

    async def wait(self) -> None:
        """Returns only if a loop dies, re-raising its error."""

        done, _ = await asyncio.wait(self._tasks, return_when=asyncio.FIRST_COMPLETED)
        for task in done:
            task.result()

    async def close(self) -> None:
        self.motors.stop()
        if self.drill:
            self.drill.off()
        for task in self._tasks:
            task.cancel()
        await asyncio.gather(*self._tasks, return_exceptions=True)
        await self.gateway.close()
        self.motors.close()
        if self.drill:
            self.drill.close()
        if self.status_led:
            self.status_led.close()
        if hasattr(self.adc, "close"):
            self.adc.close()
        self._pose_thread.shutdown(wait=False)
        self._sensor_thread.shutdown(wait=False)
        if self.packet_log:
            self.packet_log.close()

    async def _every(self, period_s: float, work) -> None:
        loop = asyncio.get_running_loop()
        deadline = loop.time()
        failing = False
        while True:
            try:
                await work()
                failing = False
            except Exception:
                if not failing:  # log the first of a run, not every cycle
                    log.exception("periodic work failed")
                failing = True
            deadline = max(deadline + period_s, loop.time() - 1.0)
            await asyncio.sleep(max(0.0, deadline - loop.time()))

    async def _light_loop(self) -> None:
        async def work() -> None:
            self.status_led.show(
                estop=self.motors.estop_latched,
                gas_alert=bool(self.gas and self.gas.alerting),
                driving=self.motors.outputs != (0.0, 0.0),
                headlamp=self.gateway.headlamp,
            )

        await self._every(0.1, work)

    async def _pose_loop(self) -> None:
        loop = asyncio.get_running_loop()
        count = 0

        async def work() -> None:
            nonlocal count
            # A failed read publishes nothing, so the app shows POSITION STALE.
            state = await loop.run_in_executor(self._pose_thread, self.localization.step)
            if count % self._publish_every == 0:
                self.gateway.publish_state(state)
            count += 1

        await self._every(self.localization.period_s, work)

    async def _sensor_loop(self) -> None:
        loop = asyncio.get_running_loop()

        def read():
            values, hazards = self.gas.read() if self.gas else ({}, [])
            values.update(self.battery.read())
            return values, hazards

        async def work() -> None:
            values, hazards = await loop.run_in_executor(self._sensor_thread, read)
            values["estop_latched"] = self.motors.estop_latched
            values["led_on"] = self.gateway.headlamp
            if self.drill:
                values["drill_on"] = self.drill.running
                if self.drill.simulated:
                    values["drill_simulated"] = True
            self.gateway.publish_telemetry(values)
            if hazards:
                x_m, y_m = self.localization.position
                for hazard in hazards:
                    self.gateway.publish_hazard(
                        hazard.hazard_class, hazard.confidence, x_m, y_m, hazard.simulated
                    )

        await self._every(1.0 / self.cfg["gateway"]["telemetry_rate_hz"], work)


def build(cfg: dict) -> RobotApp:
    motors = build_motors(cfg)  # first: outputs are off from here on
    drill = None
    try:
        drill = build_drill(cfg)
        localization = build_localization(cfg, motors)
        gas, adc = build_gas(cfg)
        packet_log = PacketLog(
            resolve(cfg["paths"]["packet_log"]), cfg["packet_log"]["max_bytes"],
            cfg["packet_log"]["backups"],
        )
        return RobotApp(
            cfg, motors, localization, gas, build_battery(cfg, adc), packet_log,
            status_led=build_status_led(cfg), adc=adc, drill=drill,
        )
    except BaseException:
        if drill:
            drill.close()
        motors.close()
        raise
