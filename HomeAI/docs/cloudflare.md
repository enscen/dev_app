# Cloudflare Tunnel - xem nhà từ 4G/5G

Mục tiêu: app/dashboard truy cập `https://homesense.tenmien.com` trỏ về Pi, **không cần mở port, không cần IP tĩnh** (nhà bạn có thể đang CGNAT).

## 1. Chuẩn bị

- 1 tên miền (ví dụ mua .xyz/.top ~200-300k/năm, hoặc free domain từ Namecheap/Cloudflare)
- Đưa domain về Cloudflare (Add site, đổi nameserver theo hướng dẫn)

## 2. Cài cloudflared trên Pi

```bash
# ARM64 (Raspberry Pi OS 64-bit):
curl -L https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-arm64 -o cloudflared
# ARM32 (Pi OS 32-bit):
# curl -L https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-arm -o cloudflared
sudo mv cloudflared /usr/local/bin/ && sudo chmod +x /usr/local/bin/cloudflared
cloudflared --version
```

## 3. Đăng nhập & tạo tunnel

```bash
cloudflared tunnel login                          # mở link trên browser, chọn domain
cloudflared tunnel create homesense
cloudflared tunnel route dns homesense homesense.tenmien.com
```

File credentials sẽ nằm ở `~/.cloudflared/<uuid>.json`.

## 4. Cấu hình

Copy mẫu `scripts/cloudflared-config.yml.example` về `~/.cloudflared/config.yml` rồi sửa:

```yaml
tunnel: homesense
credentials-file: /home/pi/.cloudflared/<uuid>.json
ingress:
  - hostname: homesense.tenmien.com
    service: http://localhost:8000
  - service: http_status:404
```

## 5. Chạy như service

```bash
sudo cloudflared service install
sudo systemctl enable --now cloudflared
sudo systemctl status cloudflared
```

## 6. Trong app

- Địa chỉ Cloud: `https://homesense.tenmien.com`
- Token: `HS_TOKEN` như cũ. WebSocket đi qua tunnel ở `wss://homesense.tenmien.com/ws?token=...`

## Bảo mật (khuyến nghị)

- Token app rất quan trọng vì tunnel mở ra Internet. Dùng `openssl rand -hex 32`.
- Bật **Cloudflare Access** (Zero Trust, free 50 user) để chặn hẳn người lạ vào dashboard web:
  Cloudflare Dashboard → Zero Trust → Access → Applications → Add self-hosted → `homesense.tenmien.com` → policy chỉ email của bạn. App điện thoại dùng WS kèm token nên vẫn hoạt động (Access áp cho đường web; nếu app bị chặn, thêm service token hoặc tạo subdomain riêng `api.homesense...` không gắn Access).

## Kiểm tra nhanh trước khi mua domain (tùy chọn)

```bash
cloudflared tunnel --url http://localhost:8000
# Nhận link https://random-words.trycloudflare.com - dán vào app để thử qua 4G
```
Link này đổi mỗi lần chạy, chỉ dùng để thử.
