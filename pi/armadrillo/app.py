"""Builds the stack from config and runs the periodic loops."""

from __future__ import annotations

import asyncio
import logging
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Optional

from .config import resolve
from .gateway.packetlog import PacketLog
from .gateway.server import Gateway
from .localization.commanded import (
    TICKS_PER_REVOLUTION,
    WHEEL_RADIUS_M,
    CommandedOdometry,
    SimulatedYaw,
)
from .localization.service import LocalizationService, load_landmarks
from .mapping import EncoderGeometry, EngineConfig
from .mapping.sensors import RealEncoderSource, RealImuSource
from .sensors.gas import GasMonitor, GasSensor

log = logging.getLogger(__name__)

TRACK_WIDTH_M = 0.15  # the engine requires one; heading comes from the IMU, so it is unused


def simulated(cfg: dict, section: str) -> bool:
    return bool(cfg["simulate_all"] or cfg[section]["simulate"])


def build_link(cfg: dict):
    """The UNO serial link, or None when motors and gas are both simulated."""

    if simulated(cfg, "motors") and simulated(cfg, "gas"):
        return None
    from .unolink import UnoLink

    link = UnoLink(cfg["uno"]["port"])
    link.start()
    return link


def build_motors(cfg: dict, link):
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
    from .motors.uno import UnoMotors

    return UnoMotors(link, invert_left=m["invert_left"], invert_right=m["invert_right"], **safety)


def build_localization(cfg: dict, motors) -> LocalizationService:
    odo, loc = cfg["odometry"], cfg["localization"]
    geometry = EncoderGeometry(WHEEL_RADIUS_M, TICKS_PER_REVOLUTION, TRACK_WIDTH_M)
    ticks = CommandedOdometry(lambda: motors.outputs, geometry, odo["full_speed_m_s"])
    if simulated(cfg, "imu"):
        read_yaw = SimulatedYaw(lambda: motors.outputs, odo["sim_max_turn_deg_s"]).read_yaw_deg
    else:
        from .sensors import imu

        settings = cfg["imu"]
        from smbus2 import SMBus

        device = imu.Mpu6050(
            SMBus(settings["i2c_bus"]),
            address=settings["address"],
            max_calibration_spread_deg_s=float(settings["max_calibration_spread_deg_s"]),
        )
        read_yaw = imu.YawReference(device.read_yaw_deg, invert=settings["invert"])
    return LocalizationService(
        EngineConfig(geometry, update_rate_hz=loc["update_rate_hz"], max_tick_delta=odo["max_tick_delta"]),
        RealEncoderSource(ticks.read_ticks),
        RealImuSource(read_yaw),
        load_landmarks(resolve(loc["landmarks_file"])),
    )


def build_gas(cfg: dict, link) -> Optional[GasMonitor]:
    """The gas monitor, or None. Gas failure never stops driving."""

    gas = cfg["gas"]
    try:
        if simulated(cfg, "gas"):
            volts = float(cfg["gas_simulation"]["volts"])
            read = lambda channel: volts  # noqa: E731
        else:
            read = link.read_gas_volts
        sensors = []
        for entry in gas["sensors"]:
            settings = dict(entry)
            if settings["divider_ratio"] is None:
                log.error("gas sensor %s disabled: divider_ratio is TBD", entry["name"])
                continue
            if settings["load_resistor_ohm"] is None:
                settings["r0_ohm"] = None  # no ppm without the load resistor
                settings["load_resistor_ohm"] = 0
            sensors.append(GasSensor(**settings, simulated=simulated(cfg, "gas")))
        return GasMonitor(
            sensors, read, confidence=gas["hazard_confidence"], rearm_fraction=gas["rearm_fraction"]
        )
    except Exception:
        log.exception("gas subsystem unavailable")
        return None


def build_light(cfg: dict):
    """The white light or None. A light failure never stops driving."""

    light = cfg["light"]
    if simulated(cfg, "light"):
        return None
    try:
        from .led import gpio_white_light

        return gpio_white_light(light["red"], light["green"], light["blue"])
    except Exception:
        log.exception("light unavailable")
        return None


def _read_cpu_temp_c() -> Optional[float]:
    thermal = Path("/sys/class/thermal/thermal_zone0/temp")
    try:
        if thermal.exists():
            return round(int(thermal.read_text(encoding="utf-8").strip()) / 1000.0, 1)
    except (OSError, ValueError):
        pass
    return None


class RobotApp:
    def __init__(self, cfg, link, motors, localization, gas, packet_log, light=None) -> None:
        self.cfg, self.link, self.motors, self.localization = cfg, link, motors, localization
        self.gas, self.packet_log, self.light = gas, packet_log, light
        self._odometry_ok = 1
        self._started_at: Optional[float] = None
        gateway = cfg["gateway"]
        self.gateway = Gateway(
            motors, localization, host=gateway["host"], port=gateway["port"],
            packet_log=packet_log, on_connect=gas.rearm if gas else None,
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
        self._started_at = time.monotonic()
        self.motors.start_watchdog()
        await self.gateway.start()
        self._tasks = [
            asyncio.create_task(self._sensor_loop()),
            asyncio.create_task(self._pose_loop()),
        ]

    async def wait(self) -> None:
        """Returns only if a loop dies, re-raising its error."""

        done, _ = await asyncio.wait(self._tasks, return_when=asyncio.FIRST_COMPLETED)
        for task in done:
            task.result()

    async def close(self) -> None:
        self.motors.stop()
        for task in self._tasks:
            task.cancel()
        await asyncio.gather(*self._tasks, return_exceptions=True)
        await self.gateway.close()
        self.motors.close()
        if self.link:
            self.link.close()
        if self.light:
            self.light.close()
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

    async def _pose_loop(self) -> None:
        loop = asyncio.get_running_loop()
        count = 0

        async def work() -> None:
            nonlocal count
            # A failed read publishes nothing, so the app shows POSITION STALE.
            try:
                state = await loop.run_in_executor(self._pose_thread, self.localization.step)
                self._odometry_ok = 1
            except Exception:
                self._odometry_ok = 0
                raise
            if count % self._publish_every == 0:
                self.gateway.publish_state(state)
            count += 1

        await self._every(self.localization.period_s, work)

    async def _sensor_loop(self) -> None:
        loop = asyncio.get_running_loop()
        cfg = self.cfg

        def read():
            return self.gas.read() if self.gas else ({}, [])

        async def work() -> None:
            values, hazards = await loop.run_in_executor(self._sensor_thread, read)
            values["estop_latched"] = self.motors.estop_latched
            values["odometry_mode"] = "simulated" if simulated(cfg, "motors") else "commanded"
            values["odometry_simulated"] = simulated(cfg, "motors")
            values["odometry_ok"] = self._odometry_ok
            values["odometry_calibrated"] = 1 if cfg["odometry"]["calibrated"] else 0
            values["imu_simulated"] = simulated(cfg, "imu")
            values["gas_simulated"] = bool(simulated(cfg, "gas"))
            values["gas_ready"] = 1 if (self.gas and self.gas.all_ready) else 0
            values["gas_preheat_remaining_s"] = self.gas.preheat_remaining_s() if self.gas else 0
            values["gas_baseline_set"] = 1 if (self.gas and self.gas.baseline_set) else 0
            values["drill_fitted"] = 0  # the drill has its own battery and is not controlled
            values["uno_connected"] = 1 if (self.link is None or self.link.connected) else 0
            values["uptime_s"] = round(time.monotonic() - self._started_at, 1) if self._started_at else 0.0
            values["motors_state"] = getattr(self.motors, "state_name", "idle")
            values["watchdog_trips"] = getattr(self.motors, "watchdog_trips", 0)
            cpu_temp = _read_cpu_temp_c()
            if cpu_temp is not None:
                values["cpu_temp_c"] = cpu_temp
            self.gateway.publish_telemetry(values)
            for hazard in hazards:
                x_m, y_m = self.localization.position
                self.gateway.publish_hazard(
                    hazard.hazard_class, hazard.confidence, x_m, y_m, hazard.simulated
                )

        await self._every(1.0 / cfg["gateway"]["telemetry_rate_hz"], work)


def build(cfg: dict) -> RobotApp:
    link = build_link(cfg)
    motors = None
    try:
        motors = build_motors(cfg, link)  # first: outputs are off from here on
        localization = build_localization(cfg, motors)
        gas = build_gas(cfg, link)
        packet_log = PacketLog(
            resolve(cfg["paths"]["packet_log"]), cfg["packet_log"]["max_bytes"],
            cfg["packet_log"]["backups"],
        )
        return RobotApp(cfg, link, motors, localization, gas, packet_log, light=build_light(cfg))
    except BaseException:
        if motors:
            motors.close()
        if link:
            link.close()
        raise
