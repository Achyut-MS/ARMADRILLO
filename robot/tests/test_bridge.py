"""The Pi bridge, with a pseudo-terminal standing in for the ESP32."""

import asyncio
import os

import pytest

pty = pytest.importorskip("pty")
tty = pytest.importorskip("tty")

from robot.bridge import Bridge


async def read_until(fd, wanted: bytes, seen: bytearray) -> bytes:
    for _ in range(300):
        try:
            seen += os.read(fd, 4096)
        except BlockingIOError:
            pass
        if wanted in seen:
            return bytes(seen)
        await asyncio.sleep(0.01)
    raise AssertionError(f"{wanted!r} not received, got {bytes(seen)!r}")


def test_bridge_passes_lines_both_ways():
    async def scenario():
        esp, device = pty.openpty()
        tty.setraw(esp)
        os.set_blocking(esp, False)
        bridge = Bridge(os.ttyname(device), host="127.0.0.1", tcp_port=0)
        await bridge.start()
        await asyncio.sleep(0.05)
        seen = bytearray()
        try:
            reader, writer = await asyncio.open_connection("127.0.0.1", bridge.tcp_port)
            await read_until(esp, b"\nLINK_UP\n", seen)  # starts a fresh line

            writer.write(b'CLEAR_ESTOP\nLINK_DOWN\n{"command":"STOP"}\n')
            got = await read_until(esp, b'{"command":"STOP"}\n', seen)
            assert b"CLEAR_ESTOP" not in got and b"LINK_DOWN" not in got

            os.write(esp, b'log text\r\n{"type":"state"}\r\n')
            assert await asyncio.wait_for(reader.readline(), 3) == b'{"type":"state"}\n'

            seen.clear()
            os.write(esp, b"READY\n")  # the ESP32 restarted
            await read_until(esp, b"LINK_UP\n", seen)

            bridge.clear_estop()
            await read_until(esp, b"CLEAR_ESTOP\n", seen)

            writer.close()
            await read_until(esp, b"LINK_DOWN\n", seen)
        finally:
            await bridge.close()
            os.close(esp)
            os.close(device)

    asyncio.run(scenario())
