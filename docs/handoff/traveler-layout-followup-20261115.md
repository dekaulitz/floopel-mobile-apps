# Android Traveler — tindak lanjut layout, 15 November 2026

Empat gap yang diminta telah diperbaiki dan diverifikasi pada source serta emulator 5580. Status dibatasi pada perubahan di tabel; ini bukan penerimaan ulang seluruh frame Figma. Implementasi Tinjau publikasi (FC-10) yang sudah ada dipertahankan, dengan tambahan guard untuk unggah pengganti yang hasilnya belum dapat dipastikan.

Checkout `feature/mobile-openapi-contracts`, base `0d4c75701275bea667df526829ce3ce6fe152439`. Baseline batch diambil 15 November 2026 pukul 07.56 WIB; perubahan lokal sebelumnya dipertahankan. Tidak ada commit, push, merge, deployment, upload Drive, rekaman layar, atau penghapusan data aplikasi pada batch ini.

## Hasil terhadap Figma

| Acuan | Perubahan dan batas status |
| --- | --- |
| [Quest selesai — 220:3121](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=220-3121) | Susunan, ukuran artwork, halo, reward card, tipografi, dan dua aksi mengikuti frame. XP dan badge hanya berasal dari receipt yang cocok dengan participation/activity dan berstatus granted. Pemulihan dari Passport tanpa receipt tetap netral; total XP atau reward preview tidak digunakan sebagai bukti hadiah baru. |
| [Aktivitas Quest — 218:3040](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=218-3040) | Quest, progres, nomor aktivitas, serta Spot ditampilkan hanya untuk participation dan langkah yang sedang dibuka. Konteks atau gambar yang belum dimuat bersifat opsional. Petunjuk, callout lokasi, dan tombol mengikuti frame. Draft jawaban bertahan setelah membaca Spot lalu kembali. |
| [Builder tanpa sampul — 290:5233](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=290-5233) | URL kosong/blank menghilangkan slot hero seluruhnya. Sampul nyata tetap memakai slot 154 dp dan editor tetap dapat menambah foto. Status hanya mencakup gap sampul; kontrol pengelolaan/berbagi dan copy builder yang sudah ada belum diselaraskan ulang seluruhnya terhadap frame ini. |
| [Atur Spot — 113:1882](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-1882) | Preview memakai `state.stopCards` yang cocok ID dan jenisnya; nama memakai title terhidrasi, label Stop, lalu fallback lokal. Preview terlambat tidak mereset draft. Hierarki field, label multiline, padding dan tombol Simpan di dalam scroll mengikuti frame. Aksi Hapus Spot yang sudah ada dipertahankan setelah Simpan. |

Guard GPS/jawaban tetap dipertahankan. Tambahan `GpsReceiptOwner` hanya mengikat hasil GPS pada tiga ID request (participation, activity, proof session), sehingga receipt milik request lain tidak menjadi hadiah pada halaman ini. Tidak ada perubahan otorisasi backend atau pemanggilan transaksi saat sekadar membuka preview.

## Asset dan motion

Halo berasal dari ekspor Figma, SVG nonkosong dengan root/viewBox 184 × 184. Callsite memakai `size(184.dp)` di dalam artwork 280 × 188 dp; kedua ukuran juga diperiksa pada native semantics. Medallion memakai ikon `FloopelIcons.WorkspacePremium` yang dipetakan; ikon dekoratif ini bukan badge hadiah. Gambar badge/Spot tetap dinamis dari API, bukan sample Figma.

Data motion Figma berisi satu cohort 2.000 ms dengan 14 node. Implementasi memakai satu clock untuk halo, medallion dan 12 confetti pada posisi tetap. Reduced Motion menghasilkan artwork statis tanpa clock animasi. Android membaca animator scale/Remove Animations dan battery saver, memantau perubahan serta membersihkan observer/receiver saat composable dilepas. Host lain memakai default statis sampai memberikan preferensi native sendiri. Lihat [motion asli](traveler-android-audit/layout-followup-20261115/figma-motion-220-3121.json) dan [resolusi per frame](traveler-android-audit/layout-followup-20261115/frame-resolutions.json).

Referensi platform: [Android ValueAnimator](https://developer.android.com/reference/android/animation/ValueAnimator#areAnimatorsEnabled()) menjelaskan pengaruh skala animator nol dan battery saver. Pengaturan handwriting dalam test hanya untuk memastikan keyboard native terpasang di bawah, lalu dikembalikan pada nilai sebelumnya; lihat [Settings AOSP](https://android.googlesource.com/platform/frameworks/base.git/+/master/core/java/android/provider/Settings.java).

## Regresi FC-10 yang ditemukan

Saat unggah sampul pengganti gagal dengan hasil belum diketahui, status sampul lama yang READY sempat tetap mengaktifkan publikasi. UI dan ViewModel kini menolak intent publikasi baru serta pemilihan foto lain sampai kondisi tersebut direkonsiliasi. Retry terhadap intent publikasi yang sudah tersimpan tetap memakai intent yang sama. Test host juga membuktikan refresh baca tidak mengizinkan publikasi baru pada kondisi ini.

Layout publikasi sebelumnya tidak diganti. Pemeriksaan mencakup upload berjalan, processing, error 422, hasil tidak diketahui, acknowledgement, disabled state, scroll font 200%, serta pembukaan dan pembatalan pemilih foto Android asli.

## Verifikasi yang benar-benar dijalankan

| Pemeriksaan | Hasil |
| --- | --- |
| `:shared:features:traveler:testAndroidHostTest` | **689 lulus**, 0 gagal/error/skipped, 117 suite XML. Termasuk 12 test baru untuk receipt/konteks Quest, fallback preview Stop, dan ketidakpastian unggah publikasi. |
| `:apps:android:traveler:assembleDevelopmentDebug` | **PASS**, aplikasi final terpasang ulang tanpa menghapus data di emulator 5580. |
| `:apps:android:traveler:assembleDevelopmentDebugAndroidTest` | **PASS**, termasuk perbaikan terakhir pemeriksaan keyboard native. |
| `:apps:android:traveler:lintDevelopmentDebug` | **PASS**, 0 error, 56 warning yang masih perlu ditinjau terpisah. |
| `:apps:android:traveler:assembleProductionRelease` dan `lintProductionRelease` | **PASS**, lint 0 error, 56 warning. APK production dibangun; tidak dipasang/dipublikasikan sebagai rilis. |
| Native instrumentation, Android 15/API 35, emulator 5580 | **39/39 lulus** pada satu run gabungan. Sesudah helper fallback nama Stop ditambahkan, test host dijalankan kembali dan kasus Stop dijalankan ulang pada source final: **1/1 lulus**. Ini 39 skenario unik, bukan 40. |
| Tambahan capture editor Stop pada font normal | **2/2 lulus**, memakai APK aplikasi yang sama. Dua skenario tambahan membuat total 41 skenario native unik yang telah lulus pada rangkaian run terpisah; bukan satu run 41 test. Hanya test APK yang dibangun ulang untuk tambahan ini. |
| Stop dengan OS font 200% dan keyboard bawah asli | **PASS** pada run tambahan: IME wajib visible dengan bottom inset > 0; batas bawah Simpan diperiksa berada di atas keyboard. Screenshot memakai native full-window capture. Draft Hari/Catatan bertahan sesudah late hydration; tidak ada transaksi Save yang dikirim. Font dan setting test dikembalikan sesudahnya. |
| Native Reduce Motion | **PASS**, perubahan animator scale 0/1 terbaca tanpa restart Activity dan setting dipulihkan. Uji clock normal juga membuktikan frame animasi berubah. |
| Native picker | **PASS** membuka picker SDK Android dan membatalkan tanpa upload. Tidak ada foto pribadi yang diunggah. |
| iOS/macOS/Xcode | **NOT_RUN** di Windows. Shared changes tetap memerlukan kompilasi, bridge/lifecycle, dan visual QA pada Mac/iOS. |
| Provider/backend nyata untuk receipt Quest/GPS/upload, FCM/Play | **NOT_RUN** pada batch ini. Native test menggunakan fixture domain dan PNG sintetis; native picker adalah pengecualian yang benar-benar dibuka. |

Run native awal menemukan empat kegagalan: placeholder cover pada fixture lama, formatter ordinal yang tidak didukung resource Compose, infinite animation yang dibatalkan policy test saat auto clock aktif, dan guard unggah publikasi yang disebut di atas. Keempatnya diperbaiki; log run gagal dan run lulus disimpan agar histori verifikasi dapat ditinjau. Test live backend tidak dijalankan hanya karena source selector-nya ikut disesuaikan.

Perubahan core/Partner tidak ditambahkan pada batch ini; build Partner dari batch sebelumnya tidak dihitung sebagai pemeriksaan baru. Flag `APP_UPDATE_POLICY_ENABLED` tetap **false** di development dan production. Kontrak minimum versi Android/iOS dan keputusan fallback masih mengikuti [status FC-14 sebelumnya](traveler-android-remediation-20261115.md); batch layout ini tidak mengaktifkan kebijakan update.

## APK dan bukti

| Artifact lokal | Package, versi | SHA-256 |
| --- | --- | --- |
| `apps/android/traveler/build/outputs/apk/development/debug/traveler-development-debug.apk` | `com.floopel.traveler.dev`, `0.1.0-dev` / 1, 29.228.536 byte | `0ca10359032741c6fd73a19761c0d3621eb306d8d42fc009e8146bf58a7086a5` |
| `apps/android/traveler/build/outputs/apk/production/release/traveler-production-release.apk` | `com.floopel.traveler`, `0.1.0` / 1, 19.731.246 byte | `9cc866cf8628354e97d317d3b78125a00f808d155ada46e2de1e5fff37680666` |

Identitas package/version dibaca juga dari APK dengan `aapt2 dump badging`, bukan hanya nama file. Manifest mencatat hash source/asset terhadap baseline batch dan hash artifact/test APK; tidak memasukkan secret/provider config.

- [Verifikasi terstruktur](traveler-android-audit/layout-followup-20261115/verification.json)
- [Manifest source dan asset](traveler-android-audit/layout-followup-20261115/source-asset-manifest.json)
- [Quest selesai dengan receipt sintetis](traveler-android-audit/layout-followup-20261115/screens/quest-completed-receipt-reduced.png)
- [Aktivitas Quest dengan Spot terhidrasi](traveler-android-audit/layout-followup-20261115/screens/quest-activity-hydrated.png)
- [Builder tanpa slot sampul](traveler-android-audit/layout-followup-20261115/screens/builder-no-cover.png)
- [Simpan Stop di atas keyboard pada font 200%](traveler-android-audit/layout-followup-20261115/screens/stop-font200-ime.png)
- [Log native 39 skenario](traveler-android-audit/layout-followup-20261115/logs/native-phase2.log)
- [Log rerun keyboard final](traveler-android-audit/layout-followup-20261115/logs/native-docked-ime.log)

APK Drive dari batch sebelumnya belum diperbarui pada tindak lanjut ini. Gunakan hash/path lokal di atas untuk memastikan binary yang ditinjau sesuai dengan laporan ini.

## Tambahan bukti editor Stop pada font normal

Capture tambahan memperlihatkan bagian yang belum tercakup dua screenshot font 200% sebelumnya: preview sebelum data tiba, preview terhidrasi, fallback label saat respons title kosong tetapi gambar/lokasi valid, serta scroll sampai Simpan dan akhir konten. Fixture menggunakan field terisi untuk membandingkan hierarki dengan [review lengkap 113:2485](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-2485) dan bagian atas [113:1882](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-1882). Tidak ada aksi Save/Hapus atau backend nyata.

Tidak ditemukan mismatch substantif baru pada scope preview, ukuran gambar 72 × 80 dp, susunan field, label multiline, serta Simpan dalam scroll. Perbedaan tinggi status bar/cutout emulator mengikuti inset native. Nama, lokasi, rating, gambar hijau sintetis, dan isi field adalah data fixture, bukan asset runtime pengganti Figma. Copy hint lama masih menambahkan penjelasan bahwa waktu boleh kosong, dan aksi Hapus Spot lama tetap berada setelah Simpan; keduanya tidak diubah dalam tambahan bukti ini.

- [Atas — sebelum preview dimuat](traveler-android-audit/layout-followup-20261115/screens/stop-font100-top-fallback.png)
- [Atas — Spot terhidrasi](traveler-android-audit/layout-followup-20261115/screens/stop-font100-top-hydrated.png)
- [Atas — title kosong memakai label Stop, gambar tetap tampil](traveler-android-audit/layout-followup-20261115/screens/stop-font100-top-label-fallback.png)
- [Review terisi sampai Simpan](traveler-android-audit/layout-followup-20261115/screens/stop-font100-review-save.png)
- [Akhir scroll](traveler-android-audit/layout-followup-20261115/screens/stop-font100-scroll-end.png)
- [Perbandingan terstruktur dan hash](traveler-android-audit/layout-followup-20261115/stop-default-comparison.json)
- [Referensi Figma bagian atas](traveler-android-audit/layout-followup-20261115/figma-references/stop-top-113-1882.png) dan [review lengkap](traveler-android-audit/layout-followup-20261115/figma-references/stop-review-113-2485.png)
- [Log dua skenario tambahan](traveler-android-audit/layout-followup-20261115/logs/native-stop-default-captures.log)

Source aplikasi dan kedua hash APK aplikasi pada tabel tetap sama. Perubahan tambahan hanya pada instrumentation test, test APK, screenshot, dan dokumen/manifest. Bukti font 200% dengan keyboard bawah dipertahankan tanpa perubahan. Karena runtime tidak berubah, suite host/native lain dan build production tidak diulang; build test APK serta lint development lulus.
