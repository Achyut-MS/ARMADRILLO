import shutil
import signal
import subprocess
import sys
from pathlib import Path

import pytest

SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "clear_estop.sh"


@pytest.mark.skipif(not shutil.which("pgrep"), reason="needs pgrep")
def test_signals_the_gateway_and_not_a_shell_that_mentions_it(tmp_path):
    # Stand-ins: a "gateway" with the real argv shape and an older decoy shell.
    package = tmp_path / "robot"
    package.mkdir()
    (package / "__init__.py").write_text("")
    (package / "__main__.py").write_text(
        "import signal, sys\n"
        "signal.signal(signal.SIGUSR1, lambda *_: sys.exit(42))\n"
        "print('ready', flush=True)\n"
        "signal.pause()\n"
    )
    decoy = subprocess.Popen(["bash", "-c", "sleep 20; : python -m robot"])
    gateway = subprocess.Popen(
        [sys.executable, "-m", "robot"], cwd=tmp_path, stdout=subprocess.PIPE, text=True
    )
    try:
        assert gateway.stdout.readline() == "ready\n"
        subprocess.run([str(SCRIPT)], check=True, capture_output=True)
        assert gateway.wait(timeout=3) == 42
        assert decoy.poll() is None
    finally:
        for process in (decoy, gateway):
            process.send_signal(signal.SIGKILL)
            process.wait()
