# Aturan engineering

Terapkan pada bagian yang diubah. **Wajib** menyatakan kebijakan kerja skill/repo, bukan kutipan persyaratan vendor atau sertifikasi production. **Default** dapat disesuaikan dengan alasan dan bukti. Aturan bersyarat tidak mewajibkan semua fitur/library dipasang. Instruksi pengguna serta batas produk dalam repo tetap menentukan cakupan.

Lihat [arsitektur](architecture.md), lalu panduan [Android](android.md), [iOS](ios.md), atau [Multiplatform](multiplatform.md) yang relevan. [Sumber](sources.md) memisahkan landasan platform dari pilihan engineering.

## R1. Kontrak dan visibilitas

**Wajib:** public API menjelaskan data, error, ownership, dan lifetime. UI menggunakan kontrak data/bisnis yang sesuai, bukan API client, SQL, atau DTO transport secara langsung. Publikasikan state untuk dibaca; perubahan dikendalikan pemiliknya. Pisahkan model hanya ketika makna atau boundary berbeda.

**Default:** visibilitas minimum dan dependency yang terlihat melalui constructor/factory. Jangan menutupi invariant yang belum jelas dengan Kotlin `!!`, Swift force unwrap, unsafe cast, atau tipe serba guna. Abstraksi baru, base ViewModel/repository, dan service locator memerlukan manfaat nyata.

## R2. Concurrency dan ownership pekerjaan

**Wajib:** pekerjaan async memiliki pemilik dan kebijakan pembatalan yang jelas; I/O serta komputasi berat tidak memblokir UI. Gunakan structured concurrency sesuai runtime. Jangan menjalankan side effect dari body Compose/SwiftUI yang bisa dievaluasi berulang.

Pertahankan Kotlin `CancellationException` dan Swift task cancellation; jangan mengubah pembatalan menjadi sukses atau error bisnis melalui catch-all. `runCatching`, `try?`, callback, dan bridge native perlu ditinjau sesuai semantiknya. Hentikan subscription/listener dan lepaskan resource saat owner selesai. Cegah respons lama menimpa state setelah query, route, atau akun berubah; pembatalan saja belum tentu menghentikan callback eksternal.

Dispatcher/clock atau executor boundary dibuat dapat dikendalikan ketika diperlukan pengujian. Panduan platform menjelaskan lifecycle coroutine, actor isolation, dan task yang digunakan.

## R3. Error, retry, dan transaksi

**Wajib ketika memakai remote service:** bedakan kegagalan koneksi, autentikasi, validasi, konflik, dan server sesuai kontrak. Pesan pengguna aman; diagnosis teknis disanitasi. Retry memiliki batas, backoff bila sesuai, dan semantik cancellation.

Timeout setelah submit penting dapat berarti hasil belum diketahui. Periksa status atau rekonsiliasi sebelum mengulang sesuai kontrak backend. Menonaktifkan double tap bukan jaminan transaksi tunggal; deduplication/idempotency memerlukan dukungan server. Koordinasikan refresh credential concurrent dan hindari retry autentikasi tanpa batas. Jangan menciptakan endpoint atau jaminan backend yang belum tersedia.

## R4. Data dan migrasi

**Wajib ketika menyimpan data:** tentukan sumber utama, freshness, invalidasi, serta perilaku logout/pergantian akun. Cache dan pekerjaan tertunda terikat pemiliknya. Data fake hanya untuk test/preview atau mode demo eksplisit; jangan mengubah error production menjadi sukses palsu.

Perubahan schema/protokol memerlukan kompatibilitas, migrasi dengan data lama yang representatif, serta penanganan kegagalan. Jangan menghapus data pengguna secara diam-diam. Antrean tulis offline memerlukan kontrak konflik, deduplication, dan pemulihan; offline bukan kewajiban semua fitur.

## R5. Keamanan dan privasi

**Wajib:** secret server, private key, signing credential, dan token sensitif tidak masuk source, resource, BuildConfig, version control, atau log. Environment variable saat build tidak membuat nilai dalam binary menjadi rahasia. Client ID, Firebase client config, dan Maps client key adalah konfigurasi terdistribusi; batasi key sesuai provider, application/bundle ID, sertifikat, serta API yang diperlukan.

Gunakan penyimpanan credential yang sesuai platform, TLS dengan validasi normal, minimisasi data, serta kebijakan backup/logout yang jelas. Jangan membuat kriptografi sendiri. Pinning bersyarat pada ancaman dan rencana rotasi/recovery.

Server memverifikasi akses, ownership, dan transaksi. Route, deep link, role UI, serta varian aplikasi bukan otorisasi. Jangan mencatat token, header autentikasi, atau PII dalam analytics/crash payload. Izin diminta sesuai kebutuhan, dengan jalur ditolak/dicabut. Gunakan [OWASP MASVS](https://mas.owasp.org/MASVS/) sebagai peta assessment, tanpa mengklaim audit telah selesai.

## R6. Desain dan aksesibilitas

**Wajib untuk UI production yang berubah:** ikuti acuan desain dan komponen/token repo. Penyimpangan atau konflik desain/aturan produk dijelaskan, bukan diselesaikan dengan preferensi visual sendiri.

Gunakan resource yang dapat dilokalkan, plural/format locale yang benar, dan semantics native yang sesuai. Periksa font besar, fokus, keyboard, insets/safe area, serta kontras pada konfigurasi terdampak; warna bukan satu-satunya penanda status. Ikon dekoratif tidak mengulang pembacaan. TalkBack/VoiceOver dan area sentuh mengikuti platform; screenshot saja tidak membuktikan aksesibilitas.

## R7. Dependency dan build

**Wajib:** gunakan toolchain dan dependency management repo yang dapat direproduksi: Gradle Wrapper/katalog versi untuk Android/KMP; konfigurasi Xcode dan kebijakan resolusi package repo untuk iOS. Dependency mendukung deployment target serta seluruh konsumen modul. Hindari versi dinamis atau pre-release tanpa kebutuhan dan evaluasi.

**Default:** API stabil, dependency minimum, dan visibilitas dependency minimum. `implementation` menjadi default Gradle; `api` untuk tipe yang memang diekspos pada kontrak. Periksa kompatibilitas Kotlin/Compose/AGP/Gradle/Xcode saat mengubah kombinasinya. Dokumentasi terbaru bukan instruksi upgrade otomatis.

## R8. Verifikasi perilaku

Pilih test yang membuktikan perubahan bisnis atau regresi berisiko. Utamakan test deterministik pada boundary: transisi state, error, mapping, cancellation, stale result, transaksi, atau migrasi sesuai dampak. Tambahkan integrasi/native/UI test ketika risiko tidak terwakili test lokal.

Gunakan data dan scheduler yang terkontrol saat diperlukan. Jangan mengandalkan jaringan production, urutan test, credential nyata, atau sleep sebagai sinkronisasi test deterministik. Perubahan visual ringan/prose dapat diverifikasi lewat render/review; hindari test yang hanya meniru implementasi dan target coverage universal. Detail bukti ada di [verification.md](verification.md).

## R9. Performa dan diagnosis

Klaim perbaikan performa memerlukan skenario, perangkat, build, data, baseline, dan hasil sesudah perubahan. Ukur startup, scrolling, memori, request, atau artifact yang relevan; jangan menetapkan SLO tanpa kebutuhan produk. Debug build dan simulator tidak selalu mewakili performa perangkat rilis.

Diagnosis production meminimalkan data dan memiliki konteks versi/error yang aman. Jangan memasang analytics/crash SDK hanya karena ada aturan diagnosis. Observability, retensi, dan akses mengikuti kemampuan serta kebijakan yang benar-benar tersedia.

## R10. Bukti dan kesiapan rilis

**Wajib:** jalankan build, analisis statis/lint, dan pengujian relevan untuk konsumen terdampak sesuai [matriks](verification.md). Jangan menghapus test, menurunkan gate, atau menambahkan suppression luas untuk memperoleh status hijau. Pengecualian harus sempit dan beralasan.

Sebelum rilis, periksa artifact release, signing, environment/provider, izin/privacy declaration, migrasi, dan alur penting yang terkait. Pemeriksaan belum berjalan ditulis `NOT_RUN`; `SKIPPED`/`NO-SOURCE` bukan test lulus. Panduan ini tidak membuktikan CI, branch protection, audit, atau kontrol arsitektur sudah aktif, dan tidak memberikan otorisasi baru untuk publish/deploy.
