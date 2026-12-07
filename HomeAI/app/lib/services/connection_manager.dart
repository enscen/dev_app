import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:web_socket_channel/web_socket_channel.dart';

import '../models/hs_event.dart';
import '../models/room_state.dart';
import 'api_client.dart';
import 'ble_client.dart';
import 'settings.dart';

enum ConnMode { connecting, lan, cloud, ble, offline }

class ConnectionManager extends ChangeNotifier {
  ConnectionManager(this.settings);

  final AppSettings settings;

  RoomState state = RoomState.empty;
  ConnMode mode = ConnMode.connecting;
  List<HsEvent> events = [];
  String lastError = '';

  WebSocketChannel? _channel;
  StreamSubscription? _sub;
  final BleClient _ble = BleClient();
  StreamSubscription? _bleStateSub;
  StreamSubscription? _bleDiscSub;
  bool _running = false;
  bool _disposed = false;
  int _gen = 0;

  String get modeText {
    switch (mode) {
      case ConnMode.lan:
        return 'LAN';
      case ConnMode.cloud:
        return 'Internet';
      case ConnMode.ble:
        return 'BLE offline';
      case ConnMode.offline:
        return 'Mất kết nối';
      case ConnMode.connecting:
        return 'Đang kết nối...';
    }
  }

  void start() {
    if (_running || _disposed) return;
    _running = true;
    _loop();
  }

  void restart() {
    _gen++;
    _teardown();
    _running = false;
    start();
  }

  Future<void> _loop() async {
    final gen = ++_gen;
    while (!_disposed && gen == _gen) {
      mode = ConnMode.connecting;
      notifyListeners();

      if (settings.lanWs.isNotEmpty && await _runWs(settings.lanWs, ConnMode.lan)) {
        if (gen != _gen) break;
        continue;
      }
      if (gen != _gen) break;

      if (settings.cloudWs.isNotEmpty && await _runWs(settings.cloudWs, ConnMode.cloud)) {
        if (gen != _gen) break;
        continue;
      }
      if (gen != _gen) break;

      if (await _runBle()) {
        if (gen != _gen) break;
        continue;
      }
      if (gen != _gen) break;

      mode = ConnMode.offline;
      notifyListeners();
      await Future.delayed(const Duration(seconds: 6));
    }
  }

  Future<bool> _runWs(String url, ConnMode m) async {
    WebSocketChannel? ch;
    final done = Completer<void>();
    bool connected = false;
    try {
      ch = WebSocketChannel.connect(
        Uri.parse('$url/ws?token=${Uri.encodeComponent(settings.token)}'),
      );
      await ch.ready.timeout(const Duration(seconds: 6));
      _channel = ch;
      connected = true;
      mode = m;
      lastError = '';
      notifyListeners();
      _sub = ch.stream.listen(
        _handleMessage,
        onDone: () {
          if (!done.isCompleted) done.complete();
        },
        onError: (Object e) {
          lastError = e.toString();
          if (!done.isCompleted) done.complete();
        },
      );
      await done.future;
    } catch (e) {
      lastError = e.toString();
    } finally {
      await _sub?.cancel();
      _sub = null;
      try {
        await ch?.sink.close();
      } catch (_) {}
      if (_channel == ch) _channel = null;
    }
    return connected;
  }

  Future<bool> _runBle() async {
    mode = ConnMode.connecting;
    notifyListeners();
    final ok = await _ble.connect(settings.blePrefix);
    if (!ok || _disposed) return false;

    mode = ConnMode.ble;
    notifyListeners();
    final done = Completer<void>();
    _bleStateSub = _ble.states.listen((s) {
      state = s;
      notifyListeners();
    });
    _bleDiscSub = _ble.onDisconnect.stream.listen((_) {
      if (!done.isCompleted) done.complete();
    });
    await done.future;
    await _bleStateSub?.cancel();
    await _bleDiscSub?.cancel();
    _bleStateSub = null;
    _bleDiscSub = null;
    return true;
  }

  void _handleMessage(dynamic raw) {
    try {
      final msg = jsonDecode(raw as String) as Map<String, dynamic>;
      switch (msg['type']) {
        case 'state':
          state = RoomState.fromJson(msg['data'] as Map<String, dynamic>);
          notifyListeners();
          break;
        case 'event':
          events.insert(0, HsEvent.fromJson(msg));
          if (events.length > 200) events.removeLast();
          notifyListeners();
          break;
        case 'history':
          events = (msg['events'] as List<dynamic>)
              .map((e) => HsEvent.fromJson(e as Map<String, dynamic>))
              .toList();
          notifyListeners();
          break;
      }
    } catch (_) {}
  }

  Future<void> refreshEvents() async {
    final base = (mode == ConnMode.cloud && settings.cloudUrl.isNotEmpty)
        ? settings.cloudUrl
        : settings.lanUrl;
    if (base.isEmpty) return;
    try {
      events = await ApiClient(base, settings.token).fetchEvents();
      notifyListeners();
    } catch (e) {
      lastError = e.toString();
      notifyListeners();
    }
  }

  Future<String> testConnection() async {
    try {
      final s = await ApiClient(settings.lanUrl, settings.token).fetchState();
      return 'OK - ESP32 ${s.online ? "trực tuyến" : "offline"}, phòng ${s.present ? "có người" : "trống"}';
    } catch (e) {
      return 'Lỗi: $e';
    }
  }

  void _teardown() {
    _sub?.cancel();
    _sub = null;
    try {
      _channel?.sink.close();
    } catch (_) {}
    _channel = null;
    _ble.disconnect();
    _bleStateSub?.cancel();
    _bleDiscSub?.cancel();
    _bleStateSub = null;
    _bleDiscSub = null;
  }

  @override
  void dispose() {
    _disposed = true;
    _gen++;
    _teardown();
    super.dispose();
  }
}
