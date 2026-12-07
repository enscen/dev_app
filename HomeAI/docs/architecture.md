# Kiến trúc hệ thống

## Luồng dữ liệu

1. **ESP32-S3** (mỗi 20ms) tự gửi UDP ping tới Pi cổng `5008`; Pi echo lại → ESP32 nhận packet → callback CSI tính biên độ/pha từng subcarrier → tính `csi.motion` (0-100) và `csi.present`.
2. **LD2410B** (UART, 256000 baud, ~10Hz) báo `radar.present` (moving/static/both), khoảng cách (cm), năng lượng.
3. **Fusion trên ESP32** (5Hz) - quy tắc:
   - `present = radar.present OR csi.present_hold(45s)` (radar phản ứng nhanh, CSI xuyên tường/bắt chuyển động nhỏ)
   - Sự kiện `enter` khi rỗng → có người; `exit` khi radar không thấy VÀ CSI im lặng 30s (chống nhảy trạng thái)
   - `confidence`: radar=0.9, csi=0.6, cả hai=0.98
4. **ESP32 → Pi** (UDP `5007`, mỗi 1s + ngay khi đổi trạng thái): JSON trạng thái (schema bên dưới).
5. **Camera Ezviz/Imou → PC** (RTSP `554`): worker nhận diện mặt mỗi ~1s; khi khớp người quen → `POST /api/events/face` tới Pi.
6. **Pi** gộp: nếu phòng đang có người và có sự kiện mặt gần nhất (<5 phút) → `current_person`. Đẩy ngược về ESP32 (UDP `8765`) để cache cho BLE offline, đồng thời broadcast WebSocket cho app/dashboard.
7. **App**: LAN → `ws://<pi>:8000/ws`; ngoài nhà → `wss://<domain>/ws` (qua Cloudflare Tunnel); mất mạng hoàn toàn (không tới được Pi) → kết nối BLE GATT đọc trạng thái fused đã cache trên ESP32.

## Cổng & giao thức

| Cổng | Giao thức | Chiều | Mô tả |
|---|---|---|---|
| 5007/UDP | JSON | ESP32 → Pi | Trạng thái fused 1s/lần |
| 5008/UDP | echo | ESP32 ↔ Pi | Tạo traffic cho CSI (50Hz ping) |
| 8765/UDP | JSON | Pi → ESP32 | "Ai trong phòng" + xác nhận |
| 8000/TCP | HTTP + WS | app/dashboard/PC → Pi | REST API, WebSocket, dashboard |
| 554/TCP | RTSP | PC → camera | Luồng video cho face worker |
| 8765/… | BLE GATT | app → ESP32 | Fallback offline |

## Schema JSON trạng thái (ESP32 → Pi → app, dùng chung)

```json
{
  "type": "state",
  "ts": 1732087491,
  "device": "HomeSense-01",
  "present": true,
  "confidence": 0.98,
  "person": "Kiet",
  "person_conf": 0.87,
  "radar": { "ok": true, "present": 1, "state": 3, "mov_cm": 120, "stat_cm": 300, "det_cm": 320, "mov_e": 70, "stat_e": 40 },
  "csi":  { "motion": 42.5, "present": true, "rssi": -52, "pps": 48 },
  "wifi": { "ok": true, "ip": "192.168.1.42" },
  "uptime": 3600
}
```

- `radar.state`: 0=không, 1=đang di chuyển, 2=đứng yên, 3=cả hai
- Sự kiện timeline: `{"type":"event","kind":"enter|exit|face","person":"Kiet","ts":...}`

## Fusion trạng thái phòng (server)

```
present = esp32.present                       (đã fused trên board)
current_person =
    present && face_event(now - t < 5 phút) ? face_event.person
    : (present ? "Không rõ" : null)
```

## BLE offline

- Service `ABF0`, characteristic `ABF1` (STATE, read + notify): JSON như trên (identity lấy từ cache NVS, do Pi đẩy qua UDP 8765 mỗi khi đổi).
- Characteristic `ABF2` (INFO): tên thiết bị, version, IP, uptime.
- App tự fallback: LAN WS fail → Cloud WS fail → quét BLE tên `HomeSense-*` → subscribe notify.
- ESP32 reboot vẫn còn identity cuối cùng (lưu NVS).

## Bảo mật

- Token bắt buộc cho REST + WS trên server (`HS_TOKEN` trong `.env`).
- Cloudflare Tunnel: không mở port, TLS WSS, có thể thêm Cloudflare Access cho dashboard.
- Face worker xác thực bằng cùng token khi POST.
- BLE: chỉ đọc trạng thái, không có lệnh điều khiển nguy hiểm trong v1.
