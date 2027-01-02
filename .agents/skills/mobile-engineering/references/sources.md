# Referensi resmi dan alasan keputusan

Panduan diperbarui pada **14 November 2026** dengan dokumentasi primer Android, Apple/Swift, Kotlin, serta OWASP. Periksa kembali ketersediaan API dan kompatibilitas untuk versi repo saat perubahan dilakukan. Nomor versi contoh, status library, atau aturan distribusi pada halaman sumber dapat berubah.

Skill ini adalah sintesis engineering, bukan salinan standar vendor atau bukti production readiness. Kata wajib pada aturan merupakan kebijakan kerja yang diadopsi; detail produk, environment, dan acuan desain ditetapkan repo.

## Android

| Sumber | Dasar yang digunakan |
| --- | --- |
| [Architecture recommendations](https://developer.android.com/topic/architecture/recommendations) | UI/data boundary dan state yang terkelola; domain/use case disesuaikan kompleksitas, bukan lapisan wajib semua screen |
| [Common modularization patterns](https://developer.android.com/topic/modularization/patterns) | Batas app/feature/shared berdasarkan tanggung jawab dan dependency |
| [Save UI state in Compose](https://developer.android.com/develop/ui/compose/state-saving) | Ownership dan pemulihan state kecil; saved state berbeda dari persistence data bisnis |
| [Compose side effects](https://developer.android.com/develop/ui/compose/side-effects) | Effect memiliki key, lifecycle, dan cleanup; body composable dapat dievaluasi ulang |
| [Coroutines best practices](https://developer.android.com/kotlin/coroutines/coroutines-best-practices) dan [StateFlow/SharedFlow](https://developer.android.com/kotlin/flow/stateflow-and-sharedflow) | Main safety, scope, cancellation, dan collection lifecycle Android |
| [Accessibility defaults](https://developer.android.com/develop/ui/compose/accessibility/api-defaults) | Semantics serta area sentuh yang berbeda dari ukuran gambar |
| [Persistent background work](https://developer.android.com/develop/background-work/background-tasks/persistent) | Scheduler untuk persistent work; berbeda dari pekerjaan screen |
| [Android Keystore](https://developer.android.com/privacy-and-security/keystore) | Perlindungan dan penggunaan material kunci |
| [Offline-first data layer](https://developer.android.com/topic/architecture/data-layer/offline-first) | Sumber data, sinkronisasi, dan konflik ketika fitur memerlukan offline |

## Apple dan Swift

| Sumber | Dasar yang digunakan |
| --- | --- |
| [Managing model data](https://developer.apple.com/documentation/swiftui/managing-model-data-in-your-app) | Ownership serta observasi model SwiftUI, dengan batas ketersediaan Observation |
| [MainActor](https://developer.apple.com/documentation/swift/mainactor) dan [Sendable](https://developer.apple.com/documentation/swift/sendable) | Isolasi state UI dan data yang melintasi concurrency boundary |
| [SwiftUI task](https://developer.apple.com/documentation/swiftui/view/task(id:priority:_:)) | Task terikat view/input dan cancellation; tidak menjamin transaksi sekali |
| [Xcode build settings](https://developer.apple.com/documentation/xcode/build-settings-reference) | Language mode dan concurrency settings perlu diperiksa sesuai toolchain, bukan diasumsikan seragam |
| [Accessibility](https://developer.apple.com/design/human-interface-guidelines/accessibility) dan [UI Design Tips](https://developer.apple.com/design/tips/) | Dynamic Type, interaksi yang dapat diakses, dan area kontrol iOS |
| [Keychain services](https://developer.apple.com/documentation/security/keychain-services) | Penyimpanan credential kecil dengan policy akses platform |
| [Privacy manifest files](https://developer.apple.com/documentation/bundleresources/privacy-manifest-files) | Deklarasi data/API terkait app dan SDK; manifest bukan pengganti assessment privacy |
| [Swift Testing](https://developer.apple.com/documentation/testing) | Pilihan test Swift sesuai toolchain; keberadaannya tidak mewajibkan migrasi dari XCTest |

## Multiplatform dan keamanan

| Sumber | Dasar yang digunakan |
| --- | --- |
| [Source set hierarchy](https://kotlinlang.org/docs/multiplatform/multiplatform-hierarchy.html) | Ketersediaan API mengikuti seluruh target source set |
| [Android-KMP plugin](https://developer.android.com/kotlin/multiplatform/plugin) | Peran library/app serta konfigurasi host/device tests |
| [KMP compatibility guide](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) dan [Compose versions](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html) | Kombinasi toolchain/platform diperiksa sebelum upgrade |
| [Multiplatform ViewModel](https://kotlinlang.org/docs/multiplatform/compose-viewmodel.html) dan [Lifecycle](https://kotlinlang.org/docs/multiplatform/compose-lifecycle.html) | Ownership state/lifecycle bersama dengan pemetaan native |
| [Compose–SwiftUI integration](https://kotlinlang.org/docs/multiplatform/compose-swiftui-integration.html) | Embedding UI melalui boundary native yang sesuai |
| [Kotlin–Swift/Objective-C interop](https://kotlinlang.org/docs/native-objc-interop.html) | Bentuk API export, exception, dan suspend boundary |
| [Kotlin/Xcode direct integration](https://kotlinlang.org/docs/multiplatform/multiplatform-direct-integration.html) dan [KMP tests](https://kotlinlang.org/docs/multiplatform/multiplatform-run-tests.html) | Framework, host native, dan runner test membutuhkan lingkungan yang sesuai |
| [OWASP MASVS](https://mas.owasp.org/MASVS/) | Peta pemeriksaan storage, crypto, auth, network, platform, code, serta privacy |

## Kenapa aturan dibentuk seperti ini

| Pilihan engineering | Alasan dan batas |
| --- | --- |
| Satu entry point, referensi Android/iOS/KMP terpisah | Aturan umum konsisten dan konteks platform dimuat hanya saat dibutuhkan; tidak memaksakan KMP pada aplikasi native |
| Batas produk berada di instruksi repo | Nama skill dapat digunakan ulang tanpa menghilangkan application ID, login, environment, atau acuan Figma proyek |
| Ownership dan dependency boundary lebih utama daripada nama pola | State, lifetime, dan pengujian tetap jelas tanpa membuat ViewModel, protocol, use case, atau modul kosong untuk setiap tipe |
| Kebijakan retry/hasil tak diketahui mengikuti backend | UI tidak dapat menjamin transaksi tunggal sendiri; kontrak idempotency dan rekonsiliasi merupakan keputusan produk/backend |
| State sensitif terpisah per akun/environment | Logout, respons terlambat, atau konfigurasi provider yang salah tidak boleh mengalirkan data/aksi ke pemilik lain |
| Visual bersama dengan pemeriksaan native | Reuse UI tidak membuktikan IME, safe area, aksesibilitas, atau lifecycle kedua platform |
| Bukti mengikuti dampak perubahan | Menghindari rebuild tanpa manfaat sambil mempertahankan gate native; fake, debug, simulator, dan provider nyata membuktikan hal berbeda |

Kriteria ADR, ID aturan, pemilihan boundary, gate rilis, serta perilaku transaksi adalah sintesis kebijakan engineering. Sumber vendor mendukung landasan; tidak menetapkan semua keputusan tersebut secara literal. Tidak ada angka coverage, SLO, jumlah modul, atau klaim audit universal dalam skill ini.
