# Firmware HomeSense node (ESP32-S3)

Xem hướng dẫn nạp: `docs/setup-firmware.md`.

Tóm tắt: `idf.py set-target esp32s3` → `idf.py menuconfig` (HomeSense config) → `idf.py -p COMx build flash monitor`.

- CSI WiFi sensing + LD2410B (UART1, 256000) + fusion trên board
- BLE GATT: service `ABF0`, char `ABF1` (STATE, read+notify), char `ABF2` (INFO, read)
- UDP: gửi state → Pi:5007, ping traffic → Pi:5008, nhận identity ← Pi:8765
- Identity lưu NVS, tồn tại qua reboot cho BLE offline

Build với ESP-IDF v5.2+ (test trên v5.2.1), chip esp32s3.

Board **SuperMini (FH4R2)**: thêm `sdkconfig.defaults.supermini` (flash 4MB, không PSRAM, console USB-C):
```powershell
Remove-Item sdkconfig -ErrorAction SilentlyContinue
$env:SDKCONFIG_DEFAULTS="sdkconfig.defaults;sdkconfig.defaults.supermini"
idf.py set-target esp32s3
```
Bản SuperMini nhỏ (TENSTAR 18×23.5mm): IO16/17 chỉ có ở pad hàn mặt dưới → đặt `UART RX GPIO`=4, `UART TX GPIO`=5 trong menuconfig, đấu LD2410B TX→IO4, RX→IO5.
