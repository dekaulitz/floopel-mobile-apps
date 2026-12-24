# Tautan publik Traveler

Native host Android memasukkan `FLOOPEL_<ENV>_PUBLIC_WEB_ORIGIN` melalui BuildConfig. Origin API tetap khusus HTTP API; URL JSON API bukan tujuan berbagi. Development dan production memakai origin eksplisit masing-masing, tanpa fallback. Namespace stabil; application ID development `com.floopel.traveler.dev`, production `com.floopel.traveler`.

`TravelerPublicLinks` membentuk dan memvalidasi URL HTTPS dengan locale `id`/`en` serta satu segmen identitas yang di-encode sekali:

| Konten | Path web | Identitas |
| --- | --- | --- |
| Open Trip | `/{locale}/open-trips/{id}` | ID Open Trip publik |
| Spot | `/{locale}/spots/{slug}` | Slug proyeksi Spot |
| Quest | `/{locale}/quests/{slug}` | Slug proyeksi Quest |
| Profil | `/{locale}/u/{username}` | Handle tanpa `@` |
| Itinerary terbit | `/{locale}/public-itineraries/{slug}` | Slug publikasi |

Acuan route adalah Web Traveler di `dekaulitz/com.github.floopel.prjct`. `/trips/{id}` adalah reader anggota dan tidak dipakai sebagai URL Open Trip publik. Tautan itinerary privat dari API adalah bearer URL terpisah; parser ini tidak membukanya sebagai publikasi dan tidak mencatatnya. Parameter aksi tidak menjadi mutasi dari App Links.

Manifest mendaftarkan VIEW/DEFAULT/BROWSABLE dengan `autoVerify` hanya pada host environment dan prefix publik di atas. MainActivity menangani cold launch dan `onNewIntent`; link menunggu pemulihan sesi, onboarding/persetujuan dan recovery operasi. Traveler tetap wajib login. Konsumsi link hanya membuka reader, tanpa mengajukan, menerima undangan, mengambil Quest atau menandai notifikasi dibaca. Detail Spot/Quest menyimpan ID otoritatif hasil lookup slug untuk aksi berikutnya.

Web harus melayani `https://<host>/.well-known/assetlinks.json` tanpa login atau redirect, berisi package environment dan SHA-256 sertifikat signing APK yang sesungguhnya. APK distribusi Play memerlukan sertifikat **Play App Signing**, bukan sekadar upload key. Web fallback tetap harus melayani halaman publik ketika aplikasi tidak terpasang. File asosiasi, parser URI, resolver Android dan halaman web merupakan pemeriksaan berbeda.

Implementasi Web pada checkout `feature/mobile-public-sharing` menambah reader Open Trip anonymous/view-only melalui `GET /api/apps/v1/open-trips/{trip_id}`. Reader tidak mengambil working itinerary atau roster. Production memerlukan deployment reader beserta variabel server `TRAVELER_ANDROID_APP_ID` dan `TRAVELER_ANDROID_SHA256_CERT_FINGERPRINTS` pada Web Traveler. Variabel terakhir menerima SHA-256 bertitik dua, dipisahkan koma bila beberapa sertifikat distribusi sah. Sertifikat bersifat publik; password keystore dan private key tidak dikirim ke web.

Verifikasi lokal menggunakan Gradle Wrapper, host regression, Compose Android instrumentation, public HTTP fallback dan `pm verify-app-links --re-verify`. Jangan memakai `pm set-app-links` sebagai bukti verifikasi domain. Hasil aktual, URL tunnel sementara, revision source dan batas production/iOS dicatat pada laporan handoff audit.

Rujukan: [Android App Links](https://developer.android.com/training/app-links/about), [Digital Asset Links](https://developer.android.com/training/app-links/configure-assetlinks), dan [verifikasi domain](https://developer.android.com/training/app-links/verify-applinks).
