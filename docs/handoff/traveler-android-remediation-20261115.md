# Remediasi audit Figma — Android Traveler, 15 November 2026

Dari 14 temuan yang sebelumnya OPEN, **12 ditutup pada cakupan source dan verifikasi lokal Android; 2 tetap PARTIAL**. Figma tetap menjadi acuan komposisi, ilustrasi, kontrol dan copy. Laporan ini bukan sign-off seluruh 903 frame, seluruh provider, atau kesiapan rilis iOS.

Working tree `feature/mobile-openapi-contracts`, base `0d4c75701275bea667df526829ce3ce6fe152439`. Perubahan lokal yang sudah ada dipertahankan. Batch ini belum dikomit/push.

Status dan batas per temuan tersimpan pada [remediation.json](traveler-android-audit/completeness-20261115/remediation.json). Audit 14 November dan temuannya dipertahankan sebagai snapshot historis.

| Temuan | Status | Perubahan dan bukti utama |
| --- | --- | --- |
| FC-01 Notifikasi perangkat | PARTIAL | Native permission/settings, rotasi token, binding akun, logout invalidation, WorkManager background sync, receiver data-only dan tap tervalidasi terhubung. Test owner, foreground unread tanpa ack dan permission UI fixture lulus. Delivery server FCM nyata belum dijalankan. |
| FC-02 Edit Trip | RESOLVED | Nama/tanggal/banner dan itinerary saat ini, kalender, preview crop, konfirmasi serta hasil simpan. Metadata dan upload dipisahkan; banner unknown wajib diperiksa sebelum dicoba ulang. |
| FC-03 Registrasi profil/data diri | RESOLVED | Heading/bantuan per langkah, petunjuk username, DOB picker dan tanggal lokal, validasi usia existing, Back mempertahankan draft. |
| FC-04 Dokumen registrasi | RESOLVED | Reader tiap dokumen dan status baca/persetujuan terikat version+locale+hash. Draft tetap ada; submit busy/unknown tidak tersedia. |
| FC-05 Hasil simpan pengaturan | RESOLVED | Ilustrasi dan tindakan hasil sesuai frame, form tetap tersimpan di belakang hasil, pemeriksaan unknown read-only tanpa replay otomatis. |
| FC-06 Lifecycle Trip | RESOLVED | Konfirmasi/hasil complete, cancel, leave dan penolakan trip_not_started khusus. Unknown menampilkan reader hasil server dan recovery journal. |
| FC-07 Nama publik Trip | RESOLVED | Display name nonblank → @username publik → label lokal; tanpa pencarian nama pribadi profil lain. |
| FC-08 Lokasi Home | RESOLVED, keputusan direvisi | Sesuai keputusan pengguna terbaru, gunakan nearby dari katalog existing dan label “Lokasi katalog terdekat”. Tidak mengklaim kota administratif aktual atau containment GPS. |
| FC-09 Draft profil | RESOLVED pada saved-state | Field kecil non-secret memakai owner-bound rememberSaveable dan bertahan saat result/retry. StateRestorationTester native lulus; full Activity recreation/process death khusus draft ini belum dijalankan. |
| FC-10 Publikasi | RESOLVED | Callout, cover bulat sudut, upload, metadata, mapped switch clone dan dua acknowledgement. Guard nonempty, server READY dan pending write tetap berlaku. |
| FC-12 Pemindahan pengelola | RESOLVED | Peserta aktif yang eligible, konfirmasi sekali per intent, hasil dan pembacaan ulang role/capabilities. Hasil unknown tidak diputar ulang. |
| FC-13 Maintenance | RESOLVED | Ilustrasi, countdown, probe eksplisit read-only, draft tetap mounted dan Back diblokir selama gate. |
| FC-14 Pembaruan aplikasi | PARTIAL | UI wajib update/gagal store dan Play FLEXIBLE opsional tersedia. Proposal API Android/iOS sudah dikoordinasikan; endpoint runtime, config minimum dan keputusan fallback belum aktif. Flag kedua binary false. |
| FC-15 Artikel | RESOLVED | Intro sebelum tindakan komentar, tanpa penulis/tanggal publish tambahan; assertion bounds native lulus. |

## Verifikasi yang dijalankan

- **677 test host lulus**, 0 failure/error/skipped: `:shared:features:traveler:testAndroidHostTest`.
- **61 skenario native memiliki hasil akhir PASS** pada emulator **5580**, Android 15/API 35, 1080×2400, density 420; base font 1, termasuk kasus English dan OS font 2× pada suite existing. Run 61 kasus menghasilkan 60 PASS dan 1 kegagalan sinkronisasi jendela test; rerun ketiga test recovery setelah perbaikan sinkronisasi menghasilkan 3 PASS. [Hasil akhir per kasus](traveler-android-audit/completeness-20261115/native-final-outcomes.json) menyimpan gabungan tanpa menghitung kasus duplikat.
- Traveler development: assemble aplikasi, assemble androidTest, lint lulus.
- Partner development: assemble dan lint lulus karena komponen core switch berubah.
- Traveler production release: assemble dan lint lulus. Policy flag `APP_UPDATE_POLICY_ENABLED=false` diverifikasi pada kedua BuildConfig.
- Lint: 0 error; Traveler 56 warning pada development/production, Partner 2 warning. Warning dependency/plugin/target serta aset/platform existing dicatat pada report lint; batch ini tidak meng-upgrade seluruh toolchain.
- XML resource ID/EN valid dan nama unik; asset SVG Figma lokal diperiksa dimensinya; `git diff --check` lulus.

[Manifest verifikasi, perintah/task, hash APK, dan batas bukti](traveler-android-audit/completeness-20261115/verification.json), [log build/lint production](traveler-android-audit/completeness-20261115/phase17-production.log), [log development/host](traveler-android-audit/completeness-20261115/phase18-development.log), [log native 61 kasus](traveler-android-audit/completeness-20261115/native-final-2.log), [rerun recovery](traveler-android-audit/completeness-20261115/native-recovery-final.log), [build/lint test setelah perbaikan sinkronisasi](traveler-android-audit/completeness-20261115/phase19-native-sync.log), dan [manifest source/asset yang berubah dari baseline](traveler-android-audit/completeness-20261115/source-asset-manifest.json).

Regresi yang ditemukan selama pekerjaan sudah diperbaiki: Back pada gate update sempat memindahkan halaman di belakangnya; assertion publikasi memakai label lama; test recovery Trip masih menunjuk konfirmasi generik, dan injeksi Back perlu menunggu fokus native/dialog dismiss. Jalur unknown Trip kini tidak ditutupi konfirmasi lama dan banner unknown tidak dianggap sekadar upload gagal.

## Bukti visual sintetis

Gambar berikut berasal dari production composable dengan repository fixture, bukan akun/provider nyata:

- [Registrasi siap membuat akun](traveler-android-audit/completeness-20261115/screens/registration-consent-ready.png), [reader dokumen](traveler-android-audit/completeness-20261115/screens/registration-terms-reader.png).
- [Edit Trip](traveler-android-audit/completeness-20261115/screens/edit-trip-confirm.png), [hasil edit](traveler-android-audit/completeness-20261115/screens/edit-trip-success.png), [pemindahan pengelola](traveler-android-audit/completeness-20261115/screens/transfer-confirm.png).
- [Tinjau publikasi](traveler-android-audit/completeness-20261115/screens/publication-review.png).
- [Profil tersimpan](traveler-android-audit/completeness-20261115/screens/profile-saved.png), [rationale notifikasi](traveler-android-audit/completeness-20261115/screens/push-permission-rationale.png).
- [Maintenance](traveler-android-audit/completeness-20261115/screens/maintenance-ready.png), [wajib update](traveler-android-audit/completeness-20261115/screens/update-required.png), [gagal membuka Play](traveler-android-audit/completeness-20261115/screens/update-store-failed.png).

## Integrasi yang masih perlu dituntaskan

**FC-01:** actual FCM foreground/background/killed-process, perubahan token provider, pencabutan permission, dan perilaku OEM Samsung belum diuji end-to-end. Wiring/test fixture bukan bukti pengiriman provider. [Ownership dan kontrak notifikasi](../architecture/traveler-device-notifications.md).

**FC-14:** backend adalah penentu wajib; Play menawarkan update opsional. Proposal `0.1.0` Android/iOS berada di repo backend pada branch lokal `feature/mobile-update-policy-contract`, commit `daf33ae8ae3de1044af6c680c2415cc5ae964e5e`; belum dipush/diaktifkan. Pertanyaan fallback saat belum ada policy atau endpoint gagal masih menunggu keputusan. Consumer kandidat di balik flag tidak menjadi kebijakan production. [Kontrak dan aktivasi update](../architecture/traveler-app-updates.md). Play update nyata memerlukan artifact/channel yang dimiliki akun uji; test intent tidak membuka store atau memasang pembaruan.

**iOS:** kompilasi framework KMP, host Swift/Xcode, native test, signing/provider tetap NOT_RUN di Windows. Hasil Android tidak membuktikan iOS. Manual TalkBack dan full Activity/process-death draft proof juga belum dilakukan.

FC-11 tidak termasuk 14 temuan OPEN pada batch ini. Status production web/assetlinks yang PARTIAL dari handoff sebelumnya tidak ditutup oleh perubahan ini.

## Artifact development

APK development terbaru sudah dipasang dengan `install -r` pada emulator 5580 dan [tersedia di Google Drive](https://drive.google.com/file/d/1kpCv0dCHpoCZ2pByePkdUvIG6t1VMvL9/view?usp=drivesdk). File ID, parent dan akses berbagi dipertahankan. Readback metadata memverifikasi nama `Floopel-Traveler-Dev-0.1.0-2026-11-15.apk`, ukuran 29.224.057 byte dan revisi baru. Hash SHA-256 lokal `70b32a61153f14491fb5c21885ae497219203da5496d5797e05630d083214119`; checksum remote tidak tersedia pada metadata connector. Ini APK development, bukan distribusi store production.
