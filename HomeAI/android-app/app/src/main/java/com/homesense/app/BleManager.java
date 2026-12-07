package com.homesense.app;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@SuppressLint("MissingPermission")
public class BleManager {
    public static final UUID SERVICE_UUID = UUID.fromString("0000abf0-0000-1000-8000-00805f9b34fb");
    public static final UUID CHAR_CONFIG_UUID = UUID.fromString("0000abf3-0000-1000-8000-00805f9b34fb");

    public interface BleListener {
        void onDeviceFound(BluetoothDevice device, int rssi);
        void onConnected(BluetoothDevice device);
        void onDisconnected();
        void onConfigSent(boolean success, String message);
        void onLog(String message);
    }

    private final Context context;
    private final BleListener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private boolean isScanning = false;

    public BleManager(Context context, BleListener listener) {
        this.context = context;
        this.listener = listener;
        this.adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null) {
            this.scanner = adapter.getBluetoothLeScanner();
        }
    }

    public boolean isBluetoothAvailable() {
        return adapter != null && adapter.isEnabled();
    }

    public void startScan() {
        if (scanner == null && adapter != null) {
            scanner = adapter.getBluetoothLeScanner();
        }
        if (scanner == null || isScanning) return;
        isScanning = true;
        listener.onLog("Đang quét thiết bị BLE...");
        scanner.startScan(scanCallback);
        handler.postDelayed(this::stopScan, 10000);
    }

    public void stopScan() {
        if (scanner != null && isScanning) {
            isScanning = false;
            try {
                scanner.stopScan(scanCallback);
                listener.onLog("Đã dừng quét BLE.");
            } catch (Exception ignored) {}
        }
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice device = result.getDevice();
            String name = device.getName();
            if (name != null && name.toLowerCase().contains("homesense")) {
                handler.post(() -> listener.onDeviceFound(device, result.getRssi()));
            }
        }
    };

    public void connect(BluetoothDevice device) {
        stopScan();
        disconnect();
        listener.onLog("Đang kết nối tới " + device.getName() + "...");
        gatt = device.connectGatt(context, false, gattCallback);
    }

    public void disconnect() {
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (Exception ignored) {}
            gatt = null;
        }
    }

    public void sendConfig(String ssid, String pass, String srvIp, String devName) {
        if (gatt == null) {
            listener.onConfigSent(false, "Chưa kết nối BLE tới board ESP32");
            return;
        }
        BluetoothGattService service = gatt.getService(SERVICE_UUID);
        if (service == null) {
            listener.onConfigSent(false, "Không tìm thấy Service HomeSense (0xABF0)");
            return;
        }
        BluetoothGattCharacteristic ch = service.getCharacteristic(CHAR_CONFIG_UUID);
        if (ch == null) {
            listener.onConfigSent(false, "Không tìm thấy Characteristic Config (0xABF3)");
            return;
        }

        try {
            JSONObject obj = new JSONObject();
            obj.put("ssid", ssid);
            obj.put("password", pass);
            obj.put("pass", pass);
            obj.put("server_ip", srvIp);
            obj.put("srv", srvIp);
            if (devName != null && !devName.trim().isEmpty()) {
                obj.put("device", devName.trim());
            }
            byte[] bytes = obj.toString().getBytes(StandardCharsets.UTF_8);

            ch.setValue(bytes);
            ch.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            boolean ok = gatt.writeCharacteristic(ch);
            if (ok) {
                listener.onLog("Đang ghi cấu hình vào ESP32...");
            } else {
                listener.onConfigSent(false, "Lỗi ghi Characteristic BLE");
            }
        } catch (Exception e) {
            listener.onConfigSent(false, "Lỗi tạo gói tin: " + e.getMessage());
        }
    }

    public void sendConfig(String ssid, String pass, String srvIp) {
        sendConfig(ssid, pass, srvIp, null);
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                handler.post(() -> {
                    listener.onLog("Đã kết nối! Đang đọc thông tin dịch vụ...");
                    listener.onConnected(g.getDevice());
                });
                g.discoverServices();
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                handler.post(() -> {
                    listener.onLog("Đã ngắt kết nối BLE");
                    listener.onDisconnected();
                });
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                handler.post(() -> listener.onLog("Sẵn sàng nạp cấu hình!"));
            } else {
                handler.post(() -> listener.onLog("Lỗi tìm dịch vụ BLE: " + status));
            }
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic characteristic, int status) {
            if (characteristic.getUuid().equals(CHAR_CONFIG_UUID)) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    handler.post(() -> listener.onConfigSent(true, "Nạp cấu hình thành công! ESP32 đang kết nối WiFi..."));
                } else {
                    handler.post(() -> listener.onConfigSent(false, "ESP32 từ chối gói tin (mã lỗi " + status + ")"));
                }
            }
        }
    };
}
