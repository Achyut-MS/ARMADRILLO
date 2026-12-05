"""python -m robot [--config PATH] [--with-camera] [--h2s-test-mode]"""

import argparse
import asyncio
import logging
import signal
import subprocess
import sys

from .app import build
from .config.loader import load_config

log = logging.getLogger("robot")


async def run(cfg: dict) -> None:
    app = build(cfg)
    stop = asyncio.Event()
    loop = asyncio.get_running_loop()
    try:
        for number in (signal.SIGINT, signal.SIGTERM):
            loop.add_signal_handler(number, stop.set)
        if hasattr(signal, "SIGUSR1"):
            # The only ESTOP clear path: a local signal (scripts/clear_estop.sh).
            loop.add_signal_handler(signal.SIGUSR1, app.motors.clear_estop)
    except NotImplementedError:
        pass
    try:
        await app.start()
        stopping = asyncio.create_task(stop.wait())
        waiting = asyncio.create_task(app.wait())
        done, _ = await asyncio.wait({stopping, waiting}, return_when=asyncio.FIRST_COMPLETED)
        for task in done:
            task.result()
        stopping.cancel()
        waiting.cancel()
    finally:
        await app.close()  # motors off, whatever happened


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m robot")
    parser.add_argument("--config")
    parser.add_argument("--with-camera", action="store_true", help="also run the camera process")
    parser.add_argument("--h2s-test-mode", action="store_true", help="synthetic H2S curve")
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    cfg = load_config(args.config)
    if args.h2s_test_mode:
        cfg["gas"]["h2s_test_mode"] = True
    camera = None
    if args.with_camera:
        extra = ["--config", args.config] if args.config else []
        camera = subprocess.Popen([sys.executable, "-m", "robot.camera", *extra])
    try:
        asyncio.run(run(cfg))
    finally:
        if camera:
            camera.terminate()
            camera.wait(timeout=5)


if __name__ == "__main__":
    main()
