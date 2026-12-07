# HƯỚNG DẪN TỪNG BƯỚC - HomeSense từ A→Z

> Đọc theo đúng thứ tự. Mỗi giai đoạn có **✅ Kiểm tra** - chưa pass thì đừng sang bước sau.
> Giai đoạn 1 có thể làm **ngay hôm nay, không cần mua gì**.

## Tổng quan thứ tự

| GĐ | Việc | Thiết bị | Thời gian |
|---|---|---|---|
| 0 | Chuẩn bị & mua đồ | - | 15 phút |
| 1 | Server chạy thử trên PC | PC | 20 phút |
| 2 | Cài server lên Raspberry Pi | Pi 3B+ | 30 phút |
| 3 | Đấu dây + nạp firmware ESP32-S3 | ESP32-S3 + LD2410B | 1-2 giờ |
| 4 | Nhận diện khuôn mặt trên PC | Camera Ezviz/Imou | 45 phút |
| 5 | Build app Flutter | Điện thoại Android | 1 giờ |
| 6 | Xem từ xa qua Cloudflare Tunnel | Domain (~250k/năm) | 30 phút |
| 7 | Vận hành & tinh chỉnh | - | liên tục |

---

## GIAI ĐOẠN 0 - Chuẩn bị & mua đồ

### 0.1 Mua thêm
| Món | Ghi chú | Giá |
|---|---|---|
| ESP32-S3 DevKitC-1 **N16R8** | Bản khuyến nghị (16MB flash, 8MB PSRAM). Shopee/AliExpress | 150-200k |
| *hoặc* ESP32-S3 **SuperMini** (FH4R2, 4MB) | Rẻ + nhỏ hơn; build theo mục **3.3b** (TENSTAR 18×23.5mm, đấu IO4/IO5) | 80-130k |
| *hoặc* **Seeed Studio XIAO ESP32-C3** | Siêu nhỏ 21×17.5mm; build theo mục **3.3c** ✅ (bạn đang dùng con này - đấu dây D2/D3) | có sẵn / 100k |
| Dây jumper cái-cái 4 sợi | Nối LD2410B với ESP32 | 10k |
| Cáp USB-C **truyền dữ liệu** | Nhiều cáp chỉ sạc - kiểm tra bằng cách cắm thử nhận COM port | dùng sẵn |

Đã có: LD2410B, Raspberry Pi 3B+, PC, camera Ezviz/Imou.

### 0.2 Đặt IP tĩnh cho Raspberry Pi (quan trọng - firmware cần IP cố định)
Vào trang quản trị router (thường 192.168.1.1) → DHCP Reservation / Static Lease → gán IP cố định cho Pi (ví dụ `192.168.1.100`). Ghi nhớ IP này.

### 0.3 Đảm bảo WiFi là băng tần 2.4GHz
ESP32-S3 chỉ dùng 2.4GHz. Nếu router phát chung 2.4+5GHz một tên (SSID) thì vẫn thường OK, nhưng nếu tách riêng hãy dùng tên 2.4GHz.

✅ **Kiểm tra:** Pi truy cập được bằng `ssh pi@192.168.1.100` (bật SSH trong Raspberry Pi Imager hoặc `sudo raspi-config` → Interface → SSH).

---

## GIAI ĐOẠN 1 - Chạy thử server trên PC (không cần phần cứng)

### 1.1 Kiểm tra Python trên PC
```powershell
python --version
```
Có 3.10+ là được (máy bạn đang có 3.14).

### 1.2 Cài & chạy server
```powershell
cd D:\HomeAI\server
python -m venv .venv
.venv\Scripts\Activate.ps1
pip install -r requirements.txt
copy .env.example .env
```
Mở `server\.env` bằng Notepad, đổi `HS_TOKEN=change-me-to-random-hex` thành chuỗi bất kỳ dài (ví dụ `hs-2026-token-random-abc123`). Ghi nhớ token này - dùng cho app + face worker.

```powershell
uvicorn homesense.main:app --host 0.0.0.0 --port 8000
```

### 1.3 Mở dashboard
Trình duyệt PC: `http://localhost:8000/?token=TOKEN_CỦA_BẠN` → hiện giao diện tối với "THIẾT BỊ OFFLINE" (đúng, vì chưa có ESP32).

### 1.4 Giả lập có người để test
Mở PowerShell thứ 2:
```powershell
curl -X POST "http://localhost:8000/api/simulate?token=TOKEN_CỦA_BẠN" -H "Content-Type: application/json" -d "{\"present\": true, \"person\": \"Kiet\", \"confidence\": 0.9}"
```
✅ **Kiểm tra:** dashboard chuyển thành **CÓ NGƯỜI**, hiện tên "Kiet", lịch sử có "Vào phòng". Thử lại với `"present": false` → "TRỐNG" + "Ra khỏi phòng".

> Ghi lại 2 lệnh này để test lại bất cứ lúc nào. Xong thì để server chạy nền (Ctrl+C khi cần tắt).

---

## GIAI ĐOẠN 2 - Cài server lên Raspberry Pi

### 2.1 Copy project sang Pi
Trên PC (PowerShell), từ `D:\`:
```powershell
scp -r D:\HomeAI\server pi@192.168.1.100:~/home-sense-server
```
Hoặc dùng WinSCP kéo thả (dễ hơn nếu hay dùng giao diện).

### 2.2 Cài đặt
```bash
ssh pi@192.168.1.100
cd ~/home-sense-server
python3 -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
openssl rand -hex 24
# Copy chuỗi vừa in, sửa .env:
nano .env
```

### 2.3 Chạy thử bằng tay trước
```bash
uvicorn homesense.main:app --host 0.0.0.0 --port 8000
```
Từ PC mở `http://192.168.1.100:8000/?token=TOKEN` → thấy dashboard.
✅ **Kiểm tra:** dashboard mở được từ PC. Ctrl+C tắt đi.

### 2.4 Cài service chạy 24/7
```bash
sudo cp homesense.service /etc/systemd/system/
sudo nano /etc/systemd/system/homesense.service
```
Sửa `WorkingDirectory` và `ExecStart` nếu đường dẫn khác `~/home-sense-server`, sửa `User=pi` nếu user khác. Lưu (Ctrl+O, Enter, Ctrl+X).

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now homesense
sudo systemctl status homesense
```

### 2.5 Mở firewall (nếu Pi có ufw)
```bash
sudo ufw allow 8000/tcp
sudo ufw allow 5007/udp
sudo ufw allow 5008/udp
sudo ufw allow 8765/udp
```

✅ **Kiểm tra:** `sudo systemctl status homesense` = "active (running)"; khởi động lại Pi (`sudo reboot`) rồi 1 phút sau mở lại dashboard vẫn thấy → service tự chạy.

---

## GIAI ĐOẠN 3 - Đấu dây + nạp firmware ESP32-S3

### 3.1 Đấu dây (5 phút, xem hình ở `docs/wiring.md`)
```
LD2410B     →  ESP32-S3 DevKitC-1
VCC         →  5V        ← BẮT BUỘC 5V, không dùng 3.3V
GND         →  GND
TX          →  GPIO16
RX          →  GPIO17
```
Cắm USB-C vào PC. Vào Device Manager xem cổng COM mới (ví dụ COM9).
> **Board SuperMini 18×23.5mm (TENSTAR)?** IO16/17 chỉ ở pad hàn mặt dưới → thay bằng: **TX→IO4, RX→IO5**, rồi đặt `UART RX GPIO`=4, `UART TX GPIO`=5 trong menuconfig (chi tiết `docs/wiring.md`).

### 3.2 ESP-IDF (máy bạn đã cài xong ✅ - ESP-IDF v5.5.6 ở `D:\esp`)
Mỗi lần mở PowerShell mới, chạy 3 dòng này rồi mới dùng được `idf.py`:
```powershell
$env:IDF_TOOLS_PATH="D:\esp\idf-tools"
$env:PATH="$env:LOCALAPPDATA\Programs\Python\Python311;$env:LOCALAPPDATA\Programs\Python\Python311\Scripts;$env:PATH"
& D:\esp\esp-idf\export.ps1
```
(Lý do có dòng Python 3.11: `python` mặc định trên máy là 3.14 - ESP-IDF không build được với bản đó. Máy đã có sẵn 3.11.)

### 3.3 Cấu hình firmware
```powershell
cd D:\HomeAI\firmware\esp32s3-node
idf.py set-target esp32s3
idf.py menuconfig
```
Trong menu vào **HomeSense config**:
- `WiFi SSID (2.4GHz)`: tên WiFi nhà bạn
- `WiFi password`: mật khẩu WiFi
- `Server IP (Raspberry Pi)`: `192.168.1.100`
- Các mục khác giữ nguyên. Thoát: nhấn `Q`, chọn `Y` để lưu.

### 3.3b Riêng board ESP32-S3 SuperMini (bỏ qua nếu dùng DevKitC)
Chạy **trước** bước menuconfig ở 3.3:
```powershell
Remove-Item sdkconfig -ErrorAction SilentlyContinue
$env:SDKCONFIG_DEFAULTS="sdkconfig.defaults;sdkconfig.defaults.supermini"
idf.py set-target esp32s3
```
Profile này: flash 4MB, tắt PSRAM, console qua USB-C, tối ưu -Os (không dùng cấu hình N16R8 sẽ hỏng boot SuperMini). Sau đó menuconfig + nạp y như 3.3/3.4. Đấu dây board SuperMini nhỏ (TENSTAR 18×23.5mm): header hai bên chỉ có IO1-IO13 + TX/RX → nối LD2410B vào **IO4 (RX) và IO5 (TX)** rồi đặt `UART RX GPIO`=4, `UART TX GPIO`=5 trong menuconfig (IO16/17 nằm ở pad hàn mặt dưới, chỉ dùng nếu hàn được).
✅ Firmware đã build thử **thành công** với profile này trên máy bạn (`build\homesense-node.bin`, ~1.16MB, còn 24% chỗ trống).

### 3.3c Riêng board Seeed Studio XIAO ESP32-C3
Nếu bạn dùng board XIAO ESP32-C3 (chip C3 RISC-V 160MHz):
```powershell
Remove-Item sdkconfig -ErrorAction SilentlyContinue
$env:SDKCONFIG_DEFAULTS="sdkconfig.defaults;sdkconfig.defaults.xiao-c3"
idf.py set-target esp32c3
```
Profile này đã cấu hình sẵn target `esp32c3`, 4MB Flash, tắt PSRAM, console qua USB-C, UART RX = **4** (`D2`), TX = **5** (`D3`). Đấu dây LD2410B: `TX→D2`, `RX→D3`, `VCC→5V`, `GND→GND`.
✅ Firmware đã build thử **thành công** cho XIAO C3 trên máy bạn (`homesense-node.bin` ~1.28MB, DRAM heap còn trống ~174KB).

### 3.4 Nạp firmware
```powershell
idf.py -p COM9 build flash monitor
```
(Đổi COM9 đúng cổng của bạn. Nếu báo lỗi kết nối: giữ nút **BOOT** trên board, nhấn **RST**, thả BOOT rồi nạp lại.)

Log sẽ hiện dần: `wifi connected ip=...`, `LD2410B uart1 rx=16 tx=17`, `ENTER room (radar)` khi bạn vẫy tay trước cảm biến.

### 3.5 Kiểm tra
Trên PC mở dashboard `http://192.168.1.100:8000/?token=TOKEN`.
✅ **Kiểm tra:**
- Card **Radar 24GHz** hiện "Đang di chuyển", khoảng cách nhảy khi bạn đi lại trong phòng
- Card **WiFi CSI** hiện chuyển động + Mẫu/giây > 30
- Thoát/mở lại phòng → "Vào phòng"/"Ra khỏi phòng" xuất hiện trong lịch sử
- Nhấn Ctrl+] trong cửa sổ monitor để thoát (firmware vẫn chạy)

> **Lỗi thường gặp:**
> | Hiện tượng | Nguyên nhân | Sửa |
> |---|---|---|
> | Radar "Không có tín hiệu" | Đảo TX/RX, hoặc cấp 3.3V | Kiểm tra lại dây, chắc chắn VCC=5V |
> | CSI "Mẫu/giây" = 0 | Server Pi chưa chạy (không có gì echo ping) | Kiểm tra service, ufw UDP |
> | WiFi không kết nối | SSID/PW sai hoặc WiFi 5GHz | menuconfig lại |
> | SuperMini: monitor không in gì | Console chưa chuyển USB Serial/JTAG | build lại theo mục 3.3b |
> | App/PC xem được nhưng ESP32 không gửi | Server IP sai trong menuconfig | sửa + nạp lại |
> | Build lỗi `undefined reference to esp_ble_gap_start_advertising` | sdkconfig thiếu BLE 4.2 legacy | Kiểm tra `CONFIG_BT_BLE_42_FEATURES_SUPPORTED=y` trong `sdkconfig.defaults`, xoá `sdkconfig` rồi build lại |
> | `cc1.exe: out of memory` / `MemoryError` khi build | Bộ nhớ RAM hoặc commit bộ nhớ ảo gần cạn (<100MB trống) | Đóng bớt tab trình duyệt/app nặng; build bằng `ninja -C build -j 2` để giảm tải |
> | pip báo `WinError 3 ... 'i:\'` khi cài toolchain | Cache pip là junction trỏ ổ đĩa cũ (từng move sang thẻ SD) | `cmd /c rmdir "%LOCALAPPDATA%\pip\Cache"` rồi chạy lại |

---

## GIAI ĐOẠN 4 - Nhận diện khuôn mặt trên PC

### 4.1 Bật RTSP trên camera
**Ezviz:** app Ezviz → Cài đặt camera → Network / Mạng → RTSP = Bật.
**Imou:** app Imou Life → Cài đặt thiết bị → tài khoản thiết bị (Device Account): bật, đặt mật khẩu, user là `admin`.

### 4.2 Test RTSP bằng VLC trước (bắt buộc - để tách lỗi camera khỏi lỗi worker)
VLC → Media → Open Network Stream, dán một trong:
```
Ezviz:  rtsp://admin:VERIFY_CODE@192.168.1.60:554/h264/ch1/main/av_stream
Ezviz (fw mới): rtsp://admin:VERIFY_CODE@192.168.1.60:554/Streaming/Channels/101
Imou:   rtsp://admin:PASSWORD@192.168.1.60:554/cam/realmonitor?channel=1&subtype=0
```
(VERIFY_CODE = mã 6 ký tự in trên tem camera; thay IP camera của bạn)
✅ **Kiểm tra:** VLC phát được hình. Không được → xem lại bước 4.1, thử cả dòng phụ `subtype=1` / `Channels/102`.

### 4.3 Cài worker
```powershell
cd D:\HomeAI\facial
python -m venv .venv
.venv\Scripts\Activate.ps1
pip install -r requirements.txt
copy .env.example .env
notepad .env
```
Sửa: `RTSP_URL=...` (dán URL VLC chạy được), `HS_SERVER_URL=http://192.168.1.100:8000`, `HS_TOKEN=` (token server Pi).

### 4.4 Thêm mặt người quen
```
D:\HomeAI\facial\gallery\
├── Kiet\
│   ├── 1.jpg    ← mặt rõ, đủ sáng, nhìn thẳng
│   ├── 2.jpg    ← góc khác
│   └── 3.jpg    ← nơi khác trong phòng (ánh sáng khác)
└── Lan\
    └── 1.jpg
```
3-5 ảnh/người là đủ. Chạy `python worker.py` → lần đầu tự tải model (~40MB), in ra `gallery: Kiet (3 ảnh)`.

### 4.5 Chạy & kiểm tra
```powershell
python worker.py
```
Bước vào trước camera.
✅ **Kiểm tra:** console in `-> đã gửi: Kiet (0.61)`; dashboard hiện "Người trong phòng: Kiet". Nếu nhận nhầm thành tên khác: sửa `MATCH_THRESHOLD` trong `.env` lên `0.45-0.5`. Nếu không nhận ai: hạ xuống `0.38`.

> Chạy 24/7 khi PC bật: mở Task Scheduler → Create Task → Trigger: At startup → Action: `powershell -NoProfile -Command "cd D:\HomeAI\facial; .venv\Scripts\python.exe worker.py"` (nhớ tích "Run whether user is logged on or not" nếu muốn chạy nền).

---

## GIAI ĐOẠN 5 - Build app Flutter

### 5.1 Cài Flutter + Android Studio (một lần, ~1 giờ tải)
1. https://docs.flutter.dev/get-started/install/windows → tải Flutter SDK, giải nén vào `C:\src\flutter`, thêm `C:\src\flutter\bin` vào PATH.
2. Cài Android Studio, trong đó cài Android SDK.
3. Mở PowerShell: `flutter doctor` → làm theo hướng dẫn đến khi hết dấu X (chấp nhận ✓ với Android toolchain).

### 5.2 Khởi tạo & thêm quyền BLE
```powershell
cd D:\HomeAI\app
flutter create .
notepad android\app\src\main\AndroidManifest.xml
```
Thêm 4 dòng sau **ngay trước** thẻ `<application>`:
```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.BLUETOOTH_SCAN" android:usesPermissionFlags="neverForLocation" />
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" android:maxSdkVersion="30" />
```
```powershell
flutter pub get
```

### 5.3 Chạy thử trên điện thoại
Bật **Developer options** + **USB debugging** trên điện thoại, cắm USB, chọn "Allow".
```powershell
flutter run
```
✅ **Kiểm tra:** app mở, góc phải hiện badge **LAN** màu xanh, card trạng thái khớp dashboard.

### 5.4 Cấu hình trong app
Tab **Cài đặt**:
- Địa chỉ LAN: `http://192.168.1.100:8000`
- Token: dán token server
- Nhấn **Lưu & kết nối lại** → badge chuyển xanh **LAN**
- Nhấn **Kiểm tra kết nối LAN** → SnackBar "OK - ESP32 trực tuyến..."

### 5.5 Test BLE fallback (quan trọng - đây là lý do chính dùng BLE)
1. Tắt router WiFi (hoặc tắt WiFi điện thoại + rút mạng Pi... chỉ cần app không tới được Pi).
2. Trong app bấm Lưu & kết nối lại. Chờ ~20 giây.
3. Đứng trong vòng ~10m quanh ESP32.
✅ **Kiểm tra:** badge vàng **BLE offline**, card trạng thái vẫn cập nhật realtime (vẫy tay trước radar → "CÓ NGƯỜI"), tên người cuối cùng hiện nếu có.
Bật lại WiFi → app tự về LAN.

### 5.6 Xuất file APK cài cho máy khác
```powershell
flutter build apk --release
# File: D:\HomeAI\app\build\app\outputs\flutter-apk\app-release.apk
```
Copy file này vào điện thoại cài trực tiếp (bật "Cho phép cài từ nguồn không xác định"). Máy khác cài xong chỉ cần nhập LAN URL + token ở tab Cài đặt.

> **Lỗi thường gặp:**
> | Hiện tượng | Sửa |
> |---|---|
> | `flutter doctor` báo Android license | Chạy `flutter doctor --android-licenses`, gõ y hết |
> | App không tìm thấy BLE | Cấp quyền "Thiết bị lân cận" (Android 12+) / "Vị trí" cho app trong Cài đặt điện thoại |
> | Build APK lỗi Java | Cài JDK 17 (qua Android Studio: Settings → Build Tools) |

---

## GIAI ĐOẠN 6 - Xem từ xa qua Cloudflare Tunnel (4G/5G)

### 6.1 Mua domain
Mua ở Namecheap/Cloudflare Registrar (~250-300k/năm, .xyz/.com rẻ). Vào https://dash.cloudflare.com → Add a site → nhập domain → đổi Nameserver tại nơi mua theo hướng dẫn Cloudflare (chờ 5-30 phút).

### 6.2 Cài cloudflared trên Pi
```bash
uname -m    # aarch64 = Pi OS 64-bit → dùng arm64; armv7l = 32-bit → dùng arm
curl -L https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-arm64 -o cloudflared
sudo mv cloudflared /usr/local/bin/ && sudo chmod +x /usr/local/bin/cloudflared
cloudflared --version
```

### 6.3 Tạo tunnel
```bash
cloudflared tunnel login          # mở link trên PC/điện thoại, chọn domain vừa thêm
cloudflared tunnel create homesense
cloudflared tunnel route dns homesense homesense.tenmien.com   # thay tenmien.com của bạn
```
Lệnh create sẽ in ra file JSON (UUID) - nhớ UUID.

### 6.4 Cấu hình & chạy service
```bash
mkdir -p ~/.cloudflared
cp ~/home-sense-server/../cloudflared-config.yml.example ~/.cloudflared/config.yml 2>/dev/null || nano ~/.cloudflared/config.yml
```
Nội dung `~/.cloudflared/config.yml`:
```yaml
tunnel: homesense
credentials-file: /home/pi/.cloudflared/UUID.json
ingress:
  - hostname: homesense.tenmien.com
    service: http://localhost:8000
  - service: http_status:404
```
```bash
sudo cloudflared service install
sudo systemctl status cloudflared
```

### 6.5 Cập nhật app
Tab Cài đặt → Địa chỉ Cloud: `https://homesense.tenmien.com` → Lưu.
✅ **Kiểm tra:** tắt WiFi điện thoại (dùng 4G), mở app → badge xanh **Internet** trong ~5 giây, trạng thái realtime. Mở trình duyệt 4G: `https://homesense.tenmien.com/?token=TOKEN` → dashboard chạy.

> Bảo mật: token chính là chìa khóa - không chia sẻ. Muốn chặn cả dashboard web bằng email: bật Cloudflare Zero Trust → Access (xem cuối `docs/cloudflare.md`).

---

## GIAI ĐOẠN 7 - Vận hành & tinh chỉnh

### 7.1 Lệnh vận hành thường dùng
```bash
sudo systemctl status homesense     # trạng thái server
sudo systemctl restart homesense    # khởi động lại server
sudo journalctl -u homesense -f     # xem log realtime (Ctrl+C thoát)
```
```powershell
# PC: chạy lại face worker
cd D:\HomeAI\facial; .venv\Scripts\python.exe worker.py
```

### 7.2 Tinh chỉnh độ nhạy (chỉ khi cần)
| Vấn đề | Vặn ở đâu | Hướng |
|---|---|---|
| Báo có người khi phòng trống (CSI nhiễu) | firmware: `idf.py menuconfig` → `CSI motion minimum` 6→10 | tăng |
| Người ngồi im lâu bị báo TRỐNG | menuconfig → `CSI presence hold` 45→120 giây | tăng |
| Vào phòng lâu mới báo | `Radar frame timeout` giảm 2500→1500 | giảm |
| Ra khỏi phòng lâu mới báo hết | `Exit dwell` 30→15 giây | giảm |
| Nhận diện nhầm người | facial/.env `MATCH_THRESHOLD` 0.42→0.48 | tăng |
Sau khi sửa firmware: `idf.py -p COM9 build flash monitor` (vẫn giữ WiFi/token vì menuconfig lưu riêng).

### 7.3 Sao lưu định kỳ (1 phút/tháng)
```bash
scp pi@192.168.1.100:~/home-sense-server/homesense.db D:\HomeAI\backup\homesense-YYYYMMDD.db
```
Và copy thư mục `D:\HomeAI` vào ổ cứng ngoài/cloud khi có thay đổi lớn.

### 7.4 Checklist khi có sự cố (theo thứ tự)
1. **Dashboard không mở** → Pi còn sống? `ssh pi@...` → `sudo systemctl status homesense`
2. **Dashboard chạy nhưng "THIẾT BỊ OFFLINE"** → ESP32 mất điện/WiFi? Mở ESP-IDF monitor xem log; kiểm tra ufw UDP
3. **Có người nhưng không hiện tên** → face worker đang chạy? VLC RTSP còn phát? PC có bật?
4. **App báo Mất kết nối** → thử lần lượt: LAN (điện thoại cùng WiFi nhà?) → Cloud (cloudflared chạy?) → BLE (đến gần ESP32?)
5. **BLE không thấy thiết bị** → quyền Bluetooth/Vị trí của app; ESP32 có đang nguồn; thử tắt/mở Bluetooth điện thoại

---

## Phụ lục: những gì hệ thống làm được sau khi xong

- Biết phòng **có người hay không** kể cả trong bóng tối, qua chăn/màn (radar + CSI)
- Biết **ai vào phòng** (nhận diện mặt offline, không phí cloud camera)
- Xem **realtime + lịch sử** từ bất kỳ đâu (app + web)
- Vẫn biết trạng thái khi **mất mạng Internet hoàn toàn** (BLE, trong bán kính ~10m)
- Nền tảng sẵn sàng để thêm: thông báo đẩy, bật đèn/điều hòa theo người, đếm số người, cảnh báo té ngã (xem `docs/roadmap.md`)
