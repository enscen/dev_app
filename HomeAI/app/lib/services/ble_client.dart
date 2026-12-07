import 'dart:async';
import 'dart:convert';

import 'package:flutter_blue_plus/flutter_blue_plus.dart';

import '../models/room_state.dart';

class BleClient {
  static final Guid serviceUuid = Guid('ABF0');
  static final Guid stateCharUuid = Guid('ABF1');

  BluetoothDevice? _device;
  BluetoothCharacteristic? _stateChar;
  final _stateController = StreamController<RoomState>.broadcast();
  final _disconnectController = StreamController<void>.broadcast();
  StreamSubscription? _valueSub;
  StreamSubscription? _connSub;
  Timer? _watchdog;
  DateTime _lastMsg = DateTime.now();

  Stream<RoomState> get states => _stateController.stream;
  Stream<void> get onDisconnect => _disconnectController.stream;

  Future<bool> connect(String namePrefix) async {
    try {
      if (!await FlutterBluePlus.isSupported) return false;

      await FlutterBluePlus.startScan(timeout: const Duration(seconds: 8));
      BluetoothDevice? target;
      final completer = Completer<BluetoothDevice?>();
      final sub = FlutterBluePlus.scanResults.listen((results) {
        for (final r in results) {
          final name = r.device.advName.isNotEmpty ? r.device.advName : r.device.platformName;
          if (name.startsWith(namePrefix)) {
            if (!completer.isCompleted) completer.complete(r.device);
            break;
          }
        }
      });
      target = await completer.future.timeout(
        const Duration(seconds: 9),
        onTimeout: () => null,
      );
      await sub.cancel();
      await FlutterBluePlus.stopScan();
      if (target == null) return false;

      await target.connect(timeout: const Duration(seconds: 12));
      _device = target;

      final services = await target.discoverServices();
      BluetoothCharacteristic? ch;
      for (final s in services) {
        if (s.uuid == serviceUuid) {
          for (final c in s.characteristics) {
            if (c.uuid == stateCharUuid) ch = c;
          }
        }
      }
      if (ch == null) {
        await target.disconnect();
        _device = null;
        return false;
      }
      _stateChar = ch;

      await ch.setNotifyValue(true);
      _valueSub = ch.onValueReceived.listen((data) {
        _lastMsg = DateTime.now();
        _emit(data);
      });

      final initial = await ch.read();
      if (initial.isNotEmpty) _emit(initial);

      _connSub = target.connectionState.listen((s) {
        if (s == BluetoothConnectionState.disconnected) {
          _cleanup();
          _disconnectController.add(null);
        }
      });
      _watchdog = Timer.periodic(const Duration(seconds: 15), (_) {
        if (DateTime.now().difference(_lastMsg) > const Duration(seconds: 45)) {
          disconnect();
        }
      });
      return true;
    } catch (_) {
      await disconnect();
      return false;
    }
  }

  void _emit(List<int> data) {
    try {
      final j = jsonDecode(utf8.decode(data)) as Map<String, dynamic>;
      _stateController.add(RoomState.fromJson(j));
    } catch (_) {}
  }

  void _cleanup() {
    _valueSub?.cancel();
    _valueSub = null;
    _connSub?.cancel();
    _connSub = null;
    _watchdog?.cancel();
    _watchdog = null;
    _stateChar = null;
  }

  Future<void> disconnect() async {
    _cleanup();
    try {
      await _device?.disconnect();
    } catch (_) {}
    _device = null;
  }
}
