# Face worker trên PC (nhận diện khuôn mặt Ezviz/Imou, offline 100%)

Không cần subscription cloud của Ezviz/Imou - worker kéo luồng RTSP local và tự nhận diện.

## 1. Lấy URL RTSP của camera (bật trong app camera trước)

**Ezviz:** Camera Settings → Network → RTSP bật ON. Dùng mã 6 ký tự in trên tem (verification code) làm mật khẩu:
```
rtsp://admin:VERIFY_CODE@192.168.1.60:554/h264/ch1/main/av_stream
# model C6/CP1 một số fw mới:
rtsp://admin:VERIFY_CODE@192.168.1.60:554/Streaming/Channels/101
```

**Imou:** app Imou Life → Cài đặt thiết bị → tài khoản thiết bị (Device Account), bật và đặt mật khẩu, tài khoản là `admin`:
```
rtsp://admin:PASSWORD@192.168.1.60:554/cam/realmonitor?channel=1&subtype=0
```

> Nếu RTSP không mở được, dùng cách 2 nhanh: cài app **RTSP Server** trên điện thoại cũ gắn cố định cạnh camera, hoặc mua camera có RTSP. Kiểm tra bằng VLC trước khi chạy worker.

## 2. Cài đặt (Windows)

```powershell
cd home-sense\facial
python -m venv .venv
.venv\Scripts\Activate.ps1
pip install -r requirements.txt
copy .env.example .env    # rồi sửa RTSP_URL + HS_SERVER_URL + HS_TOKEN
python worker.py
```

Lần đầu tự tải 2 model ONNX (~40MB) từ OpenCV Zoo vào `facial/models/`.

## 3. Thêm người quen

```
facial/gallery/
├── Kiet/
│   ├── 1.jpg     # mặt rõ, đủ sáng, 1 khuôn mặt/ảnh
│   └── 2.jpg     # nên 3-5 ảnh/người, nhiều góc khác nhau
├── Lan/
│   └── 1.jpg
```

Không cần train lại - worker tự tính embedding từ ảnh khi khởi động. Thêm người mới: bỏ ảnh vào rồi chạy lại worker (hoặc gõ `r` + Enter nếu chạy console).

## 4. Cấu hình `.env`

```ini
RTSP_URL=rtsp://admin:xxxxxx@192.168.1.60:554/h264/ch1/main/av_stream
HS_SERVER_URL=http://192.168.1.100:8000
HS_TOKEN=...              # đúng token trong server/.env
MATCH_THRESHOLD=0.42      # ngưỡng cosine SFace; cao hơn = khắt khe hơn
POST_UNKNOWN=false        # gửi sự kiện "Người lạ" khi mặt không khớp
COOLDOWN_S=45             # giãn cách 2 sự kiện cùng người
FRAME_INTERVAL=1.0        # giây/khung hình xử lý (1.0 = 1 fps, PC yếu tăng lên 1.5-2)
```

## 5. Chạy 24/7 khi PC bật

Windows: Task Scheduler → Create Task → At startup → `powershell -Command "cd C:\...\facial; .venv\Scripts\python.exe worker.py"`. Linux: dùng `facial.service` (xem file trong thư mục).

> PC tắt thì tính năng "biết ai" sẽ tạm nghỉ - hệ thống vẫn phát hiện "có người" bình thường (ESP32 + Pi độc lập). Nếu cần 24/7 tuyệt đối, xem roadmap P7 (camera có sự kiện ONVIF hoặc mini-PC).
