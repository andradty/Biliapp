import 'dart:io';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:open_filex/open_filex.dart';
import 'package:path_provider/path_provider.dart';

/// Simpan file ke penyimpanan perangkat + modal "berhasil diunduh" (dipakai PDF & CSV).
///
/// Android: file disimpan ke folder publik **Download** lewat MediaStore
/// (Android 10+, tanpa izin) atau folder Download langsung (Android 9 ke bawah,
/// minta izin sekali). Hasilnya terindeks sehingga muncul paling atas di
/// "Dokumen terbaru" / pemilih dokumen WhatsApp, Files, dll.
/// Bila bridge native belum terpasang / gagal, jatuh ke folder app (perilaku lama).
class UnduhFile {
  static const _ch = MethodChannel('biliapp/unduh');

  static String _mime(String nama) {
    final n = nama.toLowerCase();
    if (n.endsWith('.pdf')) return 'application/pdf';
    if (n.endsWith('.csv')) return 'text/csv';
    return 'application/octet-stream';
  }

  static Future<String> simpan(Uint8List bytes, String namaFile) async {
    if (Platform.isAndroid) {
      try {
        final r = await _ch.invokeMethod<String>('simpan', {
          'bytes': bytes,
          'nama': namaFile,
          'mime': _mime(namaFile),
        });
        if (r != null && r.isNotEmpty) return r;
      } on MissingPluginException {
        // Bridge native belum dipasang -> fallback.
      } on PlatformException catch (e) {
        debugPrint('Simpan ke Download gagal (${e.code}): ${e.message}');
      }
    }
    return _simpanLokal(bytes, namaFile);
  }

  static Future<String> _simpanLokal(Uint8List bytes, String namaFile) async {
    Directory? base;
    if (Platform.isAndroid) {
      base = await getExternalStorageDirectory();
    } else {
      base = await getDownloadsDirectory();
    }
    base ??= await getApplicationDocumentsDirectory();
    final dir = Directory('${base.path}${Platform.pathSeparator}BiliCheck');
    if (!await dir.exists()) await dir.create(recursive: true);

    var nama = namaFile;
    if (await File('${dir.path}${Platform.pathSeparator}$nama').exists()) {
      final n = DateTime.now();
      String d(int v) => v.toString().padLeft(2, '0');
      final i = namaFile.lastIndexOf('.');
      final tambah = '_${d(n.hour)}${d(n.minute)}${d(n.second)}';
      nama = i < 0
          ? '$namaFile$tambah'
          : '${namaFile.substring(0, i)}$tambah${namaFile.substring(i)}';
    }
    final file = File('${dir.path}${Platform.pathSeparator}$nama');
    await file.writeAsBytes(bytes, flush: true);
    return file.path;
  }

  /// [jenis] mis. 'PDF' atau 'CSV'.
  static Future<void> modalBerhasil(
      BuildContext context, String jenis, String namaFile, String path, {String? mimeType}) {
    return showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        icon: const Icon(Icons.check_circle_rounded, color: Color(0xFF16A34A), size: 48),
        title: Text('$jenis berhasil diunduh', textAlign: TextAlign.center),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(namaFile,
                textAlign: TextAlign.center,
                style: const TextStyle(fontWeight: FontWeight.w700)),
            const SizedBox(height: 8),
            const Text('File sudah diunduh dan bisa dibuka.', textAlign: TextAlign.center),
            if (Platform.isAndroid) ...[
              const SizedBox(height: 4),
              const Text('Tersimpan di folder Download.',
                  textAlign: TextAlign.center,
                  style: TextStyle(fontSize: 12, color: Colors.black54)),
            ],
          ],
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Tutup')),
          FilledButton(
            onPressed: () async {
              final messenger = ScaffoldMessenger.of(ctx);
              var berhasil = false;
              if (Platform.isAndroid && path.startsWith('content://')) {
                try {
                  berhasil = await _ch.invokeMethod<bool>('buka', {
                        'uri': path,
                        'mime': mimeType ?? _mime(namaFile),
                      }) ??
                      false;
                } on PlatformException {
                  berhasil = false;
                }
              } else {
                final r = await OpenFilex.open(path, type: mimeType);
                berhasil = r.type == ResultType.done;
              }
              if (!berhasil) {
                messenger.showSnackBar(SnackBar(
                    content: Text('Tidak ada aplikasi untuk membuka file $jenis di perangkat ini.')));
              }
            },
            child: const Text('Buka'),
          ),
        ],
      ),
    );
  }
}
