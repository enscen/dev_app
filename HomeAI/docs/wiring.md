# Đấu dây ESP32-S3 + HLK-LD2410B

Board khuyến nghị ban đầu: **ESP32-S3 DevKitC-1 N16R8**. Nếu dùng **ESP32-S3 SuperMini** hoặc **Seeed Studio XIAO ESP32-C3** (đã test build thành công) - xem mục riêng bên dưới. Chân UART khác thì sửa trong menuconfig.

## LD2410B → ESP32-S3

| LD2410B | ESP32-S3 | Ghi chú |
|---|---|---|
| VCC | **5V** | Bắt buộc 5V (sensor có LDO 5→3.3V, cấp 3.3V sẽ yếu/nhấp nháy) |
| GND | GND | Nối chung |
| TX | **GPIO16** (RX của ESP) | Logic 3.3V, nối trực tiếp OK |
| RX | **GPIO17** (TX của ESP) | Logic 3.3V, nối trực tiếp OK |

```
LD2410B          ESP32-S3 DevKitC-1
 VCC ──────────── 5V
 GND ──────────── GND
 TX  ──────────── GPIO16
 RX  ──────────── GPIO17
```

- Chân 16/17 an toàn với board N16R8 (PSRAM octal dùng 35-37, USB dùng 19/20).
- Không nối jumper nào vào GPIO 0/45/46 (strapping).
- UART1, 256000 baud, mode basic (không cần bật engineering mode).

## Biến thể: ESP32-S3 SuperMini (FH4R2) - bản TENSTAR ROBOT 18×23.5mm

Board chia chân làm 2 loại:

- **Header 2.54mm hai bên (cắm jumper được ngay):** `5V`, `GND`, `3V3`, `TX`(IO43), `RX`(IO44), `IO1`-`IO13` → 15 GPIO
- **Pad hàn nhỏ mặt dưới (bước chân nhỏ, khó dùng jumper):** IO14-IO18, IO21, IO33-IO42, IO45-IO48, `BAT+`, `BAT-`

→ **Đấu LD2410B vào header hai bên**, dùng IO4 + IO5 thay cho IO16/17:

| LD2410B | ESP32-S3 SuperMini | Ghi chú |
|---|---|---|
| VCC | **5V** | Chân 5V trên header (lấy từ USB-C) |
| GND | GND | |
| TX | **IO4** | Đặt `UART RX GPIO` = 4 trong menuconfig |
| RX | **IO5** | Đặt `UART TX GPIO` = 5 trong menuconfig |

Lưu ý riêng board này:
- IO16/IO17 **vẫn có** nhưng nằm ở pad hàn mặt dưới - nếu bạn hàn được thì đấu như DevKitC và giữ menuconfig mặc định 16/17.
- Tránh dùng: IO0 (nút BOOT), IO3/IO45/IO46 (strapping), IO43/IO44 (console UART0), IO48 (đèn LED + RGB - dùng sẽ nháy đèn).
- USB-C là native USB → xem log bằng USB Serial/JTAG (profile `sdkconfig.defaults.supermini` đã đặt sẵn).
- **Flash 4MB + PSRAM quad** → phải build bằng profile supermini, không dùng cấu hình N16R8.
- Có sẵn mạch sạc pin Li-Po + pad BAT+/BAT- (tùy chọn chạy bằng pin - lưu ý radar ăn ~80mA nên pin tụt nhanh).
- RGB LED gắn IO48 - firmware không dùng, kệ nó.

## Biến thể: Seeed Studio XIAO ESP32-C3 (21×17.5mm)

Board siêu nhỏ của Seeed Studio, chip ESP32-C3 (RISC-V 160MHz, 400KB SRAM, 4MB Flash, WiFi 4 + BLE 5.0, có CSI). Đã build firmware thành công với profile `sdkconfig.defaults.xiao-c3`.

| LD2410B | XIAO ESP32-C3 | Tên chân trên mạch | Ghi chú |
|---|---|---|---|
| VCC | **5V** | `5V` (hoặc `VUSB`) | Cấp nguồn 5V từ cổng Type-C |
| GND | **GND** | `GND` | Nối chung |
| TX | **GPIO4** | **`D2`** | `UART RX GPIO` = 4 (mặc định trong profile xiao-c3) |
| RX | **GPIO5** | **`D3`** | `UART TX GPIO` = 5 (mặc định trong profile xiao-c3) |

```
LD2410B          XIAO ESP32-C3
 VCC ──────────── 5V
 GND ──────────── GND
 TX  ──────────── D2 (GPIO4)
 RX  ──────────── D3 (GPIO5)
```

Sơ đồ chân XIAO ESP32-C3 để đối chiếu:
- Hàng trái (nhìn từ mặt trên, USB-C quay lên): `D0`(IO2), `D1`(IO3), `D2`(IO4), `D3`(IO5), `D4`(IO6), `D5`(IO7), `D6`(IO8)
- Hàng phải: `5V`, `GND`, `3V3`, `D10`(IO21), `D9`(IO20), `D8`(IO10), `D7`(IO9)

Lưu ý riêng XIAO C3:
- Cắm radar vào **D2 (IO4)** và **D3 (IO5)** - đây là chân GPIO tự do, không vướng strapping pin (tránh D0/IO2, D6/IO8, D7/IO9).
- Log ra qua native USB Serial/JTAG (cổng Type-C trên board).
- Flash 4MB, không có PSRAM - firmware chiếm ~1.28MB (RAM còn trống ~174KB).
- Có 2 pad pin Li-Po ở mặt sau (`BAT+`, `BAT-`) và chip quản lý sạc tích hợp (có thể cắm pin Li-Po 3.7V làm UPS mini).

## Nguồn

- DevKitC-1 cấp 5V cho LD2410B từ chân 5V trên board OK (radar ăn ~80mA).
- Có thể dùng nguồn USB 5V 2A chung cho cả hai.

## Bố trí trong phòng

- Đặt ESP32-S3 + LD2410B cao ~1.2-2m, không sau vật kim loại/kính dày (radar 24GHz bị chắn bởi kim loại, xuyên kính/kính mờ kém).
- Radar quay đầu cảm biến về phía khu vực cần theo dõi (góc mở ~±60°, xa 6m).
- CSI dùng chính WiFi 2.4GHz của router; ESP32 đặt cách router 3-10m để sóng phủ qua vùng có người - càng nhiều reflection qua người, CSI càng nhạy.
- Camera Ezviz/Imou đặt ngang tầm mặt, hướng cửa ra vào để bắt khuôn mặt lúc vào phòng.
