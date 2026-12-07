package com.homesense.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothDevice;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements MobileServer.ServerListener, BleManager.BleListener {

    private static final int REQ_PERMISSIONS = 1001;

    // UI Top & Tabs
    private TextView tvTopIp;
    private Button btnTabServer, btnTabBle, btnTabWeb;
    private ScrollView layoutServerTab, layoutBleTab;
    private LinearLayout layoutWebTab;

    // Server Tab UI
    private TextView tvServerDesc, tvRoomPresence, tvMotionValue, tvEchoPings, tvNodeHeader, tvNodeDetails;
    private Button btnToggleServer, btnOtaAll;
    private ProgressBar pbMotion;
    private LinearLayout containerNodeCards;

    // BLE Tab UI
    private Button btnScanBle, btnUsePhoneIp, btnSendBleConfig, btnSendWifiConfig;
    private LinearLayout containerBleDevices;
    private TextView tvBleTarget, tvBleLog;
    private EditText etDeviceName, etWifiSsid, etWifiPass, etServerIp;

    // Web Tab UI
    private EditText etWebUrl;
    private Button btnLoadWeb, btnQuickPc, btnQuickPhone;
    private WebView webViewDashboard;

    // Controllers
    private MobileServer mobileServer;
    private BleManager bleManager;
    private BluetoothDevice selectedBleDevice;
    private final List<BluetoothDevice> discoveredDevices = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        setupTabs();
        setupServerControls();
        setupBleControls();
        setupWebControls();

        requestRequiredPermissions();

        mobileServer = new MobileServer(this);
        bleManager = new BleManager(this, this);

        updateIpHeader();
    }

    private void bindViews() {
        tvTopIp = findViewById(R.id.tvTopIp);
        btnTabServer = findViewById(R.id.btnTabServer);
        btnTabBle = findViewById(R.id.btnTabBle);
        btnTabWeb = findViewById(R.id.btnTabWeb);

        layoutServerTab = findViewById(R.id.layoutServerTab);
        layoutBleTab = findViewById(R.id.layoutBleTab);
        layoutWebTab = findViewById(R.id.layoutWebTab);

        tvServerDesc = findViewById(R.id.tvServerDesc);
        tvRoomPresence = findViewById(R.id.tvRoomPresence);
        tvMotionValue = findViewById(R.id.tvMotionValue);
        tvEchoPings = findViewById(R.id.tvEchoPings);
        tvNodeHeader = findViewById(R.id.tvNodeHeader);
        tvNodeDetails = findViewById(R.id.tvNodeDetails);
        containerNodeCards = findViewById(R.id.containerNodeCards);
        btnToggleServer = findViewById(R.id.btnToggleServer);
        btnOtaAll = findViewById(R.id.btnOtaAll);
        pbMotion = findViewById(R.id.pbMotion);

        btnScanBle = findViewById(R.id.btnScanBle);
        btnUsePhoneIp = findViewById(R.id.btnUsePhoneIp);
        btnSendBleConfig = findViewById(R.id.btnSendBleConfig);
        btnSendWifiConfig = findViewById(R.id.btnSendWifiConfig);
        containerBleDevices = findViewById(R.id.containerBleDevices);
        tvBleTarget = findViewById(R.id.tvBleTarget);
        tvBleLog = findViewById(R.id.tvBleLog);
        etDeviceName = findViewById(R.id.etDeviceName);
        etWifiSsid = findViewById(R.id.etWifiSsid);
        etWifiPass = findViewById(R.id.etWifiPass);
        etServerIp = findViewById(R.id.etServerIp);

        etWebUrl = findViewById(R.id.etWebUrl);
        btnLoadWeb = findViewById(R.id.btnLoadWeb);
        btnQuickPc = findViewById(R.id.btnQuickPc);
        btnQuickPhone = findViewById(R.id.btnQuickPhone);
        webViewDashboard = findViewById(R.id.webViewDashboard);
    }

    private void updateIpHeader() {
        String ip = MobileServer.getLocalIpAddress();
        tvTopIp.setText("WiFi IP: " + ip);
    }

    private void setupTabs() {
        btnTabServer.setOnClickListener(v -> switchTab(0));
        btnTabBle.setOnClickListener(v -> switchTab(1));
        btnTabWeb.setOnClickListener(v -> switchTab(2));
        switchTab(0);
    }

    private void switchTab(int tabIndex) {
        layoutServerTab.setVisibility(tabIndex == 0 ? View.VISIBLE : View.GONE);
        layoutBleTab.setVisibility(tabIndex == 1 ? View.VISIBLE : View.GONE);
        layoutWebTab.setVisibility(tabIndex == 2 ? View.VISIBLE : View.GONE);

        btnTabServer.setTextColor(tabIndex == 0 ? Color.WHITE : Color.parseColor("#94a3b8"));
        btnTabBle.setTextColor(tabIndex == 1 ? Color.WHITE : Color.parseColor("#94a3b8"));
        btnTabWeb.setTextColor(tabIndex == 2 ? Color.WHITE : Color.parseColor("#94a3b8"));

        if (tabIndex == 2 && webViewDashboard.getUrl() == null) {
            String url = etWebUrl.getText().toString().trim();
            if (!url.isEmpty()) {
                webViewDashboard.loadUrl(url);
            }
        }
    }

    private void setupServerControls() {
        btnToggleServer.setOnClickListener(v -> {
            if (mobileServer.isRunning()) {
                mobileServer.stop();
            } else {
                mobileServer.start();
            }
        });

        btnOtaAll.setOnClickListener(v -> {
            String srv = etServerIp.getText().toString().trim();
            if (srv.isEmpty()) srv = MobileServer.getLocalIpAddress();
            String otaUrl = "http://" + srv + ":8000/firmware_bins/homesense-node.bin";
            MobileServer.sendOtaCommand("255.255.255.255", otaUrl);
            Toast.makeText(this, "Đã gửi lệnh OTA đồng loạt tới tất cả ESP32!", Toast.LENGTH_SHORT).show();
        });
    }

    private void setupBleControls() {
        btnScanBle.setOnClickListener(v -> {
            containerBleDevices.removeAllViews();
            discoveredDevices.clear();
            bleManager.startScan();
        });

        btnUsePhoneIp.setOnClickListener(v -> {
            String myIp = MobileServer.getLocalIpAddress();
            etServerIp.setText(myIp);
            Toast.makeText(this, "Đã lấy IP điện thoại: " + myIp, Toast.LENGTH_SHORT).show();
        });

        btnSendBleConfig.setOnClickListener(v -> {
            String ssid = etWifiSsid.getText().toString().trim();
            String pass = etWifiPass.getText().toString().trim();
            String srv = etServerIp.getText().toString().trim();
            String dev = etDeviceName.getText().toString().trim();
            if (ssid.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập WiFi SSID", Toast.LENGTH_SHORT).show();
                return;
            }
            bleManager.sendConfig(ssid, pass, srv, dev);
        });

        btnSendWifiConfig.setOnClickListener(v -> {
            String ssid = etWifiSsid.getText().toString().trim();
            String pass = etWifiPass.getText().toString().trim();
            String srv = etServerIp.getText().toString().trim();
            String dev = etDeviceName.getText().toString().trim();
            if (ssid.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập WiFi SSID", Toast.LENGTH_SHORT).show();
                return;
            }
            MobileServer.sendWifiConfigCommand("255.255.255.255", ssid, pass, srv, dev);
            Toast.makeText(this, "Đã gửi cấu hình WiFi qua UDP (Broadcast)!", Toast.LENGTH_SHORT).show();
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebControls() {
        WebSettings ws = webViewDashboard.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }

        webViewDashboard.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                view.loadUrl(url);
                return true;
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                Toast.makeText(MainActivity.this, "Không thể tải: " + description, Toast.LENGTH_SHORT).show();
            }
        });

        btnLoadWeb.setOnClickListener(v -> {
            String url = etWebUrl.getText().toString().trim();
            if (!url.isEmpty()) {
                webViewDashboard.loadUrl(url);
            }
        });

        btnQuickPc.setOnClickListener(v -> {
            String url = "http://192.168.1.3:8000/?token=homesense123";
            etWebUrl.setText(url);
            webViewDashboard.loadUrl(url);
        });

        btnQuickPhone.setOnClickListener(v -> {
            if (!mobileServer.isRunning()) {
                mobileServer.start();
            }
            String url = "http://127.0.0.1:8000/?token=homesense123";
            etWebUrl.setText(url);
            webViewDashboard.loadUrl(url);
        });
    }

    private void requestRequiredPermissions() {
        List<String> perms = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN);
            perms.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        boolean need = false;
        for (String p : perms) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                need = true;
                break;
            }
        }
        if (need) {
            requestPermissions(perms.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    // --- MobileServer Callbacks ---

    @Override
    public void onServerStarted(String localIp) {
        btnToggleServer.setText("TẮT SERVER TRÊN ĐIỆN THOẠI");
        btnToggleServer.setBackgroundColor(Color.parseColor("#dc2626"));
        tvServerDesc.setText("Server đang chạy tại: " + localIp + " (UDP 5007/5008, HTTP 8000)");
        tvTopIp.setText("IP: " + localIp);
        Toast.makeText(this, "Máy chủ HomeSense đã khởi động!", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onServerStopped() {
        btnToggleServer.setText("BẬT SERVER TRÊN ĐIỆN THOẠI");
        btnToggleServer.setBackgroundColor(Color.parseColor("#0284c7"));
        tvServerDesc.setText("Server đã dừng. Bấm nút để bật máy chủ trên điện thoại.");
        tvRoomPresence.setText("PHÒNG TRỐNG (0%)");
        tvRoomPresence.setTextColor(Color.parseColor("#94a3b8"));
        tvRoomPresence.setBackgroundColor(Color.parseColor("#0f172a"));
        pbMotion.setProgress(0);
        tvMotionValue.setText("0.0");
        if (containerNodeCards != null) containerNodeCards.removeAllViews();
        tvNodeDetails.setVisibility(View.VISIBLE);
        tvNodeDetails.setText("Chưa có node ESP32 nào kết nối.");
    }

    @Override
    public void onStateUpdated(boolean roomPresent, float roomConfidence, float maxMotion, int nodeCount, List<MobileServer.NodeInfo> nodes) {
        if (roomPresent) {
            int pct = Math.round(roomConfidence * 100);
            tvRoomPresence.setText("CÓ NGƯỜI (" + pct + "%)");
            tvRoomPresence.setTextColor(Color.WHITE);
            tvRoomPresence.setBackgroundColor(Color.parseColor("#10b981"));
        } else {
            tvRoomPresence.setText("PHÒNG TRỐNG (0%)");
            tvRoomPresence.setTextColor(Color.parseColor("#94a3b8"));
            tvRoomPresence.setBackgroundColor(Color.parseColor("#0f172a"));
        }

        tvMotionValue.setText(String.format("%.2f", maxMotion));
        pbMotion.setProgress(Math.min(500, (int) (maxMotion * 100)));

        tvNodeHeader.setText("DANH SÁCH ESP32 (" + nodeCount + " online)");
        if (nodes.isEmpty()) {
            tvNodeDetails.setVisibility(View.VISIBLE);
            tvNodeDetails.setText("Chưa có ESP32 nào gửi dữ liệu.");
            if (containerNodeCards != null) containerNodeCards.removeAllViews();
        } else {
            tvNodeDetails.setVisibility(View.GONE);
            if (containerNodeCards != null) {
                containerNodeCards.removeAllViews();
                long now = System.currentTimeMillis();
                for (MobileServer.NodeInfo n : nodes) {
                    long agoSec = (now - n.lastSeenMs) / 1000;
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setBackgroundColor(Color.parseColor("#0f172a"));
                    card.setPadding(24, 20, 24, 20);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.setMargins(0, 0, 0, 16);
                    card.setLayoutParams(lp);

                    TextView title = new TextView(this);
                    title.setText("📡 " + n.name + " (" + n.ip + ")");
                    title.setTextColor(Color.parseColor("#38bdf8"));
                    title.setTextSize(14);
                    title.setTypeface(null, android.graphics.Typeface.BOLD);
                    card.addView(title);

                    TextView details = new TextView(this);
                    details.setText("Trạng thái: " + (n.present ? "CÓ NGƯỜI" : "Trống")
                            + " | Motion: " + String.format("%.2f", n.motion)
                            + " | RSSI: " + n.rssi + " dBm | " + n.pps + " pps | " + agoSec + "s trước");
                    details.setTextColor(Color.parseColor("#94a3b8"));
                    details.setTextSize(12);
                    details.setPadding(0, 6, 0, 12);
                    card.addView(details);

                    LinearLayout btnRow = new LinearLayout(this);
                    btnRow.setOrientation(LinearLayout.HORIZONTAL);

                    Button btnBlink = new Button(this);
                    btnBlink.setText("💡 Nháy LED 20s");
                    btnBlink.setTextSize(11);
                    btnBlink.setTextColor(Color.WHITE);
                    btnBlink.setBackgroundColor(Color.parseColor("#d97706"));
                    LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                    btnLp1.setMarginEnd(8);
                    btnBlink.setLayoutParams(btnLp1);
                    btnBlink.setOnClickListener(v -> {
                        MobileServer.sendBlinkCommand(n.ip, 20);
                        Toast.makeText(this, "Đã gửi lệnh nháy LED 20s tới " + n.name, Toast.LENGTH_SHORT).show();
                    });
                    btnRow.addView(btnBlink);

                    Button btnOta = new Button(this);
                    btnOta.setText("⚡ Cập nhật OTA");
                    btnOta.setTextSize(11);
                    btnOta.setTextColor(Color.WHITE);
                    btnOta.setBackgroundColor(Color.parseColor("#2563eb"));
                    LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                    btnLp2.setMarginEnd(8);
                    btnOta.setLayoutParams(btnLp2);
                    btnOta.setOnClickListener(v -> {
                        String srv = etServerIp.getText().toString().trim();
                        if (srv.isEmpty()) srv = MobileServer.getLocalIpAddress();
                        String otaUrl = "http://" + srv + ":8000/firmware_bins/homesense-node.bin";
                        MobileServer.sendOtaCommand(n.ip, otaUrl);
                        Toast.makeText(this, "Đã gửi lệnh OTA tới " + n.name, Toast.LENGTH_SHORT).show();
                    });
                    btnRow.addView(btnOta);

                    Button btnCfg = new Button(this);
                    btnCfg.setText("⚙️ Đổi WiFi");
                    btnCfg.setTextSize(11);
                    btnCfg.setTextColor(Color.WHITE);
                    btnCfg.setBackgroundColor(Color.parseColor("#475569"));
                    LinearLayout.LayoutParams btnLp3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                    btnCfg.setLayoutParams(btnLp3);
                    btnCfg.setOnClickListener(v -> {
                        etDeviceName.setText(n.name);
                        switchTab(1);
                        Toast.makeText(this, "Cấu hình WiFi cho " + n.name, Toast.LENGTH_SHORT).show();
                    });
                    btnRow.addView(btnCfg);

                    card.addView(btnRow);
                    containerNodeCards.addView(card);
                }
            }
        }
    }

    @Override
    public void onEchoPingReceived(int count) {
        tvEchoPings.setText("Gói CSI Ping phản hồi: " + count);
    }

    @Override
    public void onError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    // --- BleManager Callbacks ---

    @SuppressLint("MissingPermission")
    @Override
    public void onDeviceFound(BluetoothDevice device, int rssi) {
        for (BluetoothDevice d : discoveredDevices) {
            if (d.getAddress().equals(device.getAddress())) return;
        }
        discoveredDevices.add(device);

        Button btn = new Button(this);
        btn.setText("Kết nối " + device.getName() + " (" + rssi + " dBm)");
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.parseColor("#334155"));
        btn.setPadding(10, 10, 10, 10);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 8);
        btn.setLayoutParams(lp);

        btn.setOnClickListener(v -> {
            selectedBleDevice = device;
            tvBleTarget.setText("Thiết bị: " + device.getName() + " (" + device.getAddress() + ")");
            bleManager.connect(device);
        });

        containerBleDevices.addView(btn);
    }

    @SuppressLint("MissingPermission")
    @Override
    public void onConnected(BluetoothDevice device) {
        tvBleTarget.setText("Đã kết nối BLE tới: " + device.getName());
        tvBleTarget.setTextColor(Color.parseColor("#10b981"));
        Toast.makeText(this, "Đã kết nối Bluetooth!", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDisconnected() {
        tvBleTarget.setText("Đã ngắt kết nối BLE");
        tvBleTarget.setTextColor(Color.parseColor("#ef4444"));
    }

    @Override
    public void onConfigSent(boolean success, String message) {
        tvBleLog.setText(message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onLog(String message) {
        tvBleLog.setText(message);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mobileServer != null) mobileServer.stop();
        if (bleManager != null) bleManager.disconnect();
    }
}
