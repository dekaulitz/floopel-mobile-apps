---
name: mobile-engineering
description: "Implement, refactor, or review Android Kotlin/Compose, iOS Swift/SwiftUI/UIKit, and Kotlin or Compose Multiplatform code, architecture, native integrations, and builds using platform guidance and repository standards."
---

# Mobile Engineering

Kerjakan perubahan mobile yang utuh, dapat ditinjau, dan memiliki bukti sesuai platform. Sesuaikan panduan dengan stack serta deployment target yang benar-benar dipakai. Skill ini tidak menetapkan status siap production hanya dari struktur folder atau build yang berhasil.

## Orientasi dan pemilihan referensi

Temukan root repo, lalu baca instruksi `AGENTS.md` yang berlaku. Periksa source, test, konfigurasi Gradle/katalog versi atau project/workspace Xcode dan Swift packages yang terkait. Jangan mengasumsikan backend, library, target, atau runner test sudah tersedia.

| Dampak pekerjaan | Referensi yang dibaca |
| --- | --- |
| Source, bug, atau code review | Bagian relevan [engineering-rules.md](references/engineering-rules.md) dan matriks [verification.md](references/verification.md) |
| Modul, state, navigation, repository, atau kontrak platform | [architecture.md](references/architecture.md) |
| Android, Compose Android, SDK/izin Android | [android.md](references/android.md) |
| Swift, SwiftUI, UIKit, SDK/izin iOS, atau host iOS | [ios.md](references/ios.md) |
| KMP, Compose Multiplatform, source set, atau bridge Kotlin–Swift | [multiplatform.md](references/multiplatform.md), ditambah panduan platform yang terdampak |
| Dependency/toolchain baru atau alasan keputusan | [sources.md](references/sources.md), lalu dokumentasi resmi versi yang digunakan |
| Prose atau metadata skill saja | Periksa konsistensi isi, metadata, dan tautan; tidak perlu runtime aplikasi |

Muat hanya referensi yang relevan. Nama produk, application/bundle ID, kewajiban login, environment, acuan Figma, dan batas distribusi mengikuti repo. Jangan menanam path komputer, credential, atau status implementasi proyek di skill ini.

## Alur kerja

1. Tetapkan perilaku yang diminta, platform/konsumen terdampak, dan pemicu bug. Periksa implementasi yang ada sebelum mengubah pola arsitektur.
2. Tentukan pemilik state, sumber data utama, lifetime pekerjaan async, dan boundary platform. Untuk perubahan arsitektur, jelaskan arah dependensi serta konsekuensi migrasinya; catat keputusan besar sesuai proses repo.
3. Implementasikan perubahan dalam cakupan tugas. Pertahankan SwiftUI/UIKit/Compose serta pola DI/navigation yang sesuai di repo. Domain layer, use case, protokol, atau modul baru memerlukan manfaat nyata.
4. Pada alur async, modelkan loading, konten/empty, error, cancellation, retry, dan respons lama sesuai kebutuhan. Pergantian akun/route tidak boleh menerima hasil milik pemilik sebelumnya. Timeout operasi tulis penting dapat berarti hasil belum diketahui.
5. Verifikasi sesuai dampak dengan runner yang nyata. Shared code memerlukan bukti dari konsumennya; Android atau metadata tidak membuktikan iOS. Jika Mac/perangkat/provider tidak tersedia, lanjutkan pekerjaan yang bisa dilakukan dan catat pemeriksaan terkait sebagai `NOT_RUN`.
6. Tinjau kontrak publik, akses data, privasi, desain, serta dokumentasi. Laporkan perubahan, alasan, hasil yang benar-benar dijalankan, dan batas bukti.

## Kalibrasi cakupan

| Permintaan | Penerapan |
| --- | --- |
| Perbaiki focus/keyboard Compose Android | Periksa state, effect, insets/IME dan lifecycle Android; jangan migrasikan seluruh navigation |
| Tambah layar SwiftUI | Gunakan ownership model sesuai deployment target dan stack yang ada; tidak otomatis menambah KMP atau ViewModel |
| Ubah repository/komponen KMP | Periksa seluruh konsumen yang terdampak serta bridge/lifecycle native; verifikasi iOS melalui Mac/Xcode |
| Ubah konfigurasi login/push/maps | Pisahkan identitas tiap environment, konfigurasi client dan secret server; uji integrasi native yang berubah |
| Rename skill atau koreksi dokumentasi | Validasi metadata, referensi, dan pemilihan workflow; tanpa rebuild aplikasi |

Untuk review, laporkan masalah perilaku atau boundary dengan lokasi kode dan akibat yang konkret. Bedakan rekomendasi vendor, kebijakan repo, dan bukti eksekusi; jangan mengklaim audit keamanan, performa, atau kesiapan rilis yang belum diperiksa.
