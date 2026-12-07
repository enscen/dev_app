# HomeSense facial worker

Nhận diện khuôn mặt offline từ luồng RTSP camera Ezviz/Imou (OpenCV YuNet + SFace), gửi sự kiện "ai vào phòng" về server Pi.

Xem `docs/setup-face.md`.

```bash
python -m venv .venv
.venv\Scripts\Activate.ps1        # Windows
pip install -r requirements.txt
copy .env.example .env            # sửa RTSP_URL, HS_SERVER_URL, HS_TOKEN
python worker.py
```

Thêm người quen: `gallery/<Tên>/1.jpg`, `2.jpg`, ... (3-5 ảnh/người, mặt rõ).

Model tự tải về `models/` lần chạy đầu (~40MB).
