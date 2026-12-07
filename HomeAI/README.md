# HomeSense - AI phát hiện hiện diện & nhận diện người trong phòng

Hệ thống nhà thông minh phát hiện **có người trong phòng** (WiFi CSI + radar 24GHz) và **ai đã vào phòng** (nhận diện khuôn mặt từ camera IP), gửi realtime về app điện thoại qua Internet, tự động chuyển sang **BLE khi mất mạng**.

> **👉 Mới bắt đầu? Đọc [HUONG-DAN-TUNG-BUOC.md](HUONG-DAN-TUNG-BUOC.md) - hướng dẫn chi tiết từng bước từ A→Z.**

## Kiến trúc

```
┌──────────────────────────── NHÀ (LAN) ────────────────────────────┐
│                                                                    │
│  [ESP32-S3] ──UART── [LD2410B radar 24GHz]                        │
│      │ CSI WiFi (phát hiện người qua sóng WiFi, kiểu RuView)       │
│      │ Fusion ngay trên board: radar OR csi → có người?            │
│      ├── UDP 5007 ──────────► [Raspberry Pi 3B+] (server 24/7)     │
│      ├── BLE GATT (khi mất mạng) ──► [App Flutter]                 │
│      ◄─ UDP 8765 (server đẩy "ai đang trong phòng" về cache)       │
│                                                                    │
│  [Camera Ezviz/Imou] ──RTSP──► [PC] face worker (OpenCV YuNet     │
│      ai vào phòng ──HTTP──► Pi  (SFace, offline, ko cần cloud)     │
│                                                                    │
└────────────────────────────┬───────────────────────────────────────┘
                             │ Cloudflare Tunnel (WSS + HTTPS)
                    ┌────────▼────────┐
                    │  App Flutter    │  Android → iOS → Web
                    │  LAN WS → Cloud │  Dashboard web tự host tại /
                    │  → BLE fallback │
                    └─────────────────┘
```

## Thành phần

| Thư mục | Chạy trên | Vai trò |
|---|---|---|
| `firmware/esp32s3-node` | ESP32-S3 | CSI (WiFi sensing) + đọc LD2410B qua UART + fusion + BLE GATT + báo UDP |
| `server/` | Raspberry Pi 3B+ | Nhận dữ liệu, fusion, lịch sử SQLite, REST + WebSocket, web dashboard |
| `facial/` | PC | Nhận diện khuôn mặt trên luồng RTSP camera Ezviz/Imou, báo "ai vào phòng" |
| `app/` | Điện thoại | Flutter: dashboard realtime, timeline, chuyển LAN/Cloud/BLE tự động |
| `docs/` | - | Kiến trúc, đấu dây, hướng dẫn setup từng phần |
| `scripts/` | Pi | Cài đặt tự động + cấu hình Cloudflare Tunnel |

## Mua sắm (BOM)

| Thiết bị | Ghi chú | Giá tham khảo |
|---|---|---|
| ESP32-S3 DevKitC-1 **N16R8** (16MB flash, 8MB PSRAM) | Bản khuyến nghị cho CSI + BLE | 150-200k |
| *hoặc* ESP32-S3 **SuperMini** (FH4R2, 4MB) | Rẻ hơn, nhỏ hơn - build theo `docs/setup-firmware.md` mục 3b | 80-130k |
| HLK-LD2410B | Bạn đã có | - |
| Raspberry Pi 3B+ | Bạn đã có (chạy 24/7) | - |
| Camera IP Ezviz/Imou | Bạn đã có (RTSP local) | - |
| PC | Bạn đã có (chạy face worker khi bật máy) | - |

> Lưu ý: ESP32-S3 chỉ dùng WiFi 2.4GHz.

## Thứ tự triển khai

1. **Đấu dây** ESP32-S3 + LD2410B → `docs/wiring.md`
2. **Nạp firmware** → `docs/setup-firmware.md`
3. **Cài server lên Pi** → `docs/setup-server.md` (xem dashboard tại `http://<ip-pi>:8000`)
4. **Cài face worker lên PC** → `docs/setup-face.md` (thêm ảnh người quen vào `facial/gallery/<tên>/`)
5. **Build app** → `docs/setup-app.md`
6. **Mở Internet** cho app → `docs/cloudflare.md`

## Trạng thái phiên bản v1

- [x] Firmware CSI presence + LD2410B + fusion + BLE + UDP
- [x] Server fusion + lịch sử + WebSocket + dashboard web + auth token
- [x] Face worker offline (OpenCV, không cần cloud camera)
- [x] App Flutter đa nền tảng, tự fallback BLE
- [ ] (Roadmap P6) Tích hợp full RuView server (sinh hiệu, tư thế) → `docs/roadmap.md`
- [ ] (Roadmap P7) Push notification khi app đóng, lịch sử theo người

## Nguồn tham khảo

- RuView (WiFi CSI sensing): https://github.com/ruvnet/ruview - firmware CSI + nguyên lý phát hiện người qua sóng WiFi
- HLK-LD2410B: radar 24GHz của Hi-Link, giao tiếp UART 3.3V
