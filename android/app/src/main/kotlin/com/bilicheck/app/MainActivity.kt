package com.example.biliapp // SESUAIKAN dengan package MainActivity.kt aslimu

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File

class MainActivity : FlutterActivity() {
    private val channelName = "biliapp/unduh"
    private val reqStorage = 4711
    private var pendingCall: MethodCall? = null
    private var pendingResult: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "simpan" -> simpan(call, result)
                    "buka" -> buka(call, result)
                    else -> result.notImplemented()
                }
            }
    }

    private fun simpan(call: MethodCall, result: MethodChannel.Result) {
        val bytes = call.argument<ByteArray>("bytes")
        val nama = call.argument<String>("nama")
        val mime = call.argument<String>("mime") ?: "application/octet-stream"
        if (bytes == null || nama == null) {
            result.error("ARG", "bytes/nama kosong", null); return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Android 10+: MediaStore.Downloads, tanpa izin.
                val resolver = contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, nama)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("insert MediaStore gagal")
                resolver.openOutputStream(uri)!!.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                result.success(uri.toString())
            } else {
                // Android 9 ke bawah: tulis ke folder Download publik (perlu izin di API 23-28).
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingCall = call
                    pendingResult = result
                    requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), reqStorage)
                    return
                }
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                var file = File(dir, nama)
                if (file.exists()) {
                    val dot = nama.lastIndexOf('.')
                    val base = if (dot < 0) nama else nama.substring(0, dot)
                    val ext = if (dot < 0) "" else nama.substring(dot)
                    var i = 1
                    while (File(dir, "$base ($i)$ext").exists()) i++
                    file = File(dir, "$base ($i)$ext")
                }
                file.writeBytes(bytes)
                // Daftarkan ke MediaStore supaya langsung muncul di daftar dokumen terbaru.
                MediaScannerConnection.scanFile(
                    this, arrayOf(file.absolutePath), arrayOf(mime)
                ) { path, uri ->
                    runOnUiThread { result.success(uri?.toString() ?: path) }
                }
            }
        } catch (e: Exception) {
            result.error("SIMPAN", e.message, null)
        }
    }

    private fun buka(call: MethodCall, result: MethodChannel.Result) {
        val uriStr = call.argument<String>("uri")
        val mime = call.argument<String>("mime") ?: "*/*"
        if (uriStr == null) { result.success(false); return }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(uriStr), mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
            result.success(true)
        } catch (e: ActivityNotFoundException) {
            result.success(false)
        } catch (e: Exception) {
            result.success(false)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == reqStorage) {
            val c = pendingCall
            val r = pendingResult
            pendingCall = null
            pendingResult = null
            if (c == null || r == null) return
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                simpan(c, r)
            } else {
                r.error("DENIED", "Izin penyimpanan ditolak", null)
            }
        }
    }
}
