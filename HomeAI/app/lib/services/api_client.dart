import 'dart:convert';

import 'package:http/http.dart' as http;

import '../models/hs_event.dart';
import '../models/room_state.dart';

class ApiClient {
  final String baseUrl;
  final String token;

  ApiClient(this.baseUrl, this.token);

  Map<String, String> get _headers => {'X-Auth-Token': token};

  Future<RoomState> fetchState() async {
    final r = await http
        .get(Uri.parse('$baseUrl/api/state'), headers: _headers)
        .timeout(const Duration(seconds: 6));
    if (r.statusCode != 200) {
      throw Exception('HTTP ${r.statusCode}');
    }
    return RoomState.fromJson(jsonDecode(r.body) as Map<String, dynamic>);
  }

  Future<List<HsEvent>> fetchEvents({int limit = 100}) async {
    final r = await http
        .get(Uri.parse('$baseUrl/api/events?limit=$limit'), headers: _headers)
        .timeout(const Duration(seconds: 6));
    if (r.statusCode != 200) {
      throw Exception('HTTP ${r.statusCode}');
    }
    final list = jsonDecode(r.body) as List<dynamic>;
    return list.map((e) => HsEvent.fromJson(e as Map<String, dynamic>)).toList();
  }
}
