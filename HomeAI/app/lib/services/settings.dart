import 'package:shared_preferences/shared_preferences.dart';

class AppSettings {
  String lanUrl;
  String cloudUrl;
  String token;
  String blePrefix;

  AppSettings({
    this.lanUrl = 'http://192.168.1.100:8000',
    this.cloudUrl = '',
    this.token = '',
    this.blePrefix = 'HomeSense',
  });

  static Future<AppSettings> load() async {
    final p = await SharedPreferences.getInstance();
    return AppSettings(
      lanUrl: p.getString('lanUrl') ?? 'http://192.168.1.100:8000',
      cloudUrl: p.getString('cloudUrl') ?? '',
      token: p.getString('token') ?? '',
      blePrefix: p.getString('blePrefix') ?? 'HomeSense',
    );
  }

  Future<void> save() async {
    final p = await SharedPreferences.getInstance();
    await p.setString('lanUrl', lanUrl);
    await p.setString('cloudUrl', cloudUrl);
    await p.setString('token', token);
    await p.setString('blePrefix', blePrefix);
  }

  String get lanWs => _toWs(lanUrl);
  String get cloudWs => _toWs(cloudUrl);

  static String _toWs(String url) {
    if (url.isEmpty) return '';
    var u = url.trim().replaceAll(RegExp(r'/+$'), '');
    if (u.startsWith('https://')) u = 'wss://${u.substring(8)}';
    if (u.startsWith('http://')) u = 'ws://${u.substring(7)}';
    return u;
  }
}
