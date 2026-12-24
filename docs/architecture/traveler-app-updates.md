# Kebijakan pembaruan Traveler

Keputusan produk: **backend menentukan pembaruan wajib; Google Play menawarkan pembaruan opsional**. Frame Android wajib update `135:2445` dan gagal membuka store `135:2533` menjadi acuan visual. UI gate menjaga komposisi/draft yang ada dan menahan Back; membuka store tidak otomatis menghapus kewajiban update.

## Status kontrak

Kontrak dikoordinasikan dengan chat backend “Buat struktur Go backend”. Proposal `0.1.0` tersimpan pada repo backend, branch lokal `feature/mobile-update-policy-contract`, commit `daf33ae8ae3de1044af6c680c2415cc5ae964e5e`, direktori `api/proposals/mobile-update-policy/`. Proposal belum dipush, belum menjadi endpoint runtime, dan belum memiliki minimum operasional. File utama: `openapi.json`, `schema.json`, `config.schema.json`, contoh, serta `VALIDATION.md`.

- Android: `GET /api/mobile/v1/app-update-policy/android`, query `application_id`, `environment`, `channel`, `version_code`, opsional `version_name`.
- iOS: `GET /api/mobile/v1/app-update-policy/ios`, query `application_id`, `environment`, `channel`, `version`, dan `build`. Backend membandingkan tuple integer versi rilis, lalu build; bukan perbandingan string leksikografis.
- Deployment `local`, `dev`, `staging`, atau `production` harus sesuai server. Nama deployment `dev` berbeda dari nama flavor Android `development`. Channel dikirim eksplisit dan tidak diturunkan otomatis dari flavor.
- Envelope sukses memuat `meta.request_id` ASCII 1–128 karakter (`[A-Za-z0-9._:-]`), `timestamp` Unix milliseconds int64, dan `code=OK`; `data` mengikat `target` dan `installed` ke binary yang diperiksa.
- Configured HTTP 200 memuat policy revision, `minimum_supported`, HTTPS `update_url`, `update_required`, alasan, waktu evaluasi/expiry dan TTL eksplisit 0–86400 detik. Android memakai `versionCode` untuk pembandingan.
- Unconfigured HTTP 200 memuat `policy=null`, `update_required=null`, alasan `policy_unconfigured`, TTL 0. Ini berbeda dari keputusan eksplisit bahwa minimum terpenuhi.
- Kegagalan policy HTTP 503 memakai RFC 9457 `APP_UPDATE_POLICY_UNAVAILABLE`, tanpa verdict dan **tanpa** `X-Floopel-Maintenance: system`. Pemeliharaan sistem global memakai sinyal terpisah tersebut.

Consumer Android memvalidasi target/installed, envelope, verdict vs minimum, batas body, waktu/TTL dan URL. Cache policy publik berada pada storage khusus, terpisah dari credential serta journal transaksi. Cache milik satu installed binary/target tidak berlaku untuk binary/environment/channel lain. iOS baru tercakup pada proposal kontrak; consumer native iOS belum diimplementasikan.

## Aktivasi dan keputusan yang masih menunggu

`FLOOPEL_<ENV>_APP_UPDATE_POLICY_ENABLED` default `false`. Bila diaktifkan, `..._APP_UPDATE_CHANNEL` dan `..._APP_UPDATE_POLICY_ENVIRONMENT` wajib eksplisit. Tidak ada nilai minimum versi yang diasumsikan atau diaktifkan oleh aplikasi.

Perilaku ketika policy belum ada/tidak dapat dibaca masih menunggu keputusan produk. Implementasi kandidat di balik flag mempertahankan kewajiban yang sudah valid ketika pembacaan berikutnya gagal/unconfigured; aplikasi tetap tersedia bila belum pernah memiliki kewajiban valid. Hanya respons configured yang mendukung versi terpasang dapat membuka gate. Ini **belum keputusan operasional**; jangan aktifkan flag hanya karena build/test lulus. Tidak ada stale grace yang diam-diam ditambahkan ke kontrak backend.

Aktivasi memerlukan keputusan fallback, sumber/nilai config server, implementasi endpoint dan uji integrasi Android/iOS. Proposal dan test fixture tidak menggantikannya.

## Google Play dan kegagalan store

Host Android meminta Play In-App Update bertipe FLEXIBLE. Tawaran dapat ditolak dan kegagalan Play pada APK sideload tidak memblokir login. Setelah unduhan selesai, pengguna memilih restart atau nanti. Jalur wajib membuka listing Play untuk package binary yang sedang berjalan; fallback HTTPS memakai listing yang sama. Package salah, ID ganda, non-HTTPS atau host lain ditolak. Jika handler Play dan browser sama-sama tidak ada, halaman menampilkan pemulihan sesuai Figma.

Test intent lokal tidak membuka store, mengunduh atau memasang pembaruan. Pengujian Play nyata memerlukan artifact/channel yang dimiliki akun uji. Lihat [Play In-App Updates](https://developer.android.com/guide/playcore/in-app-updates/kotlin-java).
