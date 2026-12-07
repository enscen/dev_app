#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SERVER_DIR="$ROOT/server"

echo "== HomeSense setup server =="
sudo apt-get update -y
sudo apt-get install -y python3-venv python3-pip

cd "$SERVER_DIR"
python3 -m venv .venv
. .venv/bin/activate
pip install --upgrade pip
pip install -r requirements.txt

if [ ! -f .env ]; then
  cp .env.example .env
  TOKEN=$(openssl rand -hex 24)
  sed -i "s/change-me-to-random-hex/$TOKEN/" .env
  echo
  echo "Token đã tạo - ghi lại để nhập vào app + face worker:"
  echo "  $TOKEN"
  echo
else
  echo ".env đã tồn tại, giữ nguyên"
fi

sed "s|/home/pi/home-sense|$ROOT|g" homesense.service | sudo tee /etc/systemd/system/homesense.service > /dev/null
sudo systemctl daemon-reload
sudo systemctl enable --now homesense
sleep 2
sudo systemctl --no-pager --lines=5 status homesense || true

IP=$(hostname -I | awk '{print $1}')
TOKEN=$(grep '^HS_TOKEN=' "$SERVER_DIR/.env" | cut -d= -f2)
echo
echo "Xong. Dashboard: http://$IP:8000/?token=$TOKEN"
