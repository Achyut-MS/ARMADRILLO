import asyncio
import json
from pathlib import Path

from jsonschema import Draft202012Validator

SCHEMA = json.loads(
    (Path(__file__).resolve().parents[2] / "Mapping/schema/robot_to_app_v1.schema.json").read_text()
)
VALIDATOR = Draft202012Validator(SCHEMA)


def command(name, seq=0, **extra):
    return {"v": 1, "type": "command", "sequence": seq, "timestamp_ms": 1, "command": name, **extra}


class Client:
    """Minimal stand-in for the app's StreamTransportClient."""

    def __init__(self, reader, writer):
        self.reader, self.writer = reader, writer

    @classmethod
    async def connect(cls, port):
        client = cls(*await asyncio.open_connection("127.0.0.1", port))
        await asyncio.sleep(0.05)
        return client

    async def send(self, packet):
        raw = packet if isinstance(packet, str) else json.dumps(packet)
        self.writer.write((raw + "\n").encode())
        await self.writer.drain()
        await asyncio.sleep(0.05)

    async def receive(self, timeout=2.0):
        line = await asyncio.wait_for(self.reader.readline(), timeout)
        return json.loads(line) if line else None

    async def receive_type(self, kind, timeout=2.0):
        async with asyncio.timeout(timeout):
            while True:
                packet = await self.receive(timeout)
                if packet is None or packet["type"] == kind:
                    return packet

    async def close(self):
        self.writer.close()
        await asyncio.sleep(0.05)
