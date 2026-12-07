import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import 'screens/home_screen.dart';
import 'screens/people_screen.dart';
import 'screens/settings_screen.dart';
import 'screens/timeline_screen.dart';
import 'services/connection_manager.dart';
import 'services/settings.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final settings = await AppSettings.load();
  runApp(HomeSenseApp(settings: settings));
}

class HomeSenseApp extends StatelessWidget {
  const HomeSenseApp({super.key, required this.settings});

  final AppSettings settings;

  @override
  Widget build(BuildContext context) {
    return ChangeNotifierProvider(
      create: (_) => ConnectionManager(settings)..start(),
      child: MaterialApp(
        title: 'HomeSense',
        debugShowCheckedModeBanner: false,
        theme: ThemeData(
          useMaterial3: true,
          brightness: Brightness.dark,
          colorScheme: ColorScheme.fromSeed(
            seedColor: const Color(0xFF34D399),
            brightness: Brightness.dark,
          ),
        ),
        home: const _Shell(),
      ),
    );
  }
}

class _Shell extends StatefulWidget {
  const _Shell();

  @override
  State<_Shell> createState() => _ShellState();
}

class _ShellState extends State<_Shell> {
  int _index = 0;

  static const _titles = ['Trạng thái', 'Lịch sử', 'Mọi người', 'Cài đặt'];

  @override
  Widget build(BuildContext context) {
    final cm = context.watch<ConnectionManager>();
    final modeColor = switch (cm.mode) {
      ConnMode.lan => const Color(0xFF34D399),
      ConnMode.cloud => const Color(0xFF60A5FA),
      ConnMode.ble => const Color(0xFFFBBF24),
      ConnMode.offline => Colors.redAccent,
      ConnMode.connecting => Colors.grey,
    };

    return Scaffold(
      appBar: AppBar(
        title: Row(
          children: [
            Text(_titles[_index]),
            const SizedBox(width: 10),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
              decoration: BoxDecoration(
                color: modeColor.withValues(alpha: 0.18),
                borderRadius: BorderRadius.circular(999),
                border: Border.all(color: modeColor.withValues(alpha: 0.7)),
              ),
              child: Text(
                cm.modeText,
                style: TextStyle(fontSize: 12, color: modeColor, fontWeight: FontWeight.w700),
              ),
            ),
          ],
        ),
      ),
      body: IndexedStack(
        index: _index,
        children: const [
          HomeScreen(),
          TimelineScreen(),
          PeopleScreen(),
          SettingsScreen(),
        ],
      ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: const [
          NavigationDestination(icon: Icon(Icons.home_outlined), selectedIcon: Icon(Icons.home), label: 'Trạng thái'),
          NavigationDestination(icon: Icon(Icons.history_outlined), selectedIcon: Icon(Icons.history), label: 'Lịch sử'),
          NavigationDestination(icon: Icon(Icons.people_outline), selectedIcon: Icon(Icons.people), label: 'Mọi người'),
          NavigationDestination(icon: Icon(Icons.settings_outlined), selectedIcon: Icon(Icons.settings), label: 'Cài đặt'),
        ],
      ),
    );
  }
}
