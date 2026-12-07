# BiliCheck

**BILIrubin Clinical Health Evaluator & Concentration Kit**

Aplikasi mobile (Flutter) untuk alat pembaca kadar bilirubin berbasis IoT yang dipakai skrining awal jaundice (bayi kuning) di Puskesmas dan Posyandu. Petugas melihat hasil pembacaan secara real-time, menyimpan riwayat per pasien, dan Orang Tua menerima notifikasi hasil anaknya.

> ⚠️ Hasil BiliCheck adalah **alat bantu skrining awal**, bukan diagnosis akhir dan tidak menggantikan pemeriksaan laboratorium maupun penilaian tenaga medis.

---

## Fitur

**Petugas (admin)**
- Login dengan pengenalan peran otomatis
- Daftar, ubah, dan tautkan pasien ke akun Orang Tua (via nomor HP)
- Pemeriksaan real-time: pantau nilai sensor live, simpan hasil lewat tombol REKAM pada alat
- Riwayat pasien + grafik tren 30 hari
- Pembatalan (void) hasil dengan alasan 5-200 karakter, data asli tetap tersimpan sebagai jejak audit
- Jadwal pemeriksaan ulang
- Kalibrasi alat dan pemantauan status koneksi alat
- Ekspor hasil ke PDF dan CSV

**Orang Tua**
- Registrasi mandiri dan login
- Melihat hasil dan riwayat anak sendiri
- Notifikasi push hasil pemeriksaan (FCM)
- Melihat jadwal pemeriksaan ulang

**Umum**
- Offline-first: pasien baru dan data lokal tersimpan di cache Firestore, sinkron otomatis saat online (penanda `pending sync`)
- Hak akses per peran lewat Firebase Security Rules

---

## Arsitektur

Aplikasi dan ESP32 **tidak pernah berkomunikasi langsung**. Semua data pemeriksaan lewat Firebase.

```
[ESP32 + sensor] --HTTPS--> [Firebase RTDB] --stream--> [App Petugas]
                                                            |
                                                  simpan hasil final
                                                            v
                                                    [Cloud Firestore] <--> [App Petugas / Orang Tua]
                                                            |
                                                      listener
                                                            v
                                              [VPS Relay (AWS EC2)] --FCM--> [App Orang Tua]
```

- **Perhitungan** persentase ikterus dan konsentrasi dilakukan di **ESP32** memakai koefisien kalibrasi (lux meter + regresi linear, Beer-Lambert). Tidak memakai Machine Learning.
- **VPS** hanya untuk relay notifikasi FCM, verifikasi token FCM, dan ekspor CSV berkala. VPS tidak berada di jalur perhitungan hasil.
- **Cloud Functions tidak dipakai** agar Firebase tetap di paket gratis (Spark).

---

## Tech Stack

| Bagian | Teknologi |
|---|---|
| Aplikasi mobile | Flutter, Dart |
| Autentikasi | Firebase Authentication |
| Data terstruktur | Cloud Firestore (offline persistence) |
| Data sensor real-time | Firebase Realtime Database |
| Notifikasi | Firebase Cloud Messaging |
| Relay & backup | VPS AWS EC2 (Firebase Admin SDK) |
| Perangkat keras | ESP32, sensor fotodioda BST, AD620, LED biru |

Paket Flutter utama: `firebase_core`, `firebase_auth`, `cloud_firestore`, `firebase_database`, `firebase_messaging`.

---

## Struktur Folder

```
lib/
├── models/      # model data (Pasien, Pemeriksaan, Kalibrasi, dll.)
├── screens/     # layar UI (mulai_pemeriksaan_screen.dart, dst.)
├── services/    # akses Firebase, auth_service, panggilan ke VPS
└── widgets/     # komponen UI yang dipakai ulang
```

Penamaan file Dart memakai `snake_case`. ID perangkat `BILI-001`, sesi `ses_{timestamp}`, kalibrasi `kal_001`, Puskesmas `pkm_01`.

---

## Memulai

### Prasyarat

- Flutter SDK (stabil) dan Dart
- Android Studio + Android SDK
- Smartphone Android 6.0 (API 23) ke atas atau emulator
- Akses ke proyek Firebase BiliCheck
- [FlutterFire CLI](https://firebase.flutter.dev/docs/cli/)

### Instalasi

```bash
# 1. Clone repo
git clone <url-repo>
cd <nama-folder>

# 2. Install dependensi
flutter pub get

# 3. Hubungkan ke proyek Firebase
dart pub global activate flutterfire_cli
flutterfire configure

# 4. Jalankan
flutter run
```

> Kalau unduhan dependensi/Gradle gagal atau timeout, pakai mirror Flutter (set `PUB_HOSTED_URL` dan `FLUTTER_STORAGE_BASE_URL` ke mirror yang tersedia).

### Build APK

```bash
flutter build apk --release
```

---

## Konfigurasi & Keamanan

- **Jangan commit** kredensial: `google-services.json`, service account, atau kunci API sensitif. Pastikan masuk `.gitignore`.
- Akun Petugas dibuat oleh admin sistem lewat Firebase Console (role `petugas`). Registrasi mandiri selalu menghasilkan role `orang_tua`.
- ESP32 memakai akun Firebase Authentication tersendiri, dibatasi ke `device_id` lewat `akses/{uid_alat}`.
- Endpoint VPS (`/verifikasi-token`, `/hapus-token`) wajib memverifikasi ID token Firebase pemanggil.
- Penyimpanan data kesehatan mengikuti UU No. 27 Tahun 2022 tentang Pelindungan Data Pribadi.

---

## Kontrak Data (ringkas)

**Realtime Database**

| Path | Penulis | Pembaca |
|---|---|---|
| `devices/{id}/live` | ESP32 | App Petugas |
| `devices/{id}/status` | ESP32 | App Petugas |
| `devices/{id}/sesi_aktif` | App Petugas | ESP32 |
| `devices/{id}/kalibrasi_aktif` | App Petugas | ESP32 |
| `hasil/{device_id}/{sesi_id}` | ESP32 (write-once) | App Petugas |

**Firestore:** `puskesmas`, `users`, `devices` (+ sub-koleksi `kalibrasi`), `pasien`, `pemeriksaan`, `agenda`, `config/ambang`.

Detail lengkap ada di dokumen DPPL (Bab 3).

---

## Status Pengujian

Pengujian silang (Kelompok 8, 1 Desember 2026): **17 dari 19 test case lulus (100% dari yang diuji)**. TC-09 (pemeriksaan real-time) dan TC-17 (status koneksi alat) belum diuji karena alat belum terintegrasi saat pengujian.

---

## Batasan & Rencana Pengembangan

- Satu device dipasang tetap pada satu Puskesmas/lokasi
- Ambang batas status hasil (Normal / Waspada / Kritis) masih menunggu penetapan tim medis (TBD-01)
- Koefisien kalibrasi di firmware masih hardcode; pembacaan dinamis dari Firebase belum diimplementasi (TBD-08)
- Ekspor CSV berkala di VPS menunggu pengujian (TBD-03)
- Rencana: provisioning WiFi lewat aplikasi (SoftAP), perpindahan device antar lokasi, notifikasi via Cloud Function bila paket ditingkatkan, Machine Learning bila data sampel memadai, integrasi rekam medis nasional

---

## Dokumentasi

- SKPL/SRS BiliCheck (v1.3)
- DPPL BiliCheck
- DUPL BiliCheck
- Project Charter Kelompok 9

---

## Tim

**Kelompok 9, Teknologi Rekayasa Komputer, Sekolah Vokasi IPB**

- Nala Arham Rozana (Manajer Proyek)
- Raditya Rakha Irianto
- Faiz Aidil Baihaqi
- Ammar Hudzafah
- Muhammad Adam Ilyasa
- Daffa' Raihandi
- Ramaditya Devara Mulya
- Deandra Aidila Hidayat

Mitra: Aep Setiawan, S.Si., M.Si.

---

## Lisensi

Proyek akademik. Belum ditetapkan lisensi (TBD).
