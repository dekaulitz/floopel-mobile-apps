# Environment aplikasi Floopel

Android memakai dimension `environment` dengan flavor `development` dan `production`. Namespace tetap stabil; application ID serta penyimpanan instalasi berbeda. Konfigurasi mengikuti [Android build variants](https://developer.android.com/build/build-variants). Library KMP tetap satu; native host memasukkan konfigurasi runtime.

| Produk | Development | Production |
| --- | --- | --- |
| Traveler | `com.floopel.traveler.dev` / Floopel Traveler Dev | `com.floopel.traveler` / Floopel Traveler |
| Partner | `com.floopel.partner.dev` / Floopel Partner Dev | `com.floopel.partner` / Floopel Partner |

Template: [development](development.env.example) dan [production](production.env.example). Copy ke nama yang berakhiran `.env` jika perlu; file lokal tersebut diabaikan Git. Gradle membaca **environment proses**, bukan otomatis memuat file `.env`. Export melalui shell atau secret/environment CI. Ubah nilai lalu build ulang APK; nilai client bukan dibaca dari environment komputer ketika APK berjalan di Android.

Untuk PowerShell, salin template, isi nilai lokal, lalu impor melalui helper yang tidak mengeksekusi isi file dan tidak mencetak nilainya:

```powershell
Copy-Item config/environments/development.env.example config/environments/development.env
# Edit development.env, lalu jalankan dari shell yang akan menjalankan Gradle:
.\tools\config\import-mobile-environment.ps1 -Environment development
.\gradlew.bat :apps:android:traveler:assembleDevelopmentDebug
```

Untuk production gunakan `production.env.example`, `production.env` dan `-Environment production`. Jangan menjalankan `Copy-Item` kembali pada file yang sudah diisi. Format helper adalah `KEY=value`, komentar satu baris diawali `#`, dengan kutip tunggal/ganda opsional. Nilai diperlakukan literal: tidak ada ekspansi `$VAR`, escape shell atau komentar di akhir nilai. Helper menolak variabel environment lain dan nama duplikat sebelum mengubah environment proses. Menjalankannya lewat proses PowerShell baru tidak mengekspor nilai kembali ke shell induk; gunakan shell yang sama atau mekanisme environment/secret CI.

```powershell
$env:FLOOPEL_DEVELOPMENT_API_ORIGIN = 'https://your-development-tunnel.ngrok-free.dev'
.\gradlew.bat :apps:android:traveler:installDevelopmentDebug

$env:FLOOPEL_PRODUCTION_API_ORIGIN = 'https://your-approved-production-api.example'
.\gradlew.bat :apps:android:traveler:assembleProductionDebug
```

Origin contoh di atas bukan endpoint Floopel yang diasumsikan tersedia. Production tidak memakai fallback development. Build production Traveler memerlukan origin API dan web publik HTTPS, Google server client ID, Maps API key, dan path client JSON Firebase production yang eksplisit. Production release kedua produk juga mensyaratkan empat nilai signing produknya. Nilai template tidak membuat project cloud, key, ataupun konfigurasi store/signing sungguhan.

Jalankan tunnel development untuk API dengan inspeksi HTTP dimatikan agar kredensial dan koordinat lokasi tidak masuk ke rekaman agen.

```powershell
ngrok http --url=https://your-development-tunnel.ngrok-free.dev --inspect=false 8080
```

Gunakan path absolut untuk `KEYSTORE_FILE` dan file konfigurasi provider. Build `productionDebug` tetap memakai debug signing Android; hanya `productionRelease` yang memakai signing production. Jangan mendistribusikan artifact debug sebagai rilis store.

## Konfigurasi yang sudah dikonsumsi

Ganti `<ENV>` dengan `DEVELOPMENT` atau `PRODUCTION`.

| Environment variable | Pemakaian | Status jika kosong |
| --- | --- | --- |
| `FLOOPEL_<ENV>_API_ORIGIN` | Origin API Traveler | Development memakai emulator loopback; production gagal sebelum build |
| `FLOOPEL_<ENV>_PUBLIC_WEB_ORIGIN` | URL berbagi publik dan host Android App Links; terpisah dari origin API | Development: aksi berbagi publik dinonaktifkan; production: build ditolak |
| `FLOOPEL_<ENV>_GOOGLE_SERVER_CLIENT_ID` | Google Sign-In, public Web/server client identifier | Development: Google Sign-In tidak tersedia; production: build ditolak |
| `FLOOPEL_<ENV>_PLAY_CLOUD_PROJECT_NUMBER` | Play Integrity, project number publik | `0`: eksekusi Quest belum dikonfigurasi |
| `FLOOPEL_<ENV>_GOOGLE_MAPS_API_KEY` | Metadata API key Maps SDK Android Traveler | Development: Maps belum dikonfigurasi; production: build ditolak |
| `FLOOPEL_<ENV>_GOOGLE_SERVICES_JSON` | Path client JSON Firebase Android Traveler; menghasilkan resource melalui Google services plugin | Development API-only diperbolehkan jika kedua path Firebase tidak diset; production: build ditolak |
| `FLOOPEL_<ENV>_APP_UPDATE_POLICY_ENABLED` | Mengaktifkan consumer proposal minimum versi backend | `false`; endpoint/config operasional belum diaktifkan |
| `FLOOPEL_<ENV>_APP_UPDATE_CHANNEL` | Channel distribusi eksplisit untuk policy; bukan nama flavor | Wajib bila policy diaktifkan; tidak ada fallback |
| `FLOOPEL_<ENV>_APP_UPDATE_POLICY_ENVIRONMENT` | Deployment backend untuk query policy | Wajib bila diaktifkan: flavor development menerima `local`/`dev`/`staging`, production hanya `production` |
| `FLOOPEL_TRAVELER_VERSION_CODE` / `VERSION_NAME` | Versi aplikasi Traveler | `1` / `0.1.0` |
| `FLOOPEL_PARTNER_VERSION_CODE` / `VERSION_NAME` | Versi aplikasi Partner | `1` / `0.1.0` |
| `FLOOPEL_<PRODUCT>_PRODUCTION_KEYSTORE_FILE` | File signing, `PRODUCT=TRAVELER/PARTNER` | Production release ditolak |
| `FLOOPEL_<PRODUCT>_PRODUCTION_KEYSTORE_PASSWORD` | Password keystore | Production release ditolak |
| `FLOOPEL_<PRODUCT>_PRODUCTION_KEY_ALIAS` | Alias key | Production release ditolak |
| `FLOOPEL_<PRODUCT>_PRODUCTION_KEY_PASSWORD` | Password key | Production release ditolak |

API/provider juga dapat diisi dengan properti Gradle spesifik environment: `floopelDevelopmentApiOrigin`, `floopelProductionApiOrigin`, `floopelDevelopmentGoogleServerClientId`, `floopelProductionGoogleServerClientId`, `floopelDevelopmentPlayCloudProjectNumber`, `floopelProductionPlayCloudProjectNumber`. Prioritas: properti spesifik → environment variable spesifik → default development. Properti lama `floopelApiOrigin`, `floopelGoogleServerClientId`, `floopelPlayCloudProjectNumber` menjadi fallback **development saja**.

Google/Integrity harus terdaftar untuk package dan signature flavor yang tepat. Package `.dev` memerlukan registrasi tersendiri. Identifier client/API origin dapat terlihat dalam APK. Password signing, credential backend, token akun, private key dan service-account JSON tidak menjadi BuildConfig/resource.

Firebase/Maps juga mendukung properti Gradle spesifik `floopelDevelopmentGoogleServicesJson`, `floopelProductionGoogleServicesJson`, `floopelDevelopmentGoogleMapsApiKey`, dan `floopelProductionGoogleMapsApiKey`, dengan prioritas atas environment variable pasangannya.

Web publik memakai properti `floopelDevelopmentPublicWebOrigin` / `floopelProductionPublicWebOrigin`, lalu environment variable pasangannya. Tidak ada fallback antar-environment. Path kanonis serta prasyarat asosiasi domain/signing dijelaskan pada [tautan publik Traveler](../../docs/architecture/traveler-public-links.md). Mengisi origin tidak menerbitkan halaman web atau memverifikasi domain secara otomatis.

Google services plugin hanya diaktifkan bila salah satu path client JSON diberikan. Ketika aktif, setiap varian yang dibangun hanya mencari file environment-nya sendiri; file generik di root modul tidak menjadi fallback. Validator menolak service-account JSON, package yang berbeda, app ID/project number yang tidak cocok, client API key yang hilang, serta Web client ID yang tidak tercantum pada client Firebase terpilih. Unduh ulang client JSON setelah mengatur OAuth di console.

Firebase diinisialisasi oleh host Android hanya ketika varian memiliki konfigurasi eksplisit yang lolos validasi. Auto-init FCM default dinonaktifkan; adapter native mengaktifkannya setelah sesi dan izin notifikasi memenuhi syarat. Permission, registrasi/rotasi token, binding akun, disable sebelum logout, penerimaan data-only dan validasi tap sudah dihubungkan. [Kontrak notifikasi perangkat](../../docs/architecture/traveler-device-notifications.md) membedakan implementasi, pengujian fixture dan delivery provider nyata yang belum diuji. Tidak ada service-account atau token perangkat di environment client. Explorer serta Detail Spot/Lokasi memakai Maps SDK Android melalui renderer native; [kontrak dan verifikasi peta](../../docs/architecture/traveler-maps.md) menjelaskan batas platform dan sumber datanya.

Kebijakan minimum versi tetap opt-in sampai API backend dan keputusan fallback tersedia. [Kontrak pembaruan aplikasi](../../docs/architecture/traveler-app-updates.md) mencatat proposal Android/iOS, pemisahan wajib dari backend dan tawaran opsional Google Play. Mengisi flag tidak menerapkan API atau menetapkan minimum versi pada backend.

Kebutuhan Maps Traveler adalah peta dasar dengan marker koordinat dari data Floopel, tanpa POI Google. Batasi key setiap environment ke **Maps SDK for Android** dan pasangan package/SHA-1 aplikasi tersebut. Places, Geocoding, Routes, dan Street View API tidak diperlukan untuk cakupan ini. Renderer memakai map type `normal`, menyembunyikan `poi` dan `transit`, menonaktifkan indoor/buildings/map toolbar, serta hanya menangani klik marker milik aplikasi. Menonaktifkan Places API saja tidak menyembunyikan POI pada basemap. Rujukan: [menyembunyikan fitur peta](https://developers.google.com/maps/documentation/android-sdk/hiding-features).

## Konfigurasi yang disiapkan untuk integrasi berikutnya

| Variable template | Kebutuhan | Status implementasi |
| --- | --- | --- |
| `FLOOPEL_<ENV>_IOS_GOOGLE_CLIENT_ID` | OAuth client ID khusus aplikasi iOS | Disiapkan; adapter Sign-In dan URL scheme iOS belum dihubungkan |
| `FLOOPEL_<ENV>_IOS_GOOGLE_SERVICE_INFO_PLIST` | Path konfigurasi client Firebase iOS | Disiapkan; binding Xcode/FCM/APNs belum dihubungkan |
| `FLOOPEL_<ENV>_IOS_GOOGLE_MAPS_API_KEY` | Key Maps khusus bundle ID iOS | Disiapkan; peta ditunda, belum dikonsumsi |

Mengisi variabel yang dicadangkan tidak otomatis mengaktifkan SDK/tautan publik. Saat integrasinya dikerjakan, konsumsi build/runtime, pembatasan key, binding app ID dan test provider harus ditambahkan. Inbox in-app tetap terpisah dari izin/delivery push. Template ini tidak menambahkan Sentry atau analytics.

Pemeriksaan regresi konfigurasi dapat dijalankan dengan `python tools/config/test-google-provider-config.py`. Script membuat client JSON sintetis di `.gradle/google-provider-validation` lalu menjalankan task validasi Gradle untuk kasus valid, isolasi varian, input hilang/salah, dan credential server yang salah tempat. Ini pemeriksaan build dengan fixture, bukan bukti login Google, Maps, FCM nyata, atau enforcement CI.

## Environment iOS Traveler

Scheme `FloopelTraveler` menggunakan konfigurasi Xcode berikut. Setelan build ini dibaca dari `Info.plist` saat aplikasi berjalan.

| Konfigurasi Xcode | Bundle ID | Host API |
| --- | --- | --- |
| Debug | `com.floopel.traveler.dev` | Diisi per pengembang atau CI |
| Release | `com.floopel.traveler` | `api.floopel.com` |

Isi `FLOOPEL_IOS_API_HOST` dengan nama host HTTPS, misalnya domain tunnel development. Aksi berbagi tautan kanonis memakai `FLOOPEL_IOS_PUBLIC_WEB_HOST`. Gunakan nama host saja tanpa skema, port, atau path. Untuk Debug, masukkan build setting di `apps/ios/traveler/Configuration/Development.local.xcconfig` yang diabaikan Git. CI dapat meneruskannya sebagai build setting `xcodebuild`. Jika host API kosong atau salah format, aplikasi menampilkan status konfigurasi.

Host memakai Keychain berdasarkan bundle ID dan origin API untuk menyimpan refresh credential dan catatan pemulihan transaksi. Item hanya tersedia di perangkat yang sama saat perangkat tidak terkunci. Jika sistem mempertahankan item setelah instalasi ulang, pemulihan sesi tetap memvalidasi credential ke server. UserDefaults menyimpan progres pengenalan lokal dengan alasan `CA92.1` di privacy manifest. [Apple Keychain accessibility](https://developer.apple.com/documentation/security/ksecattraccessiblewhenunlockedthisdeviceonly) · [Apple required reason API](https://developer.apple.com/documentation/technotes/tn3183-adding-required-reason-api-entries-to-your-privacy-manifest).

Google Login, Firebase/APNs, Maps, penandatanganan, dan penerimaan universal link iOS masih memerlukan integrasi dan verifikasi native masing-masing. APNs authentication key/certificate berada pada Firebase atau backend. Build dan pemeriksaan simulator iOS berstatus `NOT_RUN` di Windows.

Registrasi provider memerlukan langkah di console: project Firebase terpisah untuk development/production, app Android dengan package flavor yang tepat, dan SHA certificate debug/release/Play App Signing yang digunakan distribusinya. Google Sign-In memakai server client ID bertipe Web untuk audience backend; client Android didaftarkan dengan package/SHA. Maps key dibatasi ke aplikasi Android dan API yang diperlukan. `google-services.json` berisi konfigurasi client; private key service account untuk pengiriman FCM tetap di server. Rujukan: [Firebase per environment](https://firebase.google.com/docs/projects/multiprojects), [setup Android Firebase](https://firebase.google.com/docs/android/setup), [Maps API key restrictions](https://developers.google.com/maps/documentation/android-sdk/get-api-key), dan [FCM HTTP v1](https://firebase.google.com/docs/cloud-messaging/send/v1-api).

Backend tetap memiliki environment tersendiri untuk database, token/signing sesi, OAuth verification, FCM HTTP v1/service account dan pipeline media. Nilai server tidak disalin ke template mobile. Integrasi backend mengacu ke `.env.example` dan config service yang sesuai; template mobile tidak mengganti konfigurasi backend yang sedang berjalan.

Nama berikut telah dicocokkan dengan `.env.example` dan loader `internal/infrastructure/config/config.go` service lokal; isi dan lifecycle-nya dikelola pada backend per environment:

| Fitur | Environment backend terkait |
| --- | --- |
| Google native/web | `GOOGLE_ANDROID_SERVER_CLIENT_ID`, `GOOGLE_CLIENT_ID`; flow OAuth web memakai `GOOGLE_OAUTH_CLIENT_SECRET` dan `GOOGLE_OAUTH_REDIRECT_URI` |
| FCM HTTP v1 | `FCM_PROJECT_ID`, `GOOGLE_APPLICATION_CREDENTIALS` (file service account server) |
| Quest Android / Play Integrity | `QUEST_ANDROID_PACKAGE`, `QUEST_ANDROID_CERTIFICATE_DIGESTS`, `QUEST_PLAY_SERVICE_ACCOUNT`; `QUEST_ANDROID_LOCAL_EXECUTION` khusus lokal sesuai validasi backend |
| Quest iOS / App Attest | `QUEST_IOS_APP_ID`, `QUEST_IOS_VERSIONS` |
| Aktivasi akun, OTP dan pemulihan akun lewat email | `EMAIL_PROVIDER`, `EMAIL_FROM`, `RESEND_API_KEY`, `RESEND_WEBHOOK_SECRET`, `EMAIL_LINK_ALLOWED_HOSTS`; provider `log` hanya untuk lokal |
| Media avatar/cover/Trip | `MEDIA_STORE_PROVIDER`, `MEDIA_STORE_DIR`, `MEDIA_BASE_URL`, `MEDIA_WORKER_ENABLED`, `MEDIA_WORKER_POLL_MS`, `MEDIA_VIPS_EXECUTABLE`; provider Supabase memakai `SUPABASE_URL`, `SUPABASE_SERVICE_KEY`, `SUPABASE_BUCKET`, `SUPABASE_PUBLIC_BUCKET` |
| Origin web / tautan email | `TRAVELER_WEB_BASE_URL`, `ADMIN_CONSOLE_BASE_URL`, `TRAVELER_DEFAULT_LOCALE`, `CORS_ALLOWED_ORIGINS` |
| Sesi, data akun dan penyimpanan | `POSTGRES_DSN`, `REDIS_ADDR`, `REDIS_PASSWORD`, `REDIS_DB`, `JWT_ES256_PRIVATE_KEY`, `JWT_ES256_PUBLIC_KEYS`, `ENC_KEY`, `BLIND_INDEX_PEPPER` |
| Penghapusan akun dan arsip privasi | `ACCOUNT_ERASURE_ARCHIVE_PROVIDER`, `ACCOUNT_ERASURE_ARCHIVE_DIRECTORY`, `ACCOUNT_ERASURE_ARCHIVE_SUPABASE_BUCKET`, `ACCOUNT_ERASURE_ARCHIVE_KEY`, `ACCOUNT_ERASURE_ARCHIVE_KEY_VERSION`, `ACCOUNT_ERASURE_GRACE_DAYS`, `EVENT_PRIVACY_POSTGRES_DSN` |
| Pekerja notifikasi / media / event | `BACKGROUND_WORKERS_DISABLED`, `OUTBOX_POLL_MS`, `OUTBOX_BATCH_SIZE`, `OUTBOX_MAX_ATTEMPTS`, `OUTBOX_RETRY_BASE_MS`, `OUTBOX_RETRY_MAX_MS`, `CONSUMER_POLL_MS`, `CONSUMER_BATCH_SIZE` |

Fitur itinerary, publikasi, admission Trip, Quest, profil dan inbox memakai origin API yang sama; tidak diperlukan credential per fitur di aplikasi. URL upload/hasil media berasal dari API. Database, worker dan private key Firebase/OAuth tetap berada pada service, bukan environment client APK. Daftar ini memetakan fitur mobile ke konfigurasi backend, bukan pengganti seluruh konfigurasi operasional service. Secret backend mendukung mekanisme `*_FILE` yang ada pada loader service; jangan memasukkan file secret atau nilainya ke template mobile.
