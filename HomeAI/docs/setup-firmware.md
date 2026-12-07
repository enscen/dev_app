# Nạp firmware ESP32-S3

## 1. Cài ESP-IDF v5.5 (một lần)

Windows — cài vào D: cho đỡ chật C: (không cần installer):
```powershell
git clone -b v5.5.6 --recursive https://github.com/espressif/esp-idf.git D:\esp\esp-idf
$env:IDF_TOOLS_PATH="D:\esp\idf-tools"; cmd /c "D:\esp\esp-idf\install.bat esp32s3"
```

Mỗi lần mở PowerShell mới, nạp môi trường trước khi dùng `idf.py` (máy này cần thêm Python 3.11 vào PATH trước, vì `python` mặc định là 3.14 - ESP-IDF không build được với bản đó):
```powershell
$env:IDF_TOOLS_PATH="D:\esp\idf-tools"
$env:PATH="$env:LOCALAPPDATA\Programs\Python\Python311;$env:LOCALAPPDATA\Programs\Python\Python311\Scripts;$env:PATH"
& D:\esp\esp-idf\export.ps1
```

Linux/macOS: `git clone -b v5.5.6 --recursive https://github.com/espressif/esp-idf.git && ./esp-idf/install.sh esp32s3 && . ./esp-idf/export.sh`

> Cần ~4GB dung lượng và 30-60 phút. Nếu báo lỗi Python: cài thêm Python 3.11/3.12 rồi chạy lại lệnh install.

## 2. Cấu hình

```powershell
cd D:\HomeAI\firmware\esp32s3-node
idf.py set-target esp32s3
idf.py menuconfig
```

Vào **HomeSense config**:
- `WiFi SSID` / `WiFi password`: mạng 2.4GHz nhà bạn
- `Server IP`: IP của Raspberry Pi (đặt IP tĩnh cho Pi trong router, ví dụ 192.168.1.100)
- `Device name`: `HomeSense-01` (app quét BLE theo tiền tố `HomeSense`)
- Ngưỡng CSI mặc định để nguyên, tinh chỉnh sau (P5)

## 3. Build & nạp (cắm USB-C vào board)

```powershell
idf.py -p COM9 build flash monitor     # Windows: xem cổng trong Device Manager
# idf.py -p /dev/ttyUSB0 build flash monitor   # Linux
```

Nhấn giữ **BOOT** nếu báo lỗi kết nối, rồi nhấn **RST**.

## 3b. Nếu dùng board ESP32-S3 SuperMini (FH4R2, 4MB)

Board SuperMini **không** chạy được cấu hình mặc định (mặc định là N16R8: 16MB flash + PSRAM octal - sẽ hỏng boot). Build bằng profile riêng:

```powershell
cd D:\HomeAI\firmware\esp32s3-node
Remove-Item sdkconfig -ErrorAction SilentlyContinue
$env:SDKCONFIG_DEFAULTS="sdkconfig.defaults;sdkconfig.defaults.supermini"
idf.py set-target esp32s3
idf.py menuconfig     # WiFi + Server IP như bước 2
idf.py -p COM9 build flash monitor
```

Profile SuperMini làm 4 việc: flash 4MB, tắt PSRAM, console qua USB-C (USB Serial/JTAG), tối ưu -Os để app vừa phân vùng 1.5MB.

- **Chân UART:** với bản SuperMini nhỏ 18×23.5mm (TENSTAR), IO16/IO17 chỉ nằm ở pad hàn mặt dưới → khuyên đấu vào header hai bên và đặt trong menuconfig: `UART RX GPIO` = **4**, `UART TX GPIO` = **5** (đấu LD2410B: TX→IO4, RX→IO5). Nếu hàn được vào pad IO16/17 thì giữ mặc định.
- Không tự vào chế độ nạp: giữ **BOOT**, nhấn **RST**, thả BOOT rồi nạp lại.
- `idf.py monitor` không in gì: kiểm tra menuconfig → Channel for console output = **USB Serial/JTAG** (profile đã đặt sẵn; nếu từng chạy menuconfig từ cấu hình cũ thì chọn lại).
- Nếu build báo app vượt phân vùng: menuconfig → Partition Table → Single factory app (large).

### 3c. Nếu dùng Seeed Studio XIAO ESP32-C3

Profile riêng `sdkconfig.defaults.xiao-c3` đã cấu hình sẵn target `esp32c3`, 4MB Flash, tắt PSRAM, console qua USB-C (USB Serial/JTAG), tối ưu size `-Os`, và đặt sẵn chân `UART RX` = **4** (`D2`), `UART TX` = **5** (`D3`):

```powershell
cd D:\HomeAI\firmware\esp32s3-node
Remove-Item sdkconfig -ErrorAction SilentlyContinue
$env:SDKCONFIG_DEFAULTS="sdkconfig.defaults;sdkconfig.defaults.xiao-c3"
idf.py set-target esp32c3
idf.py menuconfig     # Điền WiFi SSID + Password + Server IP
idf.py -p COMx flash monitor
```

## 4. Kiểm tra

Log UART sẽ hiện:
```
I (xxxx) HS_WIFI: connected, ip=192.168.1.42
I (xxxx) HS_LD2410: frame ok state=1 mov=120cm
I (xxxx) HS_FUSION: present=1 conf=0.98 radar=1 csi=1
I (xxxx) HS_NET: state -> 192.168.1.100:5007
```

Trên Pi: `python3 ~/home-sense/server/tools/listen.py` hoặc xem dashboard `http://<pi>:8000` - trạng thái nhảy realtime.

## Ghi chú kỹ thuật

- CSI bật qua `esp_wifi_set_csi(true)`; traffic do task ping UDP 50Hz tới Pi cổng 5008 (Pi echo lại) - **server phải chạy trước** thì CSI mới có mẫu.
- Lần đầu chờ ~20-30s để baseline CSI ổn định (EMA tự hiệu chỉnh nền nhiễu).
- Board khác chân UART: sửa `UART RX pin` / `UART TX pin` trong menuconfig.
- Firmware này độc lập, không cần chạy kèm RuView server. Muốn full RuView (sinh hiệu/tư thế) xem roadmap P6.

## Sự cố đã gặp & cách sửa (trên máy này)

| Lỗi | Nguyên nhân | Sửa |
|---|---|---|
| `Failed to build esptool` + `[WinError 3] ... 'i:\\'` | `%LOCALAPPDATA%\pip\Cache` từng bị move sang thẻ SD (junction trỏ ổ `I:` đã tháo) | `cmd /c rmdir "%LOCALAPPDATA%\pip\Cache"` → pip tự tạo lại thư mục thật |
| Link lỗi `undefined reference to esp_ble_gap_start_advertising` / `..._adv_data_raw` | IDF 5.5 mặc định tắt BLE 4.2 legacy features | Đã thêm `CONFIG_BT_BLE_42_FEATURES_SUPPORTED=y` vào `sdkconfig.defaults` - giữ nguyên dòng này |
| `export.ps1` / `idf.py` lỗi Python lạ | `python` trong PATH là 3.14 | Thêm Python 3.11 vào PATH trước khi export (snippet đầu mục 1) |
| `cc1.exe: out of memory` / `MemoryError` khi build | Ninja chạy song song quá nhiều job hoặc RAM/commit bộ nhớ ảo gần cạn (<100MB commit free) | Đóng bớt tab trình duyệt/app nặng; build bằng `ninja -C build -j 2` để giới hạn số job song song |
