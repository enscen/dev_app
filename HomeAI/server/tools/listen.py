import json
import socket
import sys

port = int(sys.argv[1]) if len(sys.argv) > 1 else 5007

sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
sock.bind(("0.0.0.0", port))
print(f"listening UDP :{port} (Ctrl+C to stop)")

while True:
    data, addr = sock.recvfrom(4096)
    try:
        payload = json.loads(data)
        print(f"{addr[0]} -> {json.dumps(payload, ensure_ascii=False)}")
    except ValueError:
        print(f"{addr[0]} -> {data[:120]!r}")
