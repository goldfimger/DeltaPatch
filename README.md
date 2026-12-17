# DeltaPatch

**DeltaPatch** adalah aplikasi Android (Kotlin & Jetpack Compose) untuk melakukan **pembaruan aplikasi berbasis delta biner (`DPATCH1`) tanpa Google Play Store** dan **tanpa peringatan penyimpanan penuh (*storage full*)**, dengan dukungan sinkronisasi latar belakang, akses root opsional, login langsung menggunakan Google, penasihat AI *deep thinking*, serta pipeline CI/CD GitHub Actions terbaru.

---

## Fitur Utama

1. **Mesin Delta Streaming (`DPATCH1`) Tanpa Play Store**
   - Membaca `base.apk` aplikasi yang sudah terpasang langsung dari sistem (`ApplicationInfo.sourceDir`).
   - Menyalin entri APK yang tidak berubah (seperti native library `.so`, aset, dan resource) langsung dari `base.apk` tanpa mengunduh ulang, dan hanya menerapkan entri/byte yang berubah.
   - Menghitung dan memverifikasi checksum **SHA-256** secara *on-the-fly* saat rekonstruksi berlangsung.

2. **Pelindung Penyimpanan Anti-Storage-Full**
   - Tidak menulis salinan APK penuh kedua ke `/sdcard` atau folder unduhan sementara.
   - Hasil rekonstruksi APK di-stream langsung ke `PackageInstaller.Session.openWrite(...)` atau *stdin* shell root.
   - Menggunakan `StorageManager.getAllocatableBytes()` dan `StorageManager.allocateBytes()` serta pembersihan cache staging otomatis (`dpatch_*`) sebelum instalasi dimulai.

3. **Berjalan di Latar Belakang**
   - **WorkManager (`DeltaSyncWorker`)**: Penjadwalan periodik (1j / 6j / 12j / 24j) dengan batasan jaringan (opsi *Wi-Fi Saja*) dan baterai.
   - **Foreground Service (`DeltaUpdateForegroundService`)**: Tipe `dataSync` dengan notifikasi progres langsung dan tombol hentikan.

4. **Dukungan Root Opsional (`RootShellManager`)**
   - Mendeteksi `su` (`/system/bin/su`, `/system/xbin/su`, KernelSU, APatch, Magisk) dan status SELinux.
   - Saat root aktif, mendukung instalasi senyap tanpa dialog konfirmasi menggunakan *pipe* langsung ke:
     `pm install-create` → `pm install-write -S <size> <sessionId> base.apk -` → `pm install-commit <sessionId>`
   - Mendukung `pm trim-caches` via root saat ruang penyimpanan ketat, dan otomatis kembali ke `PackageInstaller.Session` jika perangkat non-root.

5. **Login Google & Sinkronisasi Cloud**
   - Autentikasi langsung menggunakan **Jetpack Credential Manager** (`GetSignInWithGoogleOption` dan *auto sign-in* `GetGoogleIdOption`) + **Firebase Auth**.
   - Kanal update aplikasi dan riwayat penghematan byte patch tersinkronisasi per akun di **Cloud Firestore** dengan aturan keamanan *zero-trust* (`/users/{uid}/channels` dan `/users/{uid}/patchLogs`).

6. **Penasihat AI Deep Thinking**
   - Terintegrasi dengan **Firebase AI Logic** (`gemini-4-carbon`, `ThinkingLevel.HIGH`) dan **App Check** untuk menganalisis konflik signature APK, masalah ruang disk, perintah root `pm`, serta optimasi pipeline CI/CD.

7. **Generator & Workflow GitHub Actions Terbaru**
   - Tersedia langsung di `.github/workflows/android-ci.yml` dan dapat dikustomisasi atau disalin dari tab **GitHub CI** di dalam aplikasi.

---

## Struktur Proyek

```text
├── .github/workflows/
│   └── android-ci.yml              # Pipeline CI/CD GitHub Actions (JDK 21, v4 actions)
├── app/src/main/java/com/example/
│   ├── MainActivity.kt             # Inisialisasi App Check & Compose root
│   ├── data/
│   │   ├── Models.kt               # Model Firestore & domain delta
│   │   ├── DeltaRepository.kt      # Operasi Firestore per-user
│   │   ├── PreferencesRepository.kt# Preferensi DataStore
│   │   └── AiAdvisorRepository.kt  # Firebase AI Logic (gemini-4-carbon)
│   ├── engine/
│   │   ├── DeltaPatchEngine.kt     # Pembuat & penerap patch biner DPATCH1
│   │   ├── PackageScanner.kt       # Pemindai APK terpasang
│   │   ├── RootShellManager.kt     # Utilitas shell su & pm install-commit
│   │   └── StorageManagerHelper.kt # Pemantauan StatFs & StorageManager.allocateBytes
│   ├── installer/
│   │   ├── PackageStreamInstaller.kt # Streaming ke root stdin / PackageInstaller.Session
│   │   └── InstallResultReceiver.kt  # Receiver status instalasi sistem
│   ├── service/
│   │   ├── DeltaSyncWorker.kt      # WorkManager periodik
│   │   └── DeltaUpdateForegroundService.kt # Foreground service dataSync
│   └── ui/
│       ├── AppNavigation.kt        # Auth gating & navigasi adaptif (Bar / Rail)
│       ├── screens/                # Auth, Dashboard, Apps & Patch, GitHub CI, AI Advisor
│       └── viewmodel/              # DeltaViewModel & AiAdvisorViewModel
├── firebase-blueprint.json         # Skema IR Firestore
├── firestore.rules                 # Aturan keamanan Firestore terisolasi per UID
└── firestore.test.js               # Pengujian unit aturan Firestore
```

---

## Build di GitHub Actions

Workflow `.github/workflows/android-ci.yml` menggunakan versi aksi GitHub terbaru (`actions/checkout@v4`, `actions/setup-java@v4` dengan JDK 21 Temurin, Android SDK bawaan `ubuntu-latest` + `cmdline-tools/latest`, `gradle/actions/setup-gradle@v4`, `actions/upload-artifact@v4`, dan `softprops/action-gh-release@v2`).

### Konfigurasi GitHub Secrets (Opsional untuk Release & Firebase)

Buka **Settings → Secrets and variables → Actions** pada repositori GitHub Anda dan tambahkan:

| Nama Secret | Deskripsi | Wajib? |
| :--- | :--- | :--- |
| `GOOGLE_SERVICES_JSON_B64` | Isi `app/google-services.json` yang di-encode Base64 (jika tidak di-commit ke repo) | Opsional (jika file tidak di repo) |
| `ANDROID_KEYSTORE_B64` | File keystore release `.jks` yang di-encode Base64 | Opsional (untuk `assembleRelease`) |
| `STORE_PASSWORD` | Kata sandi *keystore* release | Jika memakai `ANDROID_KEYSTORE_B64` |
| `KEY_PASSWORD` | Kata sandi *key* alias `upload` | Jika memakai `ANDROID_KEYSTORE_B64` |

Contoh membuat Base64 di terminal:
```bash
base64 -w 0 app/google-services.json
base64 -w 0 my-upload-key.jks
```

Push tag berawalan `v*` (misalnya `git tag v1.0.0 && git push origin v1.0.0`) untuk menerbitkan APK dan `SHA256SUMS.txt` otomatis di **GitHub Releases**.

---

## Build Lokal

```bash
# Jalankan unit & Robolectric test
./gradlew :app:testDebugUnitTest

# Build APK Debug
./gradlew :app:assembleDebug
```

> **Catatan:** Pastikan `app/google-services.json` dan `debug.keystore` tersedia saat melakukan build lokal.
