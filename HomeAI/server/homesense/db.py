import sqlite3
import threading
import time

from .config import settings

_lock = threading.Lock()
_conn: sqlite3.Connection | None = None


def init_db() -> None:
    global _conn
    _conn = sqlite3.connect(settings.db_path, check_same_thread=False)
    _conn.execute("PRAGMA journal_mode=WAL")
    _conn.execute(
        """
        CREATE TABLE IF NOT EXISTS events (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            ts REAL NOT NULL,
            kind TEXT NOT NULL,
            person TEXT,
            detail TEXT
        )
        """
    )
    _conn.commit()


def add_event(kind: str, person: str | None = None, detail: str | None = None, ts: float | None = None) -> dict:
    ts = ts or time.time()
    with _lock:
        cur = _conn.execute(
            "INSERT INTO events (ts, kind, person, detail) VALUES (?, ?, ?, ?)",
            (ts, kind, person, detail),
        )
        _conn.commit()
        return {"id": cur.lastrowid, "ts": ts, "kind": kind, "person": person, "detail": detail}


def list_events(limit: int = 100, since: float | None = None) -> list[dict]:
    with _lock:
        if since is not None:
            rows = _conn.execute(
                "SELECT id, ts, kind, person, detail FROM events WHERE ts > ? ORDER BY id DESC LIMIT ?",
                (since, limit),
            ).fetchall()
        else:
            rows = _conn.execute(
                "SELECT id, ts, kind, person, detail FROM events ORDER BY id DESC LIMIT ?",
                (limit,),
            ).fetchall()
    return [
        {"id": r[0], "ts": r[1], "kind": r[2], "person": r[3], "detail": r[4]}
        for r in rows
    ]
