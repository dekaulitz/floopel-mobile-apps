# Kotlin dan Compose Multiplatform

Gunakan ketika perubahan benar-benar menyentuh KMP/Compose bersama atau host-nya. Membagikan domain/data saja, sebagian UI, atau seluruh UI adalah pilihan arsitektur repo; skill tidak mewajibkan migrasi ke shared UI.

## Source set dan dependency

Periksa target dan hierarchy yang tersedia. `commonMain` hanya memakai API/dependency yang didukung seluruh target konsumennya. Android/Java-only serta UIKit tidak masuk kontrak common. Adapter berada di source set platform atau host; domain tetap bebas framework UI/platform.

Gunakan hierarchy default bila sesuai, dan ubah `dependsOn` hanya dengan kebutuhan yang jelas. Interface + constructor/factory cocok untuk layanan yang diganti saat test; `expect/actual` digunakan ketika deklarasi platform bersama memang dibutuhkan. Jangan menyebar pengecekan platform ke aturan bisnis.

Library Android-KMP dan aplikasi Android mempunyai peran/plugin yang berbeda. Ikuti versi plugin repo serta [panduan Android-KMP](https://developer.android.com/kotlin/multiplatform/plugin). Jangan menyalin DSL/plugin terkini ke repo tanpa memeriksa matriks Kotlin/Compose/AGP/Gradle/Xcode.

Dasar: [source set hierarchy](https://kotlinlang.org/docs/multiplatform/multiplatform-hierarchy.html) dan [kompatibilitas KMP](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html).

## State dan lifecycle bersama

State holder bersama memakai lifecycle/scope yang didukung konsumennya. Jangan mengasumsikan lifecycle Android Activity identik dengan iOS view/controller atau scene. Gunakan versi [ViewModel](https://kotlinlang.org/docs/multiplatform/compose-viewmodel.html) dan [lifecycle Compose](https://kotlinlang.org/docs/multiplatform/compose-lifecycle.html) yang kompatibel bila pola tersebut dipakai.

Di host SwiftUI, pertahankan identitas owner dan controller Compose melalui boundary representable yang benar. Jangan membuat root runtime, session store, atau controller baru setiap `body`/update tanpa kebutuhan. Tentukan kapan observer, coroutine scope, dan resource bridge dilepas; jangan menutup owner yang masih digunakan.

Rujukan embedding: [Compose–SwiftUI integration](https://kotlinlang.org/docs/multiplatform/compose-swiftui-integration.html). Safe area, keyboard, semantics, dan gesture diperiksa di kedua host, bukan diasumsikan benar karena UI dibagikan.

## Kontrak Kotlin–Swift

Ekspor hanya API yang diperlukan host. Hindari export transitif seluruh graf serta kebocoran implementasi produk lain ke framework. Cocokkan cara integrasi/export Swift/Objective-C yang benar-benar dipakai; jangan mengganti mekanismenya dalam perubahan lokal.

Tentukan representasi nullability, error, collection, callback, dan threading pada boundary. Propagasi exception Kotlin ke Swift bergantung export dan `@Throws`; exception yang tidak diekspor sesuai kontrak dapat menyebabkan terminasi. Jangan menambahkan `@Throws` ke semua fungsi sebagai perbaikan umum.

Jangan menganggap Kotlin `suspend` atau Flow otomatis memiliki lifetime serta cancellation identik dengan Swift Task/AsyncSequence. Bila ada bridge, tentukan owner, pembatalan dua arah yang diperlukan, cleanup, dan actor tempat UI menerima hasil; uji error/cancellation serta respons setelah owner berakhir.

Dasar interop: [Kotlin–Objective-C/Swift](https://kotlinlang.org/docs/native-objc-interop.html).

## Build dan bukti

Gunakan katalog/toolchain repo. Ketika versi berubah, periksa [kompatibilitas Compose](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html) serta seluruh konsumen yang terdampak. Jangan mengubah versi hanya karena dokumentasi menampilkan nomor lebih baru.

Common test dijalankan pada target/runner yang tersedia; native test tetap memerlukan lingkungan native. [Panduan pengujian KMP](https://kotlinlang.org/docs/multiplatform/multiplatform-run-tests.html) tidak membuat test tersedia tanpa konfigurasi/source.

Perubahan bersama memerlukan bukti Android serta framework **dan host iOS** di Mac/Xcode sesuai [verification.md](verification.md). Keberhasilan metadata/Android atau iOS yang dilewati di Windows tidak menyelesaikan gate native. Pelaporan dibatasi pemeriksaan nyata, tanpa klaim otomatis production-ready.
