# Notifikasi perangkat Traveler Android

Figma `386:7783`, `389:9242`, dan `389:9346` mengatur kartu aktivasi opsional, penjelasan izin, serta pemulihan dari izin ditolak. Inbox tetap dapat dibaca tanpa push. Adapter native memakai konfigurasi Firebase milik flavor; iOS/APNs belum dihubungkan.

## Ownership dan kontrak

- `AndroidDeviceNotifications` menerima aksi UI melalui `TravelerDeviceNotifications`. Activity memiliki permission launcher dan melepasnya saat hancur; controller tidak menahan Activity.
- Runtime default dimiliki proses melalui `TravelerApplication`, sehingga UI dan pekerjaan token memakai satu native session/refresh rotation. Runtime QA tetap terisolasi dan dimiliki Activity. `NativeTravelerIdentity.restore()` menyerialkan pemulihan foreground/background; logout dan pergantian akun tetap dijaga generation/epoch sesi.
- ID instalasi acak disimpan lokal. Binding ID aktif disimpan terenkripsi. Token hanya berada di memori selama registrasi; tidak masuk saved state, WorkManager input, log atau environment.
- Backend menerima `PUT /api/apps/v1/mobile/installations/{installation_id}/push-device` dengan `platform=android` dan `token`. Binding ID yang dikembalikan berbeda dari ID instalasi. `DELETE /api/apps/v1/mobile/push-devices/{device_id}` menonaktifkan binding pemilik sesi.
- Sebelum logout, local eligibility ditutup dan notifikasi dihapus terlebih dahulu. Disable server memakai sesi lama secara best effort; kegagalan cleanup tidak menghalangi logout. Backend tetap memverifikasi keluarga sesi, profil dan binding ketika mengirim.
- `onNewToken` menjadwalkan WorkManager unik dengan jaringan tersedia dan backoff. Work hanya menyimpan sinyal untuk mengambil token SDK terbaru; tidak meminta izin atau membuka layar. Job membaca akun yang aktif saat dieksekusi. Pemulihan sesi gagal sementara dapat dicoba ulang, sedangkan akun keluar/onboarding/recovery tidak didaftarkan diam-diam.

FCM memakai kontrak token HTTP v1 backend yang sudah ada. Metadata `firebase_messaging_installation_id_enabled=false` mempertahankan mode kompatibilitas token SDK; migrasi ke FID/direct send memerlukan perubahan kontrak server tersendiri. Auto-init default mati, lalu diaktifkan hanya ketika sesi dan permission memenuhi syarat.

## Delivery dan tap

Backend mengirim **data-only** dengan `notification_id`, `device_id`, `title`, `body`, prioritas Android HIGH. Tidak ada `message.notification`, URL atau ID resource tujuan pada payload. Receiver hanya menampilkan payload dengan UUID valid dan binding yang sama dengan binding lokal aktif. Permission OS tetap diperiksa; pencabutan izin saat notify tidak menyebabkan crash.

Foreground delivery memperbarui unread count dan batch awal inbox secara read-only. Tidak ada navigasi atau acknowledgement saat pesan datang. Notifikasi sistem menggunakan PendingIntent eksplisit dan immutable. Tap ditunda selama login, pembacaan dokumen wajib, crop/picker, pemulihan akun, atau hasil transaksi belum diketahui. Setelah binding tervalidasi, `GET /notifications/{id}` menentukan target yang diizinkan lewat registry tertutup. `PUT /notifications/{id}/read` hanya dilakukan ketika target yang sah benar-benar ditampilkan.

## Bukti dan batas

Test owner membuktikan rotasi, akun/epoch, late callback dan disable. Test ViewModel memisahkan delivery read-only dari navigasi/ack. Test native memakai port sintetis untuk rationale dan denied state. Ini belum membuktikan delivery FCM dari provider pada aplikasi foreground/background/killed, pembatasan OEM Samsung, atau APNs. Lihat hasil eksekusi pada handoff remediasi; jangan menyamakan source wiring dengan pengiriman nyata.

Referensi: [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent), [rilis WorkManager 2.12.0](https://developer.android.com/jetpack/androidx/releases/work#2.12.0), [FCM Android receive](https://firebase.google.com/docs/cloud-messaging/android/receive), [FCM token management](https://firebase.google.com/docs/cloud-messaging/manage-tokens).
