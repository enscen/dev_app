package com.homesense.app;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class MobileServer {
    public static final int PORT_STATE = 5007;
    public static final int PORT_PING = 5008;
    public static final int PORT_HTTP = 8000;

    public static class NodeInfo {
        public String name = "";
        public String ip = "";
        public boolean present = false;
        public float confidence = 0.0f;
        public float motion = 0.0f;
        public int rssi = 0;
        public int pps = 0;
        public long lastSeenMs = 0;
    }

    public interface ServerListener {
        void onServerStarted(String localIp);
        void onServerStopped();
        void onStateUpdated(boolean roomPresent, float roomConfidence, float maxMotion, int nodeCount, List<NodeInfo> nodes);
        void onEchoPingReceived(int count);
        void onError(String message);
    }

    private final ServerListener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isRunning = false;

    private DatagramSocket stateSocket;
    private DatagramSocket pingSocket;
    private ServerSocket httpSocket;

    private final Map<String, NodeInfo> nodes = new ConcurrentHashMap<>();
    private int echoPingCount = 0;
    private long lastPresenceTimeMs = 0;
    private volatile boolean lastRoomPresent = false;
    private volatile float lastRoomConfidence = 0.0f;
    private volatile float lastMaxMotion = 0.0f;

    public MobileServer(ServerListener listener) {
        this.listener = listener;
    }

    public boolean isRunning() {
        return isRunning;
    }

    public static void sendUdpCommand(String targetIp, String jsonPayload) {
        new Thread(() -> {
            try (DatagramSocket socket = new DatagramSocket()) {
                byte[] data = jsonPayload.getBytes(StandardCharsets.UTF_8);
                DatagramPacket packet = new DatagramPacket(data, data.length, InetAddress.getByName(targetIp), 8765);
                socket.send(packet);
            } catch (Exception ignored) {}
        }).start();
    }

    public static void sendBlinkCommand(String targetIp, int durationSeconds) {
        sendUdpCommand(targetIp, "{\"cmd\":\"blink\",\"duration\":" + durationSeconds + "}");
    }

    public static void sendOtaCommand(String targetIp, String url) {
        sendUdpCommand(targetIp, "{\"cmd\":\"ota\",\"url\":\"" + url + "\"}");
    }

    public static void sendWifiConfigCommand(String targetIp, String ssid, String password, String serverIp, String deviceName) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("cmd", "wifi_set");
            obj.put("ssid", ssid);
            obj.put("password", password);
            if (serverIp != null && !serverIp.isEmpty()) obj.put("server_ip", serverIp);
            if (deviceName != null && !deviceName.isEmpty()) obj.put("device", deviceName);
            sendUdpCommand(targetIp, obj.toString());
        } catch (Exception ignored) {}
    }

    public static String getLocalIpAddress() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                if (intf.isLoopback() || !intf.isUp()) continue;
                List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                for (InetAddress addr : addrs) {
                    if (!addr.isLoopbackAddress() && addr.getAddress().length == 4) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }

    public synchronized void start() {
        if (isRunning) return;
        isRunning = true;
        String ip = getLocalIpAddress();

        new Thread(this::runStateReceiver, "HS-StateUDP").start();
        new Thread(this::runPingEcho, "HS-PingEcho").start();
        new Thread(this::runHttpServer, "HS-HttpServer").start();
        new Thread(this::runWatchdog, "HS-Watchdog").start();

        handler.post(() -> listener.onServerStarted(ip));
    }

    public synchronized void stop() {
        if (!isRunning) return;
        isRunning = false;

        try { if (stateSocket != null) stateSocket.close(); } catch (Exception ignored) {}
        try { if (pingSocket != null) pingSocket.close(); } catch (Exception ignored) {}
        try { if (httpSocket != null) httpSocket.close(); } catch (Exception ignored) {}

        nodes.clear();
        handler.post(listener::onServerStopped);
    }

    private void runStateReceiver() {
        byte[] buf = new byte[2048];
        try {
            stateSocket = new DatagramSocket(PORT_STATE);
            while (isRunning) {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                stateSocket.receive(packet);
                String jsonStr = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                parseNodeState(jsonStr, packet.getAddress().getHostAddress());
            }
        } catch (Exception e) {
            if (isRunning) handler.post(() -> listener.onError("UDP State error: " + e.getMessage()));
        }
    }

    private void parseNodeState(String jsonStr, String senderIp) {
        try {
            JSONObject obj = new JSONObject(jsonStr);
            String devName = obj.optString("device", "ESP32");
            boolean present = obj.optBoolean("present", false);
            float conf = (float) obj.optDouble("confidence", 0.0);

            float motion = 0.0f;
            int rssi = 0;
            int pps = 0;

            if (obj.has("csi")) {
                JSONObject csi = obj.getJSONObject("csi");
                motion = (float) csi.optDouble("motion", 0.0);
                rssi = csi.optInt("rssi", 0);
                pps = csi.optInt("pps", 0);
            }

            NodeInfo info = nodes.computeIfAbsent(devName, k -> new NodeInfo());
            info.name = devName;
            info.ip = senderIp;
            info.present = present;
            info.confidence = conf;
            info.motion = motion;
            info.rssi = rssi;
            info.pps = pps;
            info.lastSeenMs = System.currentTimeMillis();

            evaluateRoomState();
        } catch (Exception ignored) {}
    }

    private void evaluateRoomState() {
        long now = System.currentTimeMillis();
        boolean anyPresent = false;
        float maxMotion = 0.0f;
        int activeCount = 0;

        for (NodeInfo n : nodes.values()) {
            if (now - n.lastSeenMs < 5000) {
                activeCount++;
                if (n.motion > maxMotion) maxMotion = n.motion;
                if (n.present) anyPresent = true;
            }
        }

        if (anyPresent) {
            lastPresenceTimeMs = now;
        }

        // Dwell time 5 seconds after quiet
        boolean roomPresent = (lastPresenceTimeMs > 0) && (now - lastPresenceTimeMs < 5000);
        float roomConfidence = roomPresent ? 0.60f : 0.0f;

        lastRoomPresent = roomPresent;
        lastRoomConfidence = roomConfidence;
        lastMaxMotion = maxMotion;

        final float finalMaxMotion = maxMotion;
        final int finalActiveCount = activeCount;
        List<NodeInfo> list = Collections.list(Collections.enumeration(nodes.values()));

        handler.post(() -> listener.onStateUpdated(roomPresent, roomConfidence, finalMaxMotion, finalActiveCount, list));
    }

    private void runPingEcho() {
        byte[] buf = new byte[256];
        try {
            pingSocket = new DatagramSocket(PORT_PING);
            while (isRunning) {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                pingSocket.receive(packet);
                // Echo the ping straight back to the sender
                pingSocket.send(packet);
                echoPingCount++;
                if (echoPingCount % 10 == 0) {
                    final int count = echoPingCount;
                    handler.post(() -> listener.onEchoPingReceived(count));
                }
            }
        } catch (Exception e) {
            if (isRunning) handler.post(() -> listener.onError("Ping Echo error: " + e.getMessage()));
        }
    }

    private void runWatchdog() {
        while (isRunning) {
            try {
                Thread.sleep(500);
                evaluateRoomState();
            } catch (Exception ignored) {}
        }
    }

    private void runHttpServer() {
        try {
            httpSocket = new ServerSocket(PORT_HTTP);
            while (isRunning) {
                Socket sock = httpSocket.accept();
                handleHttpRequest(sock);
            }
        } catch (Exception ignored) {}
    }

    private void handleHttpRequest(Socket sock) {
        new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(sock.getInputStream()));
                 OutputStream out = sock.getOutputStream()) {

                String line = reader.readLine();
                if (line == null) return;
                String[] parts = line.split(" ");
                String path = parts.length > 1 ? parts[1] : "/";

                int contentLength = 0;
                String headerLine;
                while ((headerLine = reader.readLine()) != null && !headerLine.isEmpty()) {
                    if (headerLine.toLowerCase().startsWith("content-length:")) {
                        try {
                            contentLength = Integer.parseInt(headerLine.substring(15).trim());
                        } catch (Exception ignored) {}
                    }
                }
                String body = "";
                if (contentLength > 0) {
                    char[] bodyChars = new char[contentLength];
                    int readLen = reader.read(bodyChars, 0, contentLength);
                    body = new String(bodyChars, 0, readLen);
                }

                if (path.startsWith("/api/health")) {
                    String json = "{\"ok\":true,\"mobile_server\":true,\"ip\":\"" + getLocalIpAddress() + "\"}";
                    sendHttpResponse(out, "application/json", json);
                } else if (path.startsWith("/api/device/blink")) {
                    try {
                        JSONObject b = new JSONObject(body.isEmpty() ? "{}" : body);
                        String ip = b.optString("ip", "");
                        int duration = b.optInt("duration", 20);
                        if (!ip.isEmpty()) {
                            sendBlinkCommand(ip, duration);
                        }
                    } catch (Exception ignored) {}
                    sendHttpResponse(out, "application/json", "{\"ok\":true}");
                } else if (path.startsWith("/api/device/ota")) {
                    try {
                        JSONObject b = new JSONObject(body.isEmpty() ? "{}" : body);
                        String ip = b.optString("ip", "");
                        String url = b.optString("url", "http://" + getLocalIpAddress() + ":8000/firmware_bins/homesense-node.bin");
                        if (!ip.isEmpty()) {
                            sendOtaCommand(ip, url);
                        }
                    } catch (Exception ignored) {}
                    sendHttpResponse(out, "application/json", "{\"ok\":true}");
                } else if (path.startsWith("/api/state")) {
                    JSONObject root = new JSONObject();
                    root.put("type", "state");
                    root.put("online", isRunning);
                    root.put("present", lastRoomPresent);
                    root.put("confidence", lastRoomConfidence);
                    root.put("motion", lastMaxMotion);
                    root.put("device", "HomeSense Mobile (" + nodes.size() + " nodes)");
                    root.put("connected_count", nodes.size());
                    JSONArray arr = new JSONArray();
                    for (NodeInfo n : nodes.values()) {
                        JSONObject no = new JSONObject();
                        no.put("device", n.name);
                        no.put("ip", n.ip);
                        no.put("present", n.present);
                        no.put("confidence", n.confidence);
                        JSONObject csi = new JSONObject();
                        csi.put("motion", n.motion);
                        csi.put("pps", n.pps);
                        csi.put("rssi", n.rssi);
                        no.put("csi", csi);
                        arr.put(no);
                    }
                    root.put("nodes", arr);
                    sendHttpResponse(out, "application/json", root.toString());
                } else {
                    String html = getEmbeddedHtml();
                    sendHttpResponse(out, "text/html; charset=utf-8", html);
                }
            } catch (Exception ignored) {}
        }).start();
    }

    private void sendHttpResponse(OutputStream out, String contentType, String content) throws Exception {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        String header = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: " + contentType + "\r\n" +
                "Content-Length: " + bytes.length + "\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.flush();
    }

    private String getEmbeddedHtml() {
        return "<!DOCTYPE html><html lang='vi'><head><meta charset='utf-8'>" +
                "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
                "<title>HomeSense Mobile Dashboard</title>" +
                "<style>" +
                "* { box-sizing: border-box; margin: 0; padding: 0; }" +
                "body { background: #0b1120; color: #f8fafc; font-family: -apple-system, sans-serif; padding: 16px; }" +
                ".header { display: flex; justify-content: space-between; align-items: center; padding-bottom: 12px; border-bottom: 1px solid #1e293b; margin-bottom: 12px; }" +
                ".logo { font-size: 16px; font-weight: bold; color: #38bdf8; }" +
                ".pill { padding: 4px 10px; border-radius: 12px; font-size: 11px; font-weight: bold; background: #1e293b; color: #10b981; }" +
                ".nav-row { display: flex; gap: 8px; margin-bottom: 12px; }" +
                ".nav-btn { flex: 1; padding: 8px; background: #1e293b; color: #94a3b8; border: 1px solid #334155; border-radius: 8px; font-weight: bold; font-size: 12px; text-align: center; text-decoration: none; }" +
                ".nav-btn.active { background: #0284c7; color: #fff; border-color: #38bdf8; }" +
                ".hero { background: #1e293b; border-radius: 12px; padding: 16px; text-align: center; margin-bottom: 12px; border: 1px solid #334155; }" +
                ".status { font-size: 22px; font-weight: bold; margin-bottom: 6px; color: #94a3b8; }" +
                ".status.present { color: #34d399; }" +
                ".meter { background: #0f172a; height: 10px; border-radius: 5px; overflow: hidden; margin: 10px 0; }" +
                ".bar { background: #38bdf8; height: 100%; width: 0%; transition: width 0.3s; }" +
                ".card { background: #1e293b; border-radius: 12px; padding: 14px; margin-bottom: 10px; border: 1px solid #334155; }" +
                ".card-title { font-size: 14px; font-weight: bold; color: #38bdf8; margin-bottom: 6px; display: flex; justify-content: space-between; }" +
                ".meta { font-size: 12px; color: #94a3b8; line-height: 1.5; }" +
                ".btn { background: #0284c7; color: #fff; border: none; padding: 6px 12px; border-radius: 6px; font-size: 11px; font-weight: bold; cursor: pointer; margin-right: 6px; margin-top: 8px; }" +
                ".btn-amber { background: #d97706; }" +
                ".btn-emerald { background: #059669; }" +
                "</style></head><body>" +
                "<div class='header'><div class='logo'>📡 HomeSense Phone</div><div class='pill'>● LIVE SERVER</div></div>" +
                "<div class='nav-row'>" +
                "<a class='nav-btn active' href='http://127.0.0.1:8000/?token=homesense123'>📱 Phone Server</a>" +
                "<a class='nav-btn' href='http://192.168.1.3:8000/?token=homesense123'>🖥️ PC Server</a>" +
                "</div>" +
                "<div class='hero'>" +
                "<div class='status' id='room-status'>Đang tải...</div>" +
                "<div class='meter'><div class='bar' id='motion-bar'></div></div>" +
                "<div class='meta' id='motion-text'>Chuyển động CSI: 0.00 | ESP32: 0 online</div>" +
                "</div>" +
                "<div id='nodes-container'></div>" +
                "<script>" +
                "async function updateState() {" +
                "  try {" +
                "    const res = await fetch('/api/state');" +
                "    const data = await res.json();" +
                "    const st = document.getElementById('room-status');" +
                "    const bar = document.getElementById('motion-bar');" +
                "    const mtxt = document.getElementById('motion-text');" +
                "    if (data.present) {" +
                "      st.textContent = 'CÓ NGƯỜI (' + Math.round((data.confidence || 0.6) * 100) + '%)';" +
                "      st.className = 'status present';" +
                "    } else {" +
                "      st.textContent = 'PHÒNG TRỐNG (0%)';" +
                "      st.className = 'status';" +
                "    }" +
                "    const motion = data.motion || 0;" +
                "    bar.style.width = Math.min(100, (motion / 5.0) * 100) + '%';" +
                "    const count = data.connected_count || (data.nodes ? data.nodes.length : 0);" +
                "    mtxt.textContent = 'Chuyển động CSI: ' + motion.toFixed(2) + ' | ESP32: ' + count + ' online';" +
                "    const nc = document.getElementById('nodes-container');" +
                "    if (!data.nodes || data.nodes.length === 0) {" +
                "      nc.innerHTML = '<div class=\"card\"><div class=\"meta\">Chưa có ESP32 nào kết nối.</div></div>';" +
                "    } else {" +
                "      nc.innerHTML = data.nodes.map(n => `" +
                "        <div class=\"card\">" +
                "          <div class=\"card-title\">" +
                "            <span>📡 ${n.device}</span>" +
                "            <span style=\"color:${n.present ? '#34d399' : '#94a3b8'}\">${n.present ? 'CÓ NGƯỜI' : 'Trống'}</span>" +
                "          </div>" +
                "          <div class=\"meta\">" +
                "            IP: <b>${n.ip}</b><br>" +
                "            Motion: <b>${n.csi ? n.csi.motion.toFixed(2) : '0.00'}</b> | RSSI: ${n.csi ? n.csi.rssi : 0} dBm | ${n.csi ? n.csi.pps : 0} pps" +
                "          </div>" +
                "          <div>" +
                "            <button class=\"btn btn-amber\" onclick=\"blinkNode('${n.ip}')\">💡 Nháy LED</button>" +
                "            <button class=\"btn btn-emerald\" onclick=\"otaNode('${n.ip}')\">🔄 OTA WiFi</button>" +
                "          </div>" +
                "        </div>" +
                "      `).join('');" +
                "    }" +
                "  } catch (e) {}" +
                "}" +
                "async function blinkNode(ip) {" +
                "  try {" +
                "    await fetch('/api/device/blink', {" +
                "      method: 'POST'," +
                "      headers: {'Content-Type': 'application/json'}," +
                "      body: JSON.stringify({ip: ip, duration: 20})" +
                "    });" +
                "    alert('Đã gửi lệnh nháy LED 20s tới ' + ip);" +
                "  } catch(e) { alert('Lỗi: ' + e); }" +
                "}" +
                "async function otaNode(ip) {" +
                "  if (!confirm('Nâng cấp OTA cho node ' + ip + '?')) return;" +
                "  try {" +
                "    await fetch('/api/device/ota', {" +
                "      method: 'POST'," +
                "      headers: {'Content-Type': 'application/json'}," +
                "      body: JSON.stringify({ip: ip})" +
                "    });" +
                "    alert('Đã gửi lệnh nạp OTA tới ' + ip);" +
                "  } catch(e) { alert('Lỗi: ' + e); }" +
                "}" +
                "setInterval(updateState, 1000);" +
                "updateState();" +
                "</script></body></html>";
    }
}
