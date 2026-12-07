import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../services/connection_manager.dart';
import 'home_screen.dart' show fmtTime;

class TimelineScreen extends StatelessWidget {
  const TimelineScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final cm = context.watch<ConnectionManager>();
    return RefreshIndicator(
      onRefresh: cm.refreshEvents,
      child: cm.events.isEmpty
          ? ListView(
              children: const [
                Padding(
                  padding: EdgeInsets.all(40),
                  child: Center(
                    child: Text('Chưa có lịch sử', style: TextStyle(color: Colors.grey)),
                  ),
                ),
              ],
            )
          : ListView.separated(
              itemCount: cm.events.length,
              separatorBuilder: (_, __) => const Divider(height: 1),
              itemBuilder: (context, i) {
                final e = cm.events[i];
                final (icon, color) = switch (e.kind) {
                  'enter' => (Icons.login, const Color(0xFF34D399)),
                  'exit' => (Icons.logout, Colors.grey),
                  'face' => (Icons.face, Colors.blueAccent),
                  _ => (Icons.circle, Colors.grey),
                };
                return ListTile(
                  leading: Icon(icon, color: color),
                  title: Text(e.label),
                  subtitle: e.detail != null ? Text(e.detail!) : null,
                  trailing: Text(fmtTime(e.ts), style: const TextStyle(fontSize: 12, color: Colors.grey)),
                );
              },
            ),
    );
  }
}
