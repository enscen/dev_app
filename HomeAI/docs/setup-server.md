# Cài server lên Raspberry Pi 3B+

Yêu cầu: Raspberry Pi OS (Bookworm 64-bit khuyến nghị), đã kết nối mạng LAN, bật SSH.

## Cách nhanh (khuyến nghị)

Copy thư mục `home-sense` sang Pi rồi chạy:

```bash
scp -r home-sense pi@192.168.1.100:~/
ssh pi@192.168.1.100
cd ~/home-sense
sudo bash scripts/setup-pi.sh
```

Script sẽ: cài python3-venv, tạo venv, cài dependencies, tạo `server/.env` với token ngẫu nhiên, cài systemd service `homesense`, mở firewall (nếu có ufw).

## Cách thủ công

```bash
sudo apt update && sudo apt install -y python3-venv
cd server
python3 -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
nano .env            # đổi HS_TOKEN thành chuỗi ngẫu nhiên (openssl rand -hex 24)
uvicorn homesense.main:app --host 0.0.0.0 --port 8000
```

## Cấu hình `server/.env`

```ini
HS_TOKEN=...                # token bí mật cho app + face worker
HS_HOST=0.0.0.0
HS_PORT=8000
HS_STATE_PORT=5007          # UDP nhận trạng thái ESP32
HS_PING_PORT=5008           # UDP echo cho traffic CSI
HS_ESP_PORT=8765            # UDP đẩy identity về ESP32
HS_DB=./homesense.db
HS_FACE_TTL=300             # giây - sự kiện mặt còn hiệu lực
HS_PRESENT_TTL=15           # giây không nhận packet → ESP32 coi như offline
```

## Kiểm tra

- Dashboard: `http://<ip-pi>:8000/?token=HS_TOKEN` (web tự host, mở trên điện thoại/PC trong LAN)
- API: `curl http://<ip-pi>:8000/api/state?token=...`
- Log: `sudo journalctl -u homesense -f`
- Restart: `sudo systemctl restart homesense`

## Ghi chú Pi 3B+

- Server này rất nhẹ (chỉ Python asyncio + sqlite3), Pi 3B+ chạy tốt.
- **Không** chạy face recognition trên Pi 3B+ (quá yếu) - dùng PC, xem `docs/setup-face.md`.
- Đặt IP tĩnh cho Pi trong router (hoặc DHCP reservation) để firmware trỏ tới cố định.
- Nhiệt độ: Pi 3B+ chạy tầm 60-70°C, dùng tản nhiệt nhôm là đủ.
