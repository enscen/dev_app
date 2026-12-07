import asyncio
import json
import time

from .config import settings


class StateProtocol(asyncio.DatagramProtocol):
    def __init__(self, room) -> None:
        self.room = room
        self.transport = None

    def connection_made(self, transport) -> None:
        self.transport = transport

    def datagram_received(self, data: bytes, addr) -> None:
        try:
            payload = json.loads(data.decode("utf-8"))
        except (ValueError, UnicodeDecodeError):
            return
        if payload.get("type") != "state":
            return
        asyncio.get_event_loop().create_task(self.room.update_from_esp(payload, addr))


class EchoProtocol(asyncio.DatagramProtocol):
    def __init__(self) -> None:
        self.transport = None
        self._count = 0
        self._window_start = time.time()
        self._pps = 0.0

    def connection_made(self, transport) -> None:
        self.transport = transport

    def datagram_received(self, data: bytes, addr) -> None:
        self.transport.sendto(data, addr)
        self._count += 1
        now = time.time()
        if now - self._window_start >= 1.0:
            self._pps = self._count / (now - self._window_start)
            self._count = 0
            self._window_start = now

    @property
    def pps(self) -> float:
        return self._pps


class IdentitySender(asyncio.DatagramProtocol):
    def __init__(self) -> None:
        self.transport = None

    def connection_made(self, transport) -> None:
        self.transport = transport

    def datagram_received(self, data: bytes, addr) -> None:
        pass

    def send_identity(self, addr, person, person_conf) -> None:
        if not self.transport or not addr:
            return
        msg = json.dumps(
            {"type": "identity", "person": person, "person_conf": person_conf}
        ).encode("utf-8")
        self.transport.sendto(msg, (addr[0], settings.esp_port))

    def send_wifi_config(self, addr, ssid: str, password: str, server_ip: str | None = None) -> bool:
        if not self.transport or not addr:
            return False
        payload = {"cmd": "wifi_set", "ssid": ssid, "password": password}
        if server_ip:
            payload["server_ip"] = server_ip
        msg = json.dumps(payload).encode("utf-8")
        self.transport.sendto(msg, (addr[0], settings.esp_port))
        return True


async def start_udp(room, echo_proto: EchoProtocol) -> dict:
    loop = asyncio.get_event_loop()
    state_transport, _ = await loop.create_datagram_endpoint(
        lambda: StateProtocol(room),
        local_addr=("0.0.0.0", settings.state_port),
    )
    echo_transport, _ = await loop.create_datagram_endpoint(
        lambda: echo_proto,
        local_addr=("0.0.0.0", settings.ping_port),
    )
    identity_transport, identity_proto = await loop.create_datagram_endpoint(
        IdentitySender,
        local_addr=("0.0.0.0", 0),
    )
    room.identity_sender = identity_proto
    return {
        "state": state_transport,
        "echo": echo_transport,
        "identity": identity_transport,
    }
