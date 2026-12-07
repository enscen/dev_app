class RoomState {
  final bool online;
  final bool present;
  final double confidence;
  final String? person;
  final double personConf;
  final String? device;
  final double radarState;
  final bool radarOk;
  final double radarMovCm;
  final double radarStatCm;
  final double radarDetCm;
  final double csiMotion;
  final bool csiPresent;
  final double csiRssi;
  final double csiPps;
  final String? wifiIp;
  final DateTime? lastFaceAt;
  final String? lastFacePerson;

  const RoomState({
    this.online = false,
    this.present = false,
    this.confidence = 0,
    this.person,
    this.personConf = 0,
    this.device,
    this.radarState = 0,
    this.radarOk = false,
    this.radarMovCm = 0,
    this.radarStatCm = 0,
    this.radarDetCm = 0,
    this.csiMotion = 0,
    this.csiPresent = false,
    this.csiRssi = 0,
    this.csiPps = 0,
    this.wifiIp,
    this.lastFaceAt,
    this.lastFacePerson,
  });

  static const empty = RoomState();

  static double _d(dynamic v) => (v is num) ? v.toDouble() : 0;

  factory RoomState.fromJson(Map<String, dynamic> j) {
    final radar = j['radar'] as Map<String, dynamic>? ?? {};
    final csi = j['csi'] as Map<String, dynamic>? ?? {};
    final wifi = j['wifi'] as Map<String, dynamic>? ?? {};
    final face = j['last_face'] as Map<String, dynamic>?;
    return RoomState(
      online: j['online'] == true,
      present: j['present'] == true,
      confidence: _d(j['confidence']),
      person: j['person'] as String?,
      personConf: _d(j['person_conf']),
      device: j['device'] as String?,
      radarState: _d(radar['state']),
      radarOk: radar['ok'] == true,
      radarMovCm: _d(radar['mov_cm']),
      radarStatCm: _d(radar['stat_cm']),
      radarDetCm: _d(radar['det_cm']),
      csiMotion: _d(csi['motion']),
      csiPresent: csi['present'] == true,
      csiRssi: _d(csi['rssi']),
      csiPps: _d(csi['pps']),
      wifiIp: wifi['ip'] as String?,
      lastFaceAt: face != null ? DateTime.fromMillisecondsSinceEpoch((_d(face['ts']) * 1000).toInt()) : null,
      lastFacePerson: face?['person'] as String?,
    );
  }

  String get radarStateText {
    switch (radarState.toInt()) {
      case 1:
        return 'Đang di chuyển';
      case 2:
        return 'Đứng yên';
      case 3:
        return 'Di chuyển + đứng yên';
      default:
        return 'Không phát hiện';
    }
  }
}
