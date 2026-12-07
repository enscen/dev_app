import os
import sys
from pathlib import Path

from dotenv import load_dotenv

if getattr(sys, "frozen", False):
    env_file = Path(sys.executable).parent / ".env"
else:
    env_file = Path(__file__).resolve().parent.parent / ".env"

if env_file.exists():
    load_dotenv(env_file)


class Settings:
    token: str = os.getenv("HS_TOKEN", "homesense123")
    host: str = os.getenv("HS_HOST", "0.0.0.0")
    port: int = int(os.getenv("HS_PORT", "8000"))
    state_port: int = int(os.getenv("HS_STATE_PORT", "5007"))
    ping_port: int = int(os.getenv("HS_PING_PORT", "5008"))
    esp_port: int = int(os.getenv("HS_ESP_PORT", "8765"))
    db_path: str = os.getenv("HS_DB", "./homesense.db")
    face_ttl: int = int(os.getenv("HS_FACE_TTL", "300"))
    present_ttl: int = int(os.getenv("HS_PRESENT_TTL", "15"))


settings = Settings()
