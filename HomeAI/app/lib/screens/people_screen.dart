import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../services/connection_manager.dart';
import 'home_screen.dart' show fmtTime;

class PeopleScreen extends StatelessWidget {
  const PeopleScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final cm = context.watch<ConnectionManager>();
    final s = cm.state;

    final Map<String, ({int count, DateTime last, double conf})> stats = {};
    for (final e in cm.events.where((e) => e.kind == 'face' && e.person != null)) {
      final prev = stats[e.person!];
      final conf = double.tryParse(
            (e.detail ?? '').replaceAll(RegExp(r'[^0-9.]'), ''),
          ) ??
          0;
      stats[e.person!] = (
        count: (prev?.count ?? 0) + 1,
        last: prev == null || e.ts.isAfter(prev.last) ? e.ts : prev.last,
        conf: conf > (prev?.conf ?? 0) ? conf : (prev?.conf ?? 0),
      );
    }
    final sorted = stats.entries.toList()..sort((a, b) => b.value.last.compareTo(a.value.last));

    return ListView(
      padding: const EdgeInsets.all(14),
      children: [
        Card(
          child: Padding(
            padding: const EdgeInsets.all(18),
            child: Column(
              children: [
                const Text('Người trong phòng hiện tại',
                    style: TextStyle(color: Colors.grey, fontSize: 13)),
                const SizedBox(height: 8),
                Text(
                  s.present ? (s.person ?? 'Không rõ') : 'Không có ai',
                  style: TextStyle(
                    fontSize: 24,
                    fontWeight: FontWeight.w800,
                    color: s.present ? const Color(0xFF60A5FA) : Colors.blueGrey,
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 10),
        const Padding(
          padding: EdgeInsets.symmetric(horizontal: 4, vertical: 6),
          child: Text('Lịch sử nhận diện', style: TextStyle(fontWeight: FontWeight.w700)),
        ),
        if (sorted.isEmpty)
          const Padding(
            padding: EdgeInsets.all(20),
            child: Center(child: Text('Chưa nhận diện ai', style: TextStyle(color: Colors.grey))),
          )
        else
          ...sorted.map(
            (e) => Card(
              child: ListTile(
                leading: const CircleAvatar(child: Icon(Icons.person)),
                title: Text(e.key),
                subtitle: Text('Lần cuối: ${fmtTime(e.value.last)}'),
                trailing: Text('${e.value.count} lần',
                    style: const TextStyle(color: Colors.grey, fontSize: 12)),
              ),
            ),
          ),
        const SizedBox(height: 80),
      ],
    );
  }
}
