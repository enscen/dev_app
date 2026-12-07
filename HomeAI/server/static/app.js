const params = new URLSearchParams(location.search);
let token = params.get("token") || localStorage.getItem("hs_token") || "";
if (params.get("token")) {
  localStorage.setItem("hs_token", params.get("token"));
} else if (!token) {
  token = prompt("Nhập HS_TOKEN (trong server/.env):") || "";
  localStorage.setItem("hs_token", token);
}

const $ = (id) => document.getElementById(id);
let ws = null;

const RADAR_STATES = {
  0: "Không phát hiện",
  1: "Đang di chuyển",
  2: "Đứng yên",
  3: "Di chuyển + đứng yên",
};

function fmtTime(ts) {
  const d = new Date(ts * 1000);
  const pad = (n) => String(n).padStart(2, "0");
  return `${pad(d.getDate())}/${pad(d.getMonth() + 1)} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}

function fmtUptime(s) {
  if (s == null) return "-";
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60);
  return `${h}h ${m}m`;
}

function renderState(d) {
  if (d.server_ip) {
    const srvBadge = $("server-ip-val");
    if (srvBadge) srvBadge.textContent = d.server_ip;
  }
  $("device").textContent = d.device ? `(${d.device})` : "";
  const status = $("status");
  if (!d.online) {
    status.textContent = "THIẾT BỊ OFFLINE";
    status.className = "status offline";
  } else if (d.present) {
    status.textContent = "CÓ NGƯỜI";
    status.className = "status present";
  } else {
    status.textContent = "TRỐNG";
    status.className = "status empty";
  }

  const count = d.connected_count ?? (d.online ? 1 : 0);
  const espBadge = $("esp-badge");
  if (espBadge) {
    espBadge.textContent = `${count} ESP kết nối`;
    if (count > 0) espBadge.classList.add("on");
    else espBadge.classList.remove("on");
  }

  const devCount = $("dev-count");
  if (devCount) {
    const total = d.total_nodes || count;
    devCount.textContent = `${count}/${total} online`;
    if (count > 0) devCount.classList.add("on");
    else devCount.classList.remove("on");
  }

  const listEl = $("nodes-list");
  if (listEl) {
    listEl.innerHTML = "";
    const nodes = d.nodes || [];
    if (nodes.length === 0) {
      if (d.online) {
        listEl.innerHTML = `<div class="node-item"><span class="node-name">${d.device || "ESP32"}</span><span class="node-ip">${d.wifi?.ip || "-"}</span></div>`;
      } else {
        listEl.innerHTML = `<div style="color:var(--muted);font-size:13px;padding:4px 0;">Chưa phát hiện thiết bị ESP nào</div>`;
      }
    } else {
      for (const n of nodes) {
        const item = document.createElement("div");
        item.className = "node-item";
        const csiPps = n.csi?.pps != null ? `${n.csi.pps} pps` : "-";
        const radarTxt = n.radar?.ok ? "Radar OK" : "Radar -";
        item.innerHTML = `
          <div class="node-left">
            <span class="node-status-dot ${n.online ? "on" : ""}"></span>
            <span class="node-name">${n.device}</span>
            <span class="node-ip">(${n.ip})</span>
          </div>
          <div class="node-meta">
            <span>${n.online ? `CSI: ${csiPps} | ${radarTxt}` : "Mất kết nối"}</span>
            ${n.online ? `
            <div class="node-actions">
              <button class="btn-node btn-node-blink" onclick="blinkNode('${n.ip}')" title="Nháy LED onboard 20s">💡 Nháy</button>
              <button class="btn-node btn-node-ota" onclick="otaNode('${n.ip}')" title="Nạp Firmware mới qua WiFi">⚡ OTA</button>
              <button class="btn-node btn-node-cfg" onclick="fillNodeConfig('${n.ip}','${n.device}')" title="Cấu hình WiFi cho node này">⚙️ WiFi</button>
            </div>
            ` : ""}
          </div>
        `;
        listEl.appendChild(item);
      }
    }
  }

  $("person").textContent = d.present
    ? (d.person ? `Người trong phòng: ${d.person} (${Math.round(d.person_conf * 100)}%)` : "Người trong phòng: chưa nhận diện được")
    : "";

  $("conf-bar").style.width = `${Math.round((d.confidence || 0) * 100)}%`;
  $("meta").textContent = d.online ? `Độ tin cậy ${Math.round((d.confidence || 0) * 100)}%` : "Không nhận được dữ liệu từ ESP";

  const r = d.radar || {};
  $("radar-state").textContent = r.ok ? RADAR_STATES[r.state] ?? "-" : "Không có tín hiệu";
  $("radar-mov").textContent = r.ok ? `${r.mov_cm} cm` : "-";
  $("radar-stat").textContent = r.ok ? `${r.stat_cm} cm` : "-";
  $("radar-det").textContent = r.ok ? `${r.det_cm} cm` : "-";

  const c = d.csi || {};
  $("csi-presence").textContent = c.present ? "Phát hiện chuyển động" : "Không chuyển động";
  $("csi-bar").style.width = `${Math.min(100, Math.round(c.motion || 0) * 2)}%`;
  $("csi-motion").textContent = (c.motion ?? 0).toFixed(1);
  $("csi-rssi").textContent = `${c.rssi ?? "-"} dBm`;
  $("csi-pps").textContent = c.pps ?? "-";

  $("dev-face").textContent = d.last_face
    ? `${d.last_face.person} (${fmtTime(d.last_face.ts)})`
    : "-";
}

function eventLine(e) {
  const li = document.createElement("li");
  const labels = { enter: "Vào phòng", exit: "Ra khỏi phòng", face: "Nhận diện khuôn mặt" };
  const who = e.person ? `: ${e.person}` : "";
  li.innerHTML = `<span class="time">${fmtTime(e.ts)}</span><span class="kind ${e.kind}">${labels[e.kind] || e.kind}${who}</span>`;
  return li;
}

function renderEvents(list) {
  const ul = $("events");
  ul.innerHTML = "";
  for (const e of list) ul.appendChild(eventLine(e));
}

function addEvent(e) {
  const ul = $("events");
  ul.insertBefore(eventLine(e), ul.firstChild);
  while (ul.children.length > 100) ul.removeChild(ul.lastChild);
}

function connect() {
  const proto = location.protocol === "https:" ? "wss:" : "ws:";
  ws = new WebSocket(`${proto}//${location.host}/ws?token=${encodeURIComponent(token)}`);
  ws.onopen = () => {
    $("dot").classList.add("on");
    $("conn-text").textContent = "Trực tuyến";
  };
  ws.onclose = () => {
    $("dot").classList.remove("on");
    $("conn-text").textContent = "Mất kết nối, thử lại...";
    setTimeout(connect, 3000);
  };
  ws.onmessage = (ev) => {
    const msg = JSON.parse(ev.data);
    if (msg.type === "state") renderState(msg.data);
    else if (msg.type === "event") addEvent(msg);
    else if (msg.type === "history") renderEvents(msg.events);
  };
}

connect();
setInterval(() => {
  if (ws && ws.readyState === WebSocket.OPEN) ws.send("ping");
}, 20000);

const togglePassBtn = $("toggle-pass");
const passInput = $("wifi-pass");
if (togglePassBtn && passInput) {
  togglePassBtn.addEventListener("click", () => {
    const isPass = passInput.type === "password";
    passInput.type = isPass ? "text" : "password";
    togglePassBtn.innerHTML = isPass
      ? `<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24"></path>
          <line x1="1" y1="1" x2="23" y2="23"></line>
        </svg>`
      : `<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"></path>
          <circle cx="12" cy="12" r="3"></circle>
        </svg>`;
  });
}

const srvIpInput = $("wifi-server-ip");
fetch("/api/health")
  .then((r) => r.json())
  .then((data) => {
    if (srvIpInput && data.server_ip && (!srvIpInput.value || srvIpInput.value === "127.0.0.1" || srvIpInput.value === "localhost")) {
      srvIpInput.value = data.server_ip;
    }
  })
  .catch(() => {});

const usbBtn = $("usb-btn");
if (usbBtn) {
  usbBtn.addEventListener("click", async () => {
    const ssid = $("wifi-ssid").value.trim();
    const password = $("wifi-pass").value;
    const server_ip = $("wifi-server-ip").value.trim() || location.hostname;
    const statusEl = $("wifi-status");

    if (!ssid) {
      statusEl.textContent = "Chưa nhập tên WiFi!";
      statusEl.className = "wifi-status err";
      return;
    }

    statusEl.textContent = "Đang tìm board ESP cắm cáp USB và gửi cấu hình...";
    statusEl.className = "wifi-status";

    try {
      const res = await fetch(`/api/device/usb?token=${encodeURIComponent(token)}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ssid, password, server_ip }),
      });
      const data = await res.json();
      if (res.ok && data.ok) {
        const portsStr = (data.ports && data.ports.length > 0) ? data.ports.join(", ") : (data.port || "USB");
        const countTxt = (data.count && data.count > 1) ? `cả ${data.count} board (${portsStr})` : `board (${portsStr})`;
        statusEl.textContent = `Thành công! Đã cấu hình ${countTxt} -> WiFi: '${ssid}', Server IP: '${server_ip}'. Thiết bị đang tự kết nối.`;
        statusEl.className = "wifi-status ok";
      } else {
        statusEl.textContent = `Lỗi USB: ${data.detail || "Không gửi được qua cổng USB"}`;
        statusEl.className = "wifi-status err";
      }
    } catch (err) {
      statusEl.textContent = "Lỗi kết nối tới máy chủ!";
      statusEl.className = "wifi-status err";
    }
  });
}

$("wifi-btn").addEventListener("click", async () => {
  const ssid = $("wifi-ssid").value.trim();
  const password = $("wifi-pass").value;
  const server_ip = $("wifi-server-ip").value.trim();
  const statusEl = $("wifi-status");
  if (!ssid) {
    statusEl.textContent = "Chưa nhập tên WiFi!";
    statusEl.className = "wifi-status err";
    return;
  }
  statusEl.textContent = "Đang gửi lệnh đổi WiFi qua mạng...";
  statusEl.className = "wifi-status";
  try {
    const res = await fetch(`/api/device/wifi?token=${encodeURIComponent(token)}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ssid, password, server_ip }),
    });
    const data = await res.json();
    if (res.ok && data.ok) {
      statusEl.textContent = `Đã gửi lệnh đổi sang '${ssid}' (Server IP: ${server_ip || "giữ nguyên"}). Chờ ESP32 kết nối lại...`;
      statusEl.className = "wifi-status ok";
    } else {
      statusEl.textContent = `Lỗi: ${data.detail || "Không gửi được"}`;
      statusEl.className = "wifi-status err";
    }
  } catch (err) {
    statusEl.textContent = "Lỗi kết nối tới máy chủ!";
    statusEl.className = "wifi-status err";
  }
});

const BLE_SVC_UUID = 0xabf0;
const BLE_CHAR_CFG_UUID = 0xabf3;
const bleBtn = $("ble-btn");
if (bleBtn) {
  bleBtn.addEventListener("click", async () => {
    const ssid = $("wifi-ssid").value.trim();
    const password = $("wifi-pass").value;
    const server_ip = $("wifi-server-ip").value.trim() || location.hostname;
    const statusEl = $("wifi-status");

    if (!navigator.bluetooth) {
      statusEl.textContent = "Trình duyệt chưa hỗ trợ Web Bluetooth! Vui lòng dùng Chrome hoặc Edge trên PC/Android.";
      statusEl.className = "wifi-status err";
      return;
    }
    if (!ssid) {
      statusEl.textContent = "Vui lòng nhập tên WiFi trước khi cấu hình!";
      statusEl.className = "wifi-status err";
      return;
    }

    statusEl.textContent = "Đang tìm thiết bị HomeSense qua Bluetooth (hãy chọn board trong danh sách popup)...";
    statusEl.className = "wifi-status";

    try {
      const device = await navigator.bluetooth.requestDevice({
        filters: [{ namePrefix: "HomeSense" }],
        optionalServices: [BLE_SVC_UUID],
      });

      statusEl.textContent = `Đang kết nối Bluetooth tới ${device.name}...`;
      const gattServer = await device.gatt.connect();

      statusEl.textContent = "Đang tìm kênh cấu hình...";
      const service = await gattServer.getPrimaryService(BLE_SVC_UUID);
      const charCfg = await service.getCharacteristic(BLE_CHAR_CFG_UUID);

      statusEl.textContent = "Đang gửi cấu hình WiFi & Server IP vào ESP32...";
      const payload = JSON.stringify({ ssid, password, server_ip });
      const encoder = new TextEncoder();
      await charCfg.writeValue(encoder.encode(payload));

      statusEl.textContent = `Thành công! Đã cấu hình ${device.name} -> WiFi: '${ssid}', Server: '${server_ip}'. Thiết bị đang tự kết nối.`;
      statusEl.className = "wifi-status ok";

      setTimeout(() => {
        if (device.gatt && device.gatt.connected) device.gatt.disconnect();
      }, 1500);
    } catch (err) {
      console.error(err);
      if (err.name === "NotFoundError") {
        statusEl.textContent = "Đã hủy chọn thiết bị Bluetooth.";
        statusEl.className = "wifi-status";
      } else {
        statusEl.textContent = `Lỗi Bluetooth: ${err.message || err}`;
        statusEl.className = "wifi-status err";
      }
    }
  });
}

// --- Firmware USB Flasher ---
const flashPortSel = $("flash-port");
const refreshPortsBtn = $("refresh-ports-btn");
const flashBtn = $("flash-btn");
const flashEraseCheck = $("flash-erase");
const flashAutoConfigCheck = $("flash-autoconfig");
const flashStatusEl = $("flash-status");
const flashLogEl = $("flash-log");

async function loadComPorts() {
  if (!flashPortSel) return;
  try {
    const res = await fetch(`/api/device/ports?token=${encodeURIComponent(token)}`);
    const data = await res.json();
    if (res.ok && data.ports) {
      const prevVal = flashPortSel.value;
      flashPortSel.innerHTML = '<option value="auto">Tự động nhận diện ESP32</option>';
      data.ports.forEach((p) => {
        const opt = document.createElement("option");
        opt.value = p.port;
        opt.textContent = `${p.port} - ${p.desc}${p.is_esp ? " (ESP32)" : ""}`;
        flashPortSel.appendChild(opt);
      });
      if (prevVal && [...flashPortSel.options].some((o) => o.value === prevVal)) {
        flashPortSel.value = prevVal;
      }
    }
  } catch (err) {
    console.error("Lỗi tải cổng COM:", err);
  }
}

if (refreshPortsBtn) {
  refreshPortsBtn.addEventListener("click", () => {
    loadComPorts();
  });
}

if (flashBtn) {
  flashBtn.addEventListener("click", async () => {
    const port = flashPortSel.value;
    const erase_first = flashEraseCheck ? flashEraseCheck.checked : false;
    const autoconfig = flashAutoConfigCheck ? flashAutoConfigCheck.checked : true;
    const wifi_ssid = autoconfig ? $("wifi-ssid").value.trim() : null;
    const wifi_pass = autoconfig ? $("wifi-pass").value : null;
    const server_ip = autoconfig ? ($("wifi-server-ip").value.trim() || location.hostname) : null;

    flashStatusEl.textContent = "⚡ Đang nạp firmware qua USB (quá trình mất khoảng 10-15 giây)...";
    flashStatusEl.className = "flash-status working";
    flashLogEl.style.display = "block";
    flashLogEl.textContent = "Đang kết nối bootloader ESP32 và nạp flash...";
    flashBtn.disabled = true;

    try {
      const res = await fetch(`/api/device/flash?token=${encodeURIComponent(token)}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          port: port === "auto" ? null : port,
          erase_first,
          wifi_ssid: wifi_ssid || null,
          wifi_pass: wifi_pass || null,
          server_ip: server_ip || null,
        }),
      });
      const data = await res.json();
      flashLogEl.textContent = data.log || (data.detail ? JSON.stringify(data.detail) : "");

      if (res.ok && data.ok) {
        let msg = `✅ Nạp firmware thành công vào cổng ${data.port}!`;
        if (data.config_applied) {
          msg += ` Đã tự động cấu hình WiFi '${wifi_ssid}'.`;
        }
        flashStatusEl.textContent = msg;
        flashStatusEl.className = "flash-status ok";
      } else {
        flashStatusEl.textContent = `❌ Lỗi nạp firmware: ${data.error || data.detail || "Không thành công"}`;
        flashStatusEl.className = "flash-status err";
      }
    } catch (err) {
      flashStatusEl.textContent = `❌ Lỗi kết nối máy chủ: ${err.message || err}`;
      flashStatusEl.className = "flash-status err";
    } finally {
      flashBtn.disabled = false;
window.blinkNode = async function(ip) {
  try {
    const res = await fetch(`/api/device/blink?token=${encodeURIComponent(token)}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ip, duration: 20 })
    });
    const d = await res.json();
    alert(`💡 Đã gửi lệnh nháy LED 20s tới ${ip}`);
  } catch (e) {
    alert(`Lỗi nháy LED: ${e.message || e}`);
  }
};

window.otaNode = async function(ip) {
  if (!confirm(`Xác nhận nạp Firmware OTA qua WiFi cho node ${ip}?`)) return;
  try {
    const res = await fetch(`/api/device/ota?token=${encodeURIComponent(token)}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ip })
    });
    const d = await res.json();
    alert(`⚡ Đã gửi lệnh OTA tới ${ip}. Board đang tải firmware mới và sẽ tự khởi động lại.`);
  } catch (e) {
    alert(`Lỗi gửi OTA: ${e.message || e}`);
  }
};

window.fillNodeConfig = function(ip, name) {
  const srvInput = $("wifi-server-ip");
  if (srvInput && (!srvInput.value || srvInput.value === "localhost" || srvInput.value === "127.0.0.1")) {
    srvInput.value = $("server-ip-val")?.textContent || location.hostname;
  }
  const statusEl = $("wifi-status");
  if (statusEl) {
    statusEl.textContent = `Chuẩn bị đổi cấu hình WiFi cho ${name} (${ip}). Nhập SSID & Mật khẩu bên dưới rồi bấm "Đổi qua WiFi (UDP)".`;
    statusEl.className = "wifi-status";
  }
  const form = $("wifi-form");
  if (form) form.scrollIntoView({ behavior: "smooth" });
};

loadComPorts();
    }
  });
}

const otaBtn = $("ota-btn");
if (otaBtn) {
  otaBtn.addEventListener("click", async () => {
    try {
      const stateRes = await fetch(`/api/state?token=${encodeURIComponent(token)}`);
      const stateData = await stateRes.json();
      const onlineNodes = (stateData.nodes || []).filter(n => n.online && n.ip && n.ip !== "0.0.0.0");
      if (onlineNodes.length === 0) {
        flashStatusEl.textContent = "❌ Không có board nào đang Online để nạp qua WiFi!";
        flashStatusEl.className = "flash-status err";
        return;
      }
      flashStatusEl.textContent = `🚀 Đang gửi lệnh OTA tới ${onlineNodes.length} thiết bị qua WiFi...`;
      flashStatusEl.className = "flash-status working";
      flashLogEl.style.display = "block";
      flashLogEl.textContent = "Gửi lệnh OTA...\n";

      for (const n of onlineNodes) {
        flashLogEl.textContent += `-> Đang kích hoạt OTA cho ${n.device} (${n.ip})...\n`;
        const res = await fetch(`/api/device/ota?token=${encodeURIComponent(token)}`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ ip: n.ip })
        });
        const d = await res.json();
        flashLogEl.textContent += `   URL tải: ${d.url}\n`;
      }
      flashStatusEl.textContent = `✅ Đã gửi lệnh OTA thành công! Các board đang tải firmware mới và sẽ tự khởi động lại trong 10-15s.`;
      flashStatusEl.className = "flash-status ok";
    } catch (e) {
      flashStatusEl.textContent = `❌ Lỗi gửi lệnh OTA: ${e.message || e}`;
      flashStatusEl.className = "flash-status err";
    }
  });
}

loadComPorts();

