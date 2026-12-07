import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../services/connection_manager.dart';

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({super.key});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  late TextEditingController _lan;
  late TextEditingController _cloud;
  late TextEditingController _token;
  late TextEditingController _ble;

  @override
  void initState() {
    super.initState();
    final s = context.read<ConnectionManager>().settings;
    _lan = TextEditingController(text: s.lanUrl);
    _cloud = TextEditingController(text: s.cloudUrl);
    _token = TextEditingController(text: s.token);
    _ble = TextEditingController(text: s.blePrefix);
  }

  @override
  void dispose() {
    _lan.dispose();
    _cloud.dispose();
    _token.dispose();
    _ble.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final cm = context.read<ConnectionManager>();
    final s = cm.settings;
    s.lanUrl = _lan.text.trim();
    s.cloudUrl = _cloud.text.trim();
    s.token = _token.text.trim();
    s.blePrefix = _ble.text.trim();
    await s.save();
    cm.restart();
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Đã lưu, đang kết nối lại...')),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final cm = context.watch<ConnectionManager>();
    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        Card(
          child: ListTile(
            leading: const Icon(Icons.wifi),
            title: Text('Chế độ: ${cm.modeText}'),
            subtitle: cm.lastError.isNotEmpty ? Text(cm.lastError, maxLines: 2) : null,
          ),
        ),
        const SizedBox(height: 12),
        TextField(
          controller: _lan,
          decoration: const InputDecoration(
            labelText: 'Địa chỉ LAN (Raspberry Pi)',
            hintText: 'http://192.168.1.100:8000',
            border: OutlineInputBorder(),
          ),
        ),
        const SizedBox(height: 12),
        TextField(
          controller: _cloud,
          decoration: const InputDecoration(
            labelText: 'Địa chỉ Cloud (Cloudflare Tunnel, để trống nếu chưa có)',
            hintText: 'https://homesense.tenmien.com',
            border: OutlineInputBorder(),
          ),
        ),
        const SizedBox(height: 12),
        TextField(
          controller: _token,
          decoration: const InputDecoration(
            labelText: 'Token (HS_TOKEN trong server/.env)',
            border: OutlineInputBorder(),
          ),
        ),
        const SizedBox(height: 12),
        TextField(
          controller: _ble,
          decoration: const InputDecoration(
            labelText: 'Tiền tố tên BLE',
            border: OutlineInputBorder(),
          ),
        ),
        const SizedBox(height: 16),
        FilledButton.icon(
          onPressed: _save,
          icon: const Icon(Icons.save),
          label: const Text('Lưu & kết nối lại'),
        ),
        const SizedBox(height: 10),
        OutlinedButton.icon(
          onPressed: () async {
            final msg = await cm.testConnection();
            if (mounted) {
              ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
            }
          },
          icon: const Icon(Icons.network_check),
          label: const Text('Kiểm tra kết nối LAN'),
        ),
        const SizedBox(height: 24),
        const Text(
          'Thứ tự kết nối tự động: LAN → Cloud → BLE. Khi mất mạng hoàn toàn, '
          'đến gần ESP32 để app đọc trạng thái qua Bluetooth.',
          style: TextStyle(color: Colors.grey, fontSize: 12),
        ),
      ],
    );
  }
}
