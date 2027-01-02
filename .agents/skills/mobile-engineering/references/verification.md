# Verifikasi menurut dampak

Pilih bukti yang dapat membedakan perilaku benar dari regresi. Nama task, scheme, destination, versi OS, dan runner mengikuti repo saat ini. Jangan menyalin perintah yang mengarah pada target yang tidak tersedia.

## V1. Matriks

| Perubahan | Pemeriksaan sesuai dampak |
| --- | --- |
| Prose, rules, metadata skill | Isi konsisten, frontmatter/YAML serta tautan valid; tanpa rebuild aplikasi |
| Android source/build | Build dan lint varian/aplikasi terdampak; test atau pemeriksaan UI/native sesuai risiko |
| Swift/SwiftUI/UIKit atau host iOS | Build scheme/target di Mac/Xcode; test dan pemeriksaan simulator/perangkat sesuai perubahan |
| KMP/common UI/model/kontrak | Build dan test konsumen Android; kompilasi framework serta host iOS di Mac; perilaku lintas platform terkait |
| Shared core/design system | Inventaris seluruh produk konsumen; periksa setiap aplikasi/platform yang terpengaruh |
| Adapter satu platform | Platform adapter, callback/izin/lifecycle/error; konsumen lain bila kontrak bersama berubah |
| State, repository, concurrency | Test deterministik pada transisi/error/cancellation/stale response atau race yang berubah |
| Sesi/transaksi | Akses, pergantian akun, hasil tak diketahui, submit/retry/idempotency sesuai kontrak; integrasi nyata bila boundary berubah |
| Data/schema/protokol | Kompatibilitas, migrasi data lama, kegagalan, dan pemulihan |
| Dependency/toolchain/modul | Matriks kompatibilitas serta build/analisis/test seluruh konsumen terdampak |
| Kandidat rilis | Bukti terkait di atas; artifact release, signing, environment, privacy/izin, serta alur penting di perangkat yang relevan |

Bug perilaku berisiko memerlukan test regresi yang berarti. Perubahan visual lokal yang ringan dapat memakai render/review tanpa test boilerplate. Jangan memperluas suite berulang ketika pemeriksaan terkait sudah lulus dan tidak ada perubahan atau risiko baru.

## V2. Android dan Gradle

Gunakan wrapper repo (`./gradlew` atau `.\gradlew.bat`). Periksa `projects` dan `:modul:tasks --all` untuk menemukan task yang nyata. Jalankan assemble/build, lint, dan test yang sesuai varian; jangan mengasumsikan semua modul memiliki `jvmTest` atau nama task Android yang sama.

Pada library Android-KMP, host/device tests memerlukan konfigurasi source set dan runner yang sesuai. Keberadaan task tidak membuktikan ada test source; lihat [plugin Android-KMP](https://developer.android.com/kotlin/multiplatform/plugin).

Pemeriksaan native menggunakan package/varian serta emulator/perangkat yang benar. Catat versi OS, ukuran/density/font, locale, dan kondisi penting ketika memengaruhi hasil. Untuk kendala mesin seperti temporary Java Windows, gunakan solusi repo tanpa menanam path pengguna ke build bersama.

## V3. iOS dan KMP pada Mac

Gunakan macOS/Xcode yang kompatibel. Temukan project/workspace, scheme, test plan, dan destination melalui konfigurasi repo serta `xcodebuild -list`/`-showdestinations` dengan argumen target yang sesuai.

- Build framework KMP target terkait melalui Gradle ketika berubah; nama task mengikuti framework/target yang tersedia.
- Build **host Swift/Xcode** juga: framework yang berhasil link belum membuktikan app, resource, bridge, atau konfigurasi host benar.
- Jalankan test KMP native, Swift Testing/XCTest, atau XCUITest yang tersedia dan sesuai perilaku. Jangan memigrasikan framework test hanya untuk perubahan kecil.
- Perubahan capability, APNs, signing/distribusi, atau performa membutuhkan lingkungan/perangkat tambahan yang sesuai. Simulator tidak membuktikan provisioning atau perilaku perangkat fisik.

Untuk direct integration, task embed/sign framework dipanggil dari build phase dengan environment Xcode, bukan sebagai pengganti build native secara sembarang. Lihat [integrasi Kotlin/Xcode](https://kotlinlang.org/docs/multiplatform/multiplatform-direct-integration.html).

Android yang berhasil, metadata, `allTests` yang melewati target, atau keberadaan source iOS di Windows tidak membuktikan iOS berhasil. Jika Mac tidak tersedia, catat gate iOS `NOT_RUN` dan lanjutkan pekerjaan lain yang tersedia.

## V4. Kekuatan bukti

| Bukti | Batasnya |
| --- | --- |
| Unit/host test dengan fake transport | Membuktikan logika/kontrak lokal, bukan akses backend/provider nyata |
| UI test fixture | Membuktikan UI dengan state fixture, bukan semua operasi backend |
| Build/debug launch | Membuktikan konfigurasi tersebut, bukan release/signing/store readiness |
| Recreation | Berbeda dari process death, restore setelah kill, dan perpindahan akun |
| Font yang disimulasikan di komponen | Berbeda dari font OS besar pada layar/alur penuh |
| Semantics/screenshot | Berbeda dari penggunaan TalkBack/VoiceOver dan hit target nyata |
| Push diterima/inbox terbuka | Belum membuktikan token refresh, logout, deep link, atau isolasi akun |
| Release profiling | Klaim tetap dibatasi perangkat, skenario, data, serta alat yang digunakan |

Gunakan test clock/scheduler untuk logika deterministik; delay demonstrasi manual tidak menjadi bukti sinkronisasi test. Provider/network test terpisah dari suite deterministik dan memakai lingkungan uji yang diizinkan.

## V5. Pelaporan

| Status | Makna |
| --- | --- |
| `PASS` | Pemeriksaan benar-benar berjalan dan memenuhi kriteria yang disebutkan |
| `FAIL` | Berjalan dan menemukan masalah |
| `NOT_RUN` | Relevan tetapi belum dijalankan; sebutkan alasan dan kebutuhan lanjut |
| `NOT_APPLICABLE` | Tidak sesuai dampak perubahan |

Pertahankan `SKIPPED`/`NO-SOURCE` sebagai keterangan eksekusi; jangan mengubahnya menjadi test lulus. Pisahkan build, lint/analisis, test perilaku, visual, integrasi backend/provider, keamanan, dan performa.

Bukti minimal: perintah/skenario, platform/konsumen, hasil, dan batas yang material. Laporkan warning yang relevan. Jangan mengklaim coverage, pipeline, audit, perangkat, atau release gate yang belum dijalankan. Verifikasi yang terhambat tidak membatalkan pekerjaan yang sudah tersedia, tetapi juga tidak menuntaskan gate rilis tersebut.
