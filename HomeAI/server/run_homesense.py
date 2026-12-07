import sys
import os
import threading
import webbrowser
import asyncio
from pathlib import Path

# Ensure directory is right for DB and assets
if getattr(sys, "frozen", False):
    app_dir = Path(sys.executable).parent
    os.chdir(app_dir)
else:
    app_dir = Path(__file__).resolve().parent
    os.chdir(app_dir)

import uvicorn
from homesense.main import app
from homesense.config import settings

def start_server():
    try:
        loop = asyncio.new_event_loop()
        asyncio.set_event_loop(loop)
        config = uvicorn.Config(
            app=app,
            host=settings.host,
            port=settings.port,
            log_level="warning",
            access_log=False,
            log_config=None,
            loop="asyncio",
        )
        server = uvicorn.Server(config)
        loop.run_until_complete(server.serve())
    except Exception as e:
        with open("homesense_error.log", "w", encoding="utf-8") as f:
            f.write(f"Server exception: {e}\n")

def create_tray():
    try:
        import pystray
        from PIL import Image, ImageDraw

        img = Image.new("RGBA", (64, 64), color=(0, 0, 0, 0))
        draw = ImageDraw.Draw(img)
        draw.ellipse([8, 8, 56, 56], fill=(30, 41, 59), outline=(56, 189, 248), width=3)
        draw.ellipse([20, 20, 44, 44], outline=(56, 189, 248), width=2)
        draw.ellipse([28, 28, 36, 36], fill=(56, 189, 248))

        def open_browser(icon, item):
            token_query = f"?token={settings.token}" if settings.token else ""
            webbrowser.open(f"http://127.0.0.1:{settings.port}/{token_query}")

        def exit_app(icon, item):
            icon.stop()
            os._exit(0)

        menu = pystray.Menu(
            pystray.MenuItem("HomeSense Server (Đang chạy)", None, enabled=False),
            pystray.MenuItem("Mở Dashboard", open_browser, default=True),
            pystray.Menu.SEPARATOR,
            pystray.MenuItem("Thoát", exit_app)
        )

        icon = pystray.Icon("HomeSense", img, "HomeSense Server", menu)
        icon.run()
    except Exception as e:
        import time
        while True:
            time.sleep(1)

if __name__ == "__main__":
    srv_thread = threading.Thread(target=start_server, daemon=True)
    srv_thread.start()

    # Give server 0.5s to bind before opening browser
    import time
    time.sleep(0.5)

    token_query = f"?token={settings.token}" if settings.token else ""
    try:
        webbrowser.open(f"http://127.0.0.1:{settings.port}/{token_query}")
    except Exception:
        pass

    create_tray()
