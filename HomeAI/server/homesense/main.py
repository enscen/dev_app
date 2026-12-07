from contextlib import asynccontextmanager
from pathlib import Path
import sys

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles

from . import db, udp
from .api import build_router
from .state import Hub, RoomState

if getattr(sys, "frozen", False):
    ext_static = Path(sys.executable).parent / "server" / "static"
    if ext_static.exists():
        STATIC_DIR = ext_static
    else:
        STATIC_DIR = Path(sys._MEIPASS) / "static"
else:
    STATIC_DIR = Path(__file__).resolve().parent.parent / "static"

hub = Hub()
room = RoomState(hub)
echo_proto = udp.EchoProtocol()


@asynccontextmanager
async def lifespan(app: FastAPI):
    db.init_db()
    endpoints = await udp.start_udp(room, echo_proto)
    yield
    for t in endpoints.values():
        t.close()


app = FastAPI(title="HomeSense", lifespan=lifespan)
app.include_router(build_router(room, hub, echo_proto))

candidate_bin_dirs = [
    Path(r"D:\HomeAI\server\firmware_bins"),
    Path(r"D:\HomeAI\firmware_bins"),
    Path(sys.executable).parent / "firmware_bins",
]
if getattr(sys, "frozen", False):
    try:
        candidate_bin_dirs.append(Path(sys._MEIPASS) / "firmware_bins")
    except Exception:
        pass
for bd in candidate_bin_dirs:
    if bd.exists():
        app.mount("/firmware_bins", StaticFiles(directory=bd), name="firmware_bins")
        break

app.mount("/", StaticFiles(directory=STATIC_DIR, html=True), name="static")
