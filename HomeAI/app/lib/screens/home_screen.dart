import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../services/connection_manager.dart';

String fmtTime(DateTime t) {
  String p(int n) => n.toString().padLeft(2, '0');
  return '${p(t.day)}/${p(t.month)} ${p(t.hour)}:${p(t.minute)}:${p(t.second)}';
}

class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final cm = context.watch<ConnectionManager>();
    final s = cm.state;

    final Color color;
    final String title;
    if (!s.online && cm.mode != ConnMode.ble) {
      color = Colors.orange;
      title = 'THIẾT BỊ OFFLINE';
    } else if (s.present) {
      color = const Color(0xFF34D399);
      title = 'CÓ NGƯỜI TRONG PHÒNG';
    } else {
      color = Colors.blueGrey;
      title = 'PHÒNG TRỐNG';
    }

    return RefreshIndicator(
      onRefresh: cm.refreshEvents,
      child: ListView(
        padding: const EdgeInsets.all(14),
        children: [
          Card(
            color: color.withValues(alpha: 0.14),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(16),
              side: BorderSide(color: color.withValues(alpha: 0.6)),
            ),
            child: Padding(
              padding: const EdgeInsets.all(22),
              child: Column(
                children: [
                  Text(title,
                      textAlign: TextAlign.center,
                      style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800, color: color)),
                  const SizedBox(height: 10),
                  Text(
                    s.present
                        ? (s.person != null
                            ? 'Người trong phòng: ${s.person} (${(s.personConf * 100).round()}%)'
                            : 'Chưa nhận diện được ai')
                        : (cm.mode == ConnMode.ble ? 'Chế độ BLE - dữ liệu từ thiết bị' : ''),
                    textAlign: TextAlign.center,
                    style: const TextStyle(fontSize: 15),
                  ),
                  const SizedBox(height: 14),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(8),
                    child: LinearProgressIndicator(
                      value: s.confidence.clamp(0.0, 1.0),
                      minHeight: 8,
                      backgroundColor: Colors.white10,
                      valueColor: AlwaysStoppedAnimation(color),
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text('Độ tin cậy ${(s.confidence * 100).round()}%',
                      style: const TextStyle(fontSize: 12, color: Colors.grey)),
                ],
              ),
            ),
          ),
          const SizedBox(height: 4),
          Row(
            children: [
              Expanded(
                child: _MetricCard(
                  title: 'Radar 24GHz',
                  value: s.radarOk ? s.radarStateText : 'Không có tín hiệu',
                  rows: [
                    ('Di chuyển', s.radarOk ? '${s.radarMovCm.round()} cm' : '-'),
                    ('Đứng yên', s.radarOk ? '${s.radarStatCm.round()} cm' : '-'),
                  ],
                ),
              ),
              Expanded(
                child: _MetricCard(
                  title: 'WiFi CSI',
                  value: s.csiPresent ? 'Có chuyển động' : 'Im lặng',
                  rows: [
                    ('Chuyển động', s.csiMotion.toStringAsFixed(1)),
                    ('RSSI', '${s.csiRssi.round()} dBm'),
                    ('Mẫu/giây', '${s.csiPps.round()}'),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          _MetricCard(
            title: 'Thiết bị',
            value: cm.modeText,
            rows: [
              ('ESP32', s.online ? 'Trực tuyến' : 'Mất kết nối'),
              ('IP WiFi', s.wifiIp ?? '-'),
              ('Khuôn mặt gần nhất', s.lastFacePerson ?? '-'),
            ],
          ),
          const SizedBox(height: 8),
          Card(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Padding(
                  padding: EdgeInsets.fromLTRB(16, 14, 16, 6),
                  child: Text('Sự kiện gần đây',
                      style: TextStyle(fontWeight: FontWeight.w700, fontSize: 14)),
                ),
                if (cm.events.isEmpty)
                  const Padding(
                    padding: EdgeInsets.all(16),
                    child: Text('Chưa có sự kiện', style: TextStyle(color: Colors.grey)),
                  )
                else
                  ...cm.events.take(5).map(
                        (e) => ListTile(
                          dense: true,
                          leading: Icon(
                            e.kind == 'enter'
                                ? Icons.login
                                : e.kind == 'exit'
                                    ? Icons.logout
                                    : Icons.face,
                            size: 20,
                            color: e.kind == 'enter'
                                ? const Color(0xFF34D399)
                                : e.kind == 'face'
                                    ? Colors.blueAccent
                                    : Colors.grey,
                          ),
                          title: Text(e.label, style: const TextStyle(fontSize: 14)),
                          trailing: Text(fmtTime(e.ts),
                              style: const TextStyle(fontSize: 12, color: Colors.grey)),
                        ),
                      ),
              ],
            ),
          ),
          const SizedBox(height: 80),
        ],
      ),
    );
  }
}

class _MetricCard extends StatelessWidget {
  const _MetricCard({required this.title, required this.value, required this.rows});

  final String title;
  final String value;
  final List<(String, String)> rows;

  @override
  Widget build(BuildContext context) {
    return Card(
      margin: const EdgeInsets.symmetric(horizontal: 4),
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(title.toUpperCase(),
                style: const TextStyle(fontSize: 11, color: Colors.grey, letterSpacing: 1)),
            const SizedBox(height: 8),
            Text(value, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
            const SizedBox(height: 8),
            for (final r in rows)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 2),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text(r.$1, style: const TextStyle(fontSize: 13, color: Colors.grey)),
                    Text(r.$2, style: const TextStyle(fontSize: 13)),
                  ],
                ),
              ),
          ],
        ),
      ),
    );
  }
}
