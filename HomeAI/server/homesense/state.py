import asyncio
import time

from . import db
from .config import settings


class Hub:
    def __init__(self) -> None:
        self._clients: set = set()
        self._lock = asyncio.Lock()

    async def register(self, ws) -> None:
        async with self._lock:
            self._clients.add(ws)

    async def unregister(self, ws) -> None:
        async with self._lock:
            self._clients.discard(ws)

    async def publish(self, message: dict) -> None:
        async with self._lock:
            clients = list(self._clients)
        dead = []
        for ws in clients:
            try:
                await ws.send_json(message)
            except Exception:
                dead.append(ws)
        if dead:
            async with self._lock:
                for ws in dead:
                    self._clients.discard(ws)


class RoomState:
    def __init__(self, hub: Hub) -> None:
        self.hub = hub
        self.lock = asyncio.Lock()
        self.identity_sender = None
        self.nodes: dict[str, dict] = {}
        self.face_person: str | None = None
        self.face_conf = 0.0
        self.face_ts = 0.0
        self.prev_present = False
        self.pushed_person: str | None = None

    @property
    def esp_addr(self):
        now = time.time()
        for n in self.nodes.values():
            if (now - n["last_ts"]) < settings.present_ttl and n.get("addr"):
                return n["addr"]
        return None

    def send_wifi_config_all(self, ssid: str, password: str, server_ip: str | None = None) -> int:
        if not self.identity_sender:
            return 0
        now = time.time()
        count = 0
        for n in self.nodes.values():
            if (now - n["last_ts"]) < settings.present_ttl and n.get("addr"):
                if self.identity_sender.send_wifi_config(n["addr"], ssid, password, server_ip):
                    count += 1
        return count

    def snapshot(self) -> dict:
        now = time.time()
        online_nodes = {
            k: v for k, v in self.nodes.items()
            if (now - v["last_ts"]) < settings.present_ttl
        }
        online = len(online_nodes) > 0

        # Room presence: true if any online node detects presence
        present = False
        max_conf = 0.0
        active_esp = None

        for n in online_nodes.values():
            p = n["payload"]
            if p.get("present"):
                present = True
            conf = float(p.get("confidence", 0.0))
            if conf > max_conf or active_esp is None:
                max_conf = conf
                active_esp = p

        if not active_esp and online_nodes:
            latest = max(online_nodes.values(), key=lambda x: x["last_ts"])
            active_esp = latest["payload"]

        esp = active_esp or {}

        person = None
        person_conf = 0.0
        if present:
            if self.face_person and (now - self.face_ts) < settings.face_ttl:
                person, person_conf = self.face_person, self.face_conf
            elif esp.get("person"):
                person, person_conf = esp.get("person"), esp.get("person_conf", 0.0)

        nodes_list = []
        for name, n in sorted(self.nodes.items()):
            p = n["payload"]
            is_node_online = (now - n["last_ts"]) < settings.present_ttl
            nodes_list.append({
                "device": name,
                "online": is_node_online,
                "ip": p.get("wifi", {}).get("ip") or (n["addr"][0] if n.get("addr") else "-"),
                "present": bool(p.get("present")) if is_node_online else False,
                "confidence": p.get("confidence", 0.0) if is_node_online else 0.0,
                "radar": p.get("radar"),
                "csi": p.get("csi"),
                "uptime": p.get("uptime"),
                "last_seen_sec": round(now - n["last_ts"], 1),
            })

        device_label = None
        if len(online_nodes) == 1:
            device_label = list(online_nodes.keys())[0]
        elif len(online_nodes) > 1:
            device_label = f"{len(online_nodes)} thiết bị ({', '.join(sorted(online_nodes.keys()))})"

        return {
            "type": "state",
            "online": online,
            "connected_count": len(online_nodes),
            "total_nodes": len(self.nodes),
            "nodes": nodes_list,
            "present": present,
            "confidence": max_conf if online else 0.0,
            "person": person,
            "person_conf": person_conf,
            "device": device_label,
            "uptime": esp.get("uptime"),
            "radar": esp.get("radar"),
            "csi": esp.get("csi"),
            "wifi": esp.get("wifi"),
            "last_face": (
                {"person": self.face_person, "ts": self.face_ts, "confidence": self.face_conf}
                if self.face_person
                else None
            ),
            "server_ts": now,
        }

    async def _push_identity_to_esp(self) -> None:
        if not self.identity_sender:
            return
        snap = self.snapshot()
        person = snap["person"] if snap["present"] else None
        if person == self.pushed_person:
            return
        self.pushed_person = person
        now = time.time()
        for n in self.nodes.values():
            if (now - n["last_ts"]) < settings.present_ttl and n.get("addr"):
                self.identity_sender.send_identity(n["addr"], person, snap["person_conf"])

    async def update_from_esp(self, payload: dict, addr=None) -> None:
        now = time.time()
        device_name = payload.get("device") or (addr[0] if addr else "ESP32")
        async with self.lock:
            self.nodes[device_name] = {
                "device": device_name,
                "addr": addr,
                "last_ts": now,
                "payload": payload,
            }
            online_nodes = [
                n for n in self.nodes.values()
                if (now - n["last_ts"]) < settings.present_ttl
            ]
            present = any(bool(n["payload"].get("present")) for n in online_nodes)
            entered, exited = False, False
            if present and not self.prev_present:
                entered = True
            elif not present and self.prev_present:
                exited = True
            self.prev_present = present

        if entered:
            event = db.add_event("enter", None, f"{device_name}: radar+csi")
            await self.hub.publish({"type": "event", **event})
        elif exited:
            event = db.add_event("exit", None, None)
            await self.hub.publish({"type": "event", **event})
            self.face_person = None
            self.face_conf = 0.0

        await self._push_identity_to_esp()
        await self.hub.publish({"type": "state", "data": self.snapshot()})

    async def on_face(self, person: str, confidence: float, ts: float | None = None) -> dict:
        ts = ts or time.time()
        self.face_person = person
        self.face_conf = confidence
        self.face_ts = ts
        event = db.add_event("face", person, f"conf={confidence:.2f}", ts=ts)
        await self._push_identity_to_esp()
        await self.hub.publish({"type": "event", **event})
        await self.hub.publish({"type": "state", "data": self.snapshot()})
        return event
