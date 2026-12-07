# Build & cài app Flutter

## 1. Cài Flutter (một lần)

- Cài Flutter SDK: https://docs.flutter.dev/get-started/install
  (Windows: tải zip, thêm vào PATH, chạy `flutter doctor`)
- Cho Android: cài Android Studio + SDK (flutter doctor sẽ hướng dẫn)
- Cho iOS (làm sau): cần máy Mac + Xcode

## 2. Tạo phần nền tảng còn thiếu

Thư mục `app/` mới chỉ có code Dart + pubspec. Chạy lệnh sau để Flutter tự sinh `android/`, `ios/`, `web/` (không ghi đè code):

```powershell
cd home-sense\app
flutter create .
flutter pub get
```

## 3. Chạy thử (điện thoại Android cắm USB, bật USB debugging)

```powershell
flutter run
# hoặc:
flutter build apk --release    # file: build\app\outputs\release\app-release.apk → cài trực tiếp
```

## 4. Cấu hình trong app (tab Cài đặt)

| Mục | Giá trị |
|---|---|
| Địa chỉ LAN | `http://192.168.1.100:8000` (IP Raspberry Pi) |
| Địa chỉ Cloud | `https://homesense.<tên-miền>.com` (sau khi làm Cloudflare Tunnel) |
| Token | dán `HS_TOKEN` trong `server/.env` |
| Tiền tố BLE | `HomeSense` (mặc định) |

Sau khi lưu, app tự kết nối theo thứ tự: **LAN → Cloud → BLE**.

## 5. Cập nhật app về sau

- Android: `flutter build apk --release` và gửi file cho người dùng cài lại (hoặc phát hành Play Store).
- iOS: `flutter build ipa` (cần tài khoản Apple Developer để cài máy thật lâu dài).
- Web: `flutter build web` rồi copy vào `server/static/app/` nếu muốn app web y như app điện thoại.

## Kiểm thử BLE fallback

1. Chạy app bình thường (badge xanh LAN/CLOUD).
2. Tắt WiFi/nổi: tắt router hoặc kéo app ra khỏi mạng (dùng 4G không có Cloud cũng được).
3. Đến gần ESP32 (trong bán kính ~10m) → app báo badge **BLE**, vẫn hiện có người/không và tên người cuối cùng.
4. BLE chỉ đọc trạng thái đã fusion trên board + identity cuối cùng server đẩy về - không cần mạng.
