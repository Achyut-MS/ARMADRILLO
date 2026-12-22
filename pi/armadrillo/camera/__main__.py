"""python -m armadrillo.camera [--config PATH]"""

import argparse
import logging
import signal
import threading

from ..app import simulated
from ..config import load_config
from .server import MjpegServer
from .sources import open_source


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m armadrillo.camera")
    parser.add_argument("--config")
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    cfg = load_config(args.config)
    camera = cfg["camera"]
    sim = simulated(cfg, "camera")
    server = MjpegServer(
        lambda: open_source(sim, camera["width"], camera["height"]),
        host=camera["host"], port=camera["port"], fps=camera["fps"],
    )
    stop = threading.Event()
    for number in (signal.SIGINT, signal.SIGTERM):
        signal.signal(number, lambda *_: stop.set())
    server.start()
    stop.wait()
    server.close()


if __name__ == "__main__":
    main()
