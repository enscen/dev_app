# Roadmap

## P1 - Firmware ESP32-S3 + server Pi (LAN) ✅ trong repo
- CSI presence (kiểu RuView) + LD2410B + fusion trên board
- Server FastAPI: UDP receiver, fusion, SQLite, WS, dashboard web
- Kiểm thử: thấy trạng thái realtime trên dashboard `http://<pi>:8000`

## P2 - Face worker PC ✅ trong repo
- OpenCV YuNet + SFace trên RTSP Ezviz/Imou, offline hoàn toàn
- Thư viện người quen: `facial/gallery/<tên>/*.jpg`
- Người vào phòng hiện tên trên dashboard

## P3 - App Flutter ✅ trong repo
- Dashboard realtime qua LAN WS / Cloud WSS
- Tự fallback BLE khi mất mạng
- Timeline lịch sử, quản lý danh sách người

## P4 - Cloudflare Tunnel ✅ trong repo (docs/cloudflare.md)
- Xem từ 4G/5G, không mở port

## P5 - Ổn định hóa (khuyến nghị làm sau khi chạy được)
- Chỉnh ngưỡng `motion`/`noise` theo phòng thực tế (menuconfig + `curl` state)
- systemd tự khởi động lại, log rotation
- Sao lưu SQLite định kỳ

## P6 - Tích hợp full RuView (nâng cao)
- Flash firmware chính thức `ruvnet/ruview` `firmware/esp32-csi-node` song song node thứ 2,
  chạy `docker run ruvnet/wifi-densepose` trên PC
- Thêm adapter trong `server/` đọc REST của RuView: sinh hiệu (nhịp thở, nhịp tim), fall detection
- Cảnh báo té ngã / không chuyển động cho người già

## P7 - Tính năng mở rộng
- Push notification (FCM): "Có người vào phòng lúc 20:15 - Kiet"
- Lịch sử ai vào/ra theo ngày, biểu đồ
- Multi-room: nhiều node ESP32, gộp vào một dashboard
- Điều khiển nhà: bật đèn/điều hòa khi có người (MQTT → Home Assistant)
- Face worker chạy tiếp khi PC tắt: thêm camera AI có sẵn sự kiện ONVIF, hoặc mini-PC
