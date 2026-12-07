# HomeSense app (Flutter)

Xem `docs/setup-app.md`.

```powershell
flutter create .       # chỉ chạy lần đầu, sinh android/ ios/ web/ mà không ghi đè lib/
flutter pub get
flutter run
```

## Quyền cần thêm (Android)

Sau khi `flutter create .`, mở `android/app/src/main/AndroidManifest.xml`, thêm ngay trên thẻ `<application>`:

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.BLUETOOTH_SCAN" android:usesPermissionFlags="neverForLocation" />
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" android:maxSdkVersion="30" />
```

- `INTERNET`: WebSocket/REST
- `BLUETOOTH_SCAN/CONNECT` (Android 12+) và `ACCESS_FINE_LOCATION` (Android ≤11, bắt buộc để scan BLE)
- iOS: thêm `NSBluetoothAlwaysUsageDescription` và `NSAppTransportSecurity` (nếu dùng http LAN) trong `ios/Runner/Info.plist`

## Cấu trúc

- `lib/services/connection_manager.dart` - vòng lặp kết nối LAN → Cloud → BLE, xử lý fallback và reconnect
- `lib/services/ble_client.dart` - đọc characteristic ABF1 (notify + read)
- `lib/services/api_client.dart` - REST có token
- `lib/screens/` - Trạng thái, Lịch sử, Mọi người, Cài đặt
