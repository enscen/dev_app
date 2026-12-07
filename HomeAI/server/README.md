# HomeSense server (Raspberry Pi)

Xem `docs/setup-server.md` để cài đặt.

- `homesense/main.py` - FastAPI app, UDP listeners, WebSocket hub
- `homesense/state.py` - fusion trạng thái phòng + đẩy identity về ESP32
- `homesense/udp.py` - nhận state (5007), echo CSI ping (5008), gửi identity (8765)
- `homesense/api.py` - REST + WS có xác thực token
- `homesense/db.py` - SQLite lịch sử sự kiện
- `static/` - dashboard web tự host (mở tại `/`)

Chạy dev:

```bash
uvicorn homesense.main:app --host 0.0.0.0 --port 8000 --reload
```

Test không cần phần cứng:

```bash
curl -X POST "http://localhost:8000/api/simulate?token=TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"present": true, "person": "Kiet", "confidence": 0.9}'
```

Dump UDP thô từ ESP32: `python3 tools/listen.py 5007`
