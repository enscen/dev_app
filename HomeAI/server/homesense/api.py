import time
import json
from pathlib import Path

from fastapi import APIRouter, Depends, Header, HTTPException, Query, WebSocket, WebSocketDisconnect
from pydantic import BaseModel

from . import db
from .config import settings

router = APIRouter()
_START = time.time()


async def check_token(token: str = Query(""), x_auth_token: str | None = Header(None)) -> None:
    expected = settings.token
    provided = x_auth_token or token
    if not expected or provided != expected:
        raise HTTPException(status_code=401, detail="invalid token")


class FaceEvent(BaseModel):
    person: str
    confidence: float = 0.0
    ts: float | None = None


class SimEvent(BaseModel):
    present: bool
    person: str | None = None
    confidence: float = 0.0


class WifiConfig(BaseModel):
    ssid: str
    password: str = ""
    server_ip: str | None = None
    device: str | None = None


class FlashFirmwareRequest(BaseModel):
    port: str | None = None
    erase_first: bool = False
    wifi_ssid: str | None = None
    wifi_pass: str | None = None
    server_ip: str | None = None
    device: str | None = None


class OtaRequest(BaseModel):
    ip: str
    url: str | None = None


class BlinkRequest(BaseModel):
    ip: str
    duration: int = 20


def get_local_ip() -> str:
    import socket
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


def build_router(room, hub, echo_proto) -> APIRouter:
    @router.get("/api/health")
    async def health_endpoint() -> dict:
        return {
            "ok": True,
            "esp_pps": round(echo_proto.pps, 1),
            "uptime": time.time() - _START,
            "server_ip": get_local_ip(),
        }

    @router.get("/api/state", dependencies=[Depends(check_token)])
    async def get_state() -> dict:
        snap = room.snapshot()
        snap["server_ip"] = get_local_ip()
        return snap

    @router.get("/api/events", dependencies=[Depends(check_token)])
    async def get_events(limit: int = 100, since: float | None = None) -> list[dict]:
        return db.list_events(limit=limit, since=since)

    @router.post("/api/events/face", dependencies=[Depends(check_token)])
    async def post_face(body: FaceEvent) -> dict:
        return await room.on_face(body.person, body.confidence, body.ts)

    @router.post("/api/simulate", dependencies=[Depends(check_token)])
    async def simulate(body: SimEvent) -> dict:
        payload = {
            "type": "state",
            "device": "simulator",
            "present": body.present,
            "confidence": 0.99 if body.present else 0.0,
            "person": body.person,
            "person_conf": body.confidence,
            "radar": {"ok": True, "state": 1 if body.present else 0, "mov_cm": 120, "stat_cm": 0, "det_cm": 300, "mov_e": 70, "stat_e": 0},
            "csi": {"motion": 40.0 if body.present else 1.0, "present": body.present, "rssi": -50, "pps": 50},
            "wifi": {"ok": True, "ip": "0.0.0.0"},
            "uptime": 0,
        }
        await room.update_from_esp(payload, None)
        return room.snapshot()

    @router.post("/api/device/wifi", dependencies=[Depends(check_token)])
    async def set_device_wifi(body: WifiConfig) -> dict:
        if not room.identity_sender:
            raise HTTPException(status_code=400, detail="UDP identity sender chưa sẵn sàng")
        count = room.send_wifi_config_all(body.ssid, body.password, body.server_ip)
        if count == 0:
            raise HTTPException(status_code=400, detail="Không có thiết bị ESP32 nào trực tuyến")
        return {"ok": True, "count": count, "new_ssid": body.ssid, "server_ip": body.server_ip}

    @router.post("/api/device/usb", dependencies=[Depends(check_token)])
    def set_device_usb(body: WifiConfig) -> dict:
        import sys
        extra_path = r"D:\esp\idf-tools\python_env\idf5.5_py3.11_env\Lib\site-packages"
        if extra_path not in sys.path:
            sys.path.append(extra_path)
        import json as _json
        import serial
        import serial.tools.list_ports

        candidate_ports = []
        for p in serial.tools.list_ports.comports():
            if p.vid == 0x303A or (p.vid and p.vid == 0x303a):
                candidate_ports.append(p.device)
        if not candidate_ports:
            for p in serial.tools.list_ports.comports():
                desc = (p.description or "").lower()
                if ("usb" in desc or "serial" in desc) and "bluetooth" not in desc:
                    candidate_ports.append(p.device)

        if not candidate_ports:
            raise HTTPException(status_code=404, detail="Không tìm thấy board ESP32 nào cắm cổng USB!")

        payload_data = {
            "cmd": "wifi_set",
            "ssid": body.ssid,
            "password": body.password,
            "server_ip": body.server_ip
        }
        if body.device:
            payload_data["device"] = body.device
        payload = _json.dumps(payload_data)

        results = []
        for port in candidate_ports:
            s = None
            try:
                s = serial.Serial(port, 115200, timeout=1, dsrdtr=False, rtscts=False)
                s.dtr = False
                s.rts = False
                time.sleep(0.3)
                s.write((payload + "\n").encode("utf-8"))
                s.flush()
                resp = ""
                start = time.time()
                while time.time() - start < 1.5:
                    line = s.readline().decode("utf-8", errors="replace").strip()
                    if "usb config applied" in line or "ok" in line:
                        resp = line
                        break
                results.append({"port": port, "ok": True, "response": resp})
            except Exception as e:
                results.append({"port": port, "ok": False, "error": str(e)})
            finally:
                if s and s.is_open:
                    try:
                        s.close()
                    except Exception:
                        pass

        success_ports = [r["port"] for r in results if r["ok"]]
        if not success_ports:
            errors = "; ".join(f"{r['port']}: {r.get('error')}" for r in results)
            raise HTTPException(status_code=500, detail=f"Không cấu hình được: {errors}")

        return {
            "ok": True,
            "count": len(success_ports),
            "ports": success_ports,
            "port": ", ".join(success_ports),
            "details": results
        }

    @router.get("/api/device/ports", dependencies=[Depends(check_token)])
    def list_device_ports() -> dict:
        import serial.tools.list_ports
        ports = []
        for p in serial.tools.list_ports.comports():
            desc = p.description or ""
            is_esp = (p.vid == 0x303A or (p.vid and p.vid == 0x303a) or "esp32" in desc.lower())
            ports.append({
                "port": p.device,
                "desc": desc,
                "is_esp": is_esp
            })
        return {"ok": True, "ports": ports}

    @router.post("/api/device/flash", dependencies=[Depends(check_token)])
    def flash_device(body: FlashFirmwareRequest) -> dict:
        import io
        import sys
        import time
        import contextlib
        import json as _json
        import serial
        import serial.tools.list_ports
        import esptool

        target_port = body.port
        if not target_port or target_port == "auto":
            for p in serial.tools.list_ports.comports():
                if p.vid == 0x303A or (p.vid and p.vid == 0x303a):
                    target_port = p.device
                    break
            if not target_port:
                for p in serial.tools.list_ports.comports():
                    desc = (p.description or "").lower()
                    if ("usb" in desc or "serial" in desc) and "bluetooth" not in desc:
                        target_port = p.device
                        break

        if not target_port:
            raise HTTPException(status_code=404, detail="Không tìm thấy board ESP nào để nạp firmware!")

        candidate_dirs = [
            Path(r"D:\HomeAI\server\firmware_bins"),
            Path(r"D:\HomeAI\firmware_bins"),
            Path(sys.executable).parent / "firmware_bins",
            Path(sys.executable).parent / "server" / "firmware_bins",
            Path(__file__).resolve().parent.parent / "firmware_bins",
        ]
        if getattr(sys, "frozen", False):
            try:
                candidate_dirs.append(Path(sys._MEIPASS) / "firmware_bins")
            except Exception:
                pass

        bin_dir = None
        for cd in candidate_dirs:
            if (cd / "bootloader.bin").exists() and (cd / "homesense-node.bin").exists():
                bin_dir = cd
                break

        if not bin_dir:
            raise HTTPException(status_code=500, detail="Không tìm thấy file firmware_bins (bootloader, partition-table, homesense-node)!")

        boot_bin = str(bin_dir / "bootloader.bin")
        part_bin = str(bin_dir / "partition-table.bin")
        app_bin = str(bin_dir / "homesense-node.bin")

        from esptool.cmds import connect_first_available, write_flash, reset_chip, erase_flash
        import esptool.loader

        stub_candidates = [
            bin_dir / "stub_flasher",
            Path(sys.executable).parent / "firmware_bins" / "stub_flasher",
            Path(r"D:\HomeAI\firmware_bins\stub_flasher"),
            Path(r"D:\HomeAI\server\firmware_bins\stub_flasher")
        ]
        if getattr(sys, "frozen", False):
            try:
                stub_candidates.insert(0, Path(sys._MEIPASS) / "esptool" / "targets" / "stub_flasher")
            except Exception:
                pass
        for sc in stub_candidates:
            if sc.exists() and (sc / "2").exists():
                esptool.loader.StubFlasher.STUB_DIR = str(sc)
                break

        log_stream = io.StringIO()
        esp = None
        time.sleep(0.3)
        try:
            with contextlib.redirect_stdout(log_stream), contextlib.redirect_stderr(log_stream):
                last_conn_err = None
                for attempt in range(5):
                    try:
                        esp = connect_first_available([target_port], target_port, 7, 115200, chip="esp32c3", before="default-reset")
                        if esp:
                            last_conn_err = None
                            break
                    except (PermissionError, serial.SerialException, OSError) as pe:
                        last_conn_err = pe
                        time.sleep(0.8)
                    except Exception as ex:
                        last_conn_err = ex
                        break
                if not esp:
                    if last_conn_err:
                        raise last_conn_err
                    raise Exception(f"Không kết nối được tới ESP32 trên cổng {target_port}")

                try:
                    esp = esp.run_stub()
                    esp.change_baud(460800)
                except Exception:
                    pass
                if body.erase_first:
                    erase_flash(esp, force=True)
                app_offset = 0x10000
                try:
                    import struct
                    with open(part_bin, "rb") as pf:
                        pdata = pf.read()
                    for i in range(0, len(pdata), 32):
                        entry = pdata[i:i+32]
                        if len(entry) < 32 or entry[:2] != b"\xaa\x50":
                            break
                        if entry[2] == 0x00:
                            app_offset = struct.unpack("<I", entry[4:8])[0]
                            break
                except Exception:
                    pass

                addr_data = [
                    (0x0, boot_bin),
                    (0x8000, part_bin),
                    (app_offset, app_bin)
                ]
                write_flash(esp, addr_data, flash_mode="dio", flash_size="4MB", flash_freq="80m", compress=True)
                reset_chip(esp, "hard-reset")
        except BaseException as e:
            return {
                "ok": False,
                "port": target_port,
                "error": str(e),
                "log": log_stream.getvalue()
            }
        finally:
            if esp and getattr(esp, "_port", None):
                try:
                    esp._port.close()
                except Exception:
                    pass

        config_applied = False
        config_log = ""
        if body.wifi_ssid:
            time.sleep(2.0)
            try:
                with serial.Serial(target_port, 115200, timeout=1, dsrdtr=False, rtscts=False) as s:
                    s.dtr = False
                    s.rts = False
                    time.sleep(0.3)
                    cfg_data = {
                        "cmd": "wifi_set",
                        "ssid": body.wifi_ssid,
                        "password": body.wifi_pass or "",
                        "server_ip": body.server_ip or get_local_ip()
                    }
                    if body.device:
                        cfg_data["device"] = body.device
                    cfg_payload = _json.dumps(cfg_data)
                    s.write((cfg_payload + "\n").encode("utf-8"))
                    s.flush()
                    t0 = time.time()
                    while time.time() - t0 < 1.5:
                        line = s.readline().decode("utf-8", errors="replace").strip()
                        if "usb config applied" in line or "ok" in line:
                            config_applied = True
                            config_log = line
                            break
            except Exception as e:
                config_log = f"Lỗi cấu hình WiFi sau flash: {e}"

        return {
            "ok": True,
            "port": target_port,
            "log": log_stream.getvalue(),
            "config_applied": config_applied,
            "config_log": config_log
        }

    @router.post("/api/device/ota", dependencies=[Depends(check_token)])
    def ota_device(body: OtaRequest) -> dict:
        import socket
        local_ip = get_local_ip()
        url = body.url or f"http://{local_ip}:8000/firmware_bins/homesense-node.bin"
        payload = json.dumps({"cmd": "ota", "url": url}).encode("utf-8")
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            sock.sendto(payload, (body.ip, 8765))
        finally:
            sock.close()
        return {"ok": True, "target_ip": body.ip, "url": url}

    @router.post("/api/device/blink", dependencies=[Depends(check_token)])
    def blink_device(body: BlinkRequest) -> dict:
        import socket
        payload = json.dumps({"cmd": "blink", "duration": body.duration}).encode("utf-8")
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            sock.sendto(payload, (body.ip, 8765))
        finally:
            sock.close()
        return {"ok": True, "target_ip": body.ip, "duration": body.duration}

    @router.websocket("/ws")
    async def ws_endpoint(websocket: WebSocket) -> None:
        token = websocket.query_params.get("token", "")
        if not settings.token or token != settings.token:
            await websocket.close(code=4401)
            return
        await websocket.accept()
        await hub.register(websocket)
        try:
            await websocket.send_json({"type": "state", "data": room.snapshot()})
            events = db.list_events(limit=30)
            await websocket.send_json({"type": "history", "events": events})
            while True:
                await websocket.receive_text()
        except WebSocketDisconnect:
            pass
        finally:
            await hub.unregister(websocket)

    return router
