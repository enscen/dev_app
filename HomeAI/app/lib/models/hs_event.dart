class HsEvent {
  final int id;
  final DateTime ts;
  final String kind;
  final String? person;
  final String? detail;

  const HsEvent({
    required this.id,
    required this.ts,
    required this.kind,
    this.person,
    this.detail,
  });

  factory HsEvent.fromJson(Map<String, dynamic> j) {
    return HsEvent(
      id: (j['id'] as num?)?.toInt() ?? 0,
      ts: DateTime.fromMillisecondsSinceEpoch(((j['ts'] as num?)?.toDouble() ?? 0) * 1000 ~/ 1),
      kind: j['kind'] as String? ?? 'unknown',
      person: j['person'] as String?,
      detail: j['detail'] as String?,
    );
  }

  String get label {
    switch (kind) {
      case 'enter':
        return 'Vào phòng';
      case 'exit':
        return 'Ra khỏi phòng';
      case 'face':
        return person != null ? 'Nhận diện: $person' : 'Nhận diện khuôn mặt';
      default:
        return kind;
    }
  }
}
