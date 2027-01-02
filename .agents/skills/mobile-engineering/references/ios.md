# iOS: Swift, SwiftUI, UIKit, dan host native

Gunakan bersama [aturan engineering](engineering-rules.md) dan [verifikasi](verification.md). Periksa deployment target, versi Xcode/Swift, language mode, isolation settings, serta pola project sebelum menambah API. Pertahankan SwiftUI, UIKit, atau host Compose yang sudah sesuai; jangan melakukan rewrite untuk mengikuti contoh terbaru.

## Ownership model dan UI

- Pada SwiftUI yang mendukung Observation, gunakan `@Observable` untuk model yang sesuai, `@State` pada view pemilik, serta `@Bindable` bila membutuhkan binding. Ketersediaan SwiftUI Observation dimulai pada iOS 17; cek target sebelum memakainya.
- Pada pola `ObservableObject` yang masih digunakan, `@StateObject` memiliki instance dan `@ObservedObject` mengamati instance yang dipasok owner. Jangan membuat ulang model/controller tiap evaluasi `body`.
- UIKit mengikuti ownership controller/coordinator yang jelas, lifecycle view/controller, dan cleanup delegate/observer. Hindari retain cycle pada callback/subscription; penggunaan weak capture mengikuti ownership, bukan otomatis di semua closure.
- Pisahkan state UI dari sumber data dan aturan bisnis tanpa mewajibkan ViewModel atau protocol per tipe. Pastikan identity tab/navigation/representable stabil.

Alasan: ownership menentukan state yang bertahan dan observasi yang benar. Dasar: [Apple: Managing model data](https://developer.apple.com/documentation/swiftui/managing-model-data-in-your-app).

## Concurrency dan lifecycle

State yang terikat UI diperbarui pada `MainActor`/main executor yang sesuai. Gunakan actor isolation serta `Sendable` mengikuti compiler/settings repo; `async` tidak otomatis memindahkan komputasi berat dari UI. Jangan memakai `@unchecked Sendable`, `nonisolated(unsafe)`, atau menonaktifkan pemeriksaan concurrency hanya untuk menghilangkan error.

Untuk pekerjaan milik view SwiftUI, pilih `.task`/`.task(id:)` sesuai lifetime dan identitas input. SwiftUI dapat membatalkan task ketika view hilang atau ID berubah; operasi tetap harus merespons cancellation. `onAppear` dapat dipanggil berulang, sehingga bukan pemicu transaksi yang dijamin sekali.

Task yang dibuat manual memiliki owner, cancellation, dan cleanup eksplisit. Jangan menggunakan `Task.detached` sebagai solusi umum lifecycle UI. Pertahankan error yang bermakna; `try?` tidak boleh menyamarkan kegagalan auth/transaksi. Uji callback/response terlambat serta pergantian akun.

Dasar: [MainActor](https://developer.apple.com/documentation/swift/mainactor), [Sendable](https://developer.apple.com/documentation/swift/sendable), dan [task SwiftUI](https://developer.apple.com/documentation/swiftui/view/task(id:priority:_:)).

## Layout dan aksesibilitas

Gunakan safe area serta perilaku keyboard platform; tetapkan satu owner untuk inset pada view UIKit/SwiftUI/Compose yang digabung. Periksa Dynamic Type, locale/RTL yang relevan, VoiceOver, kontras, dan Reduce Motion ketika ada animasi. Jangan memotong konten penting dengan height tetap.

Targetkan hit region kontrol setidaknya 44 × 44 pt dengan jarak yang cukup. Ukuran visual dapat mengikuti desain; uji area interaktif nyata, fokus, label/value/traits, dan urutan baca. Warna atau animasi saja tidak cukup menyampaikan status.

Dasar: [Apple accessibility](https://developer.apple.com/design/human-interface-guidelines/accessibility) dan [UI Design Tips](https://developer.apple.com/design/tips/). Perilaku native diterapkan sambil mempertahankan acuan visual repo.

## Keamanan, capability, dan integrasi

- Simpan credential kecil melalui [Keychain](https://developer.apple.com/documentation/security/keychain-services) dengan accessibility/access group sesuai kebutuhan, bukan UserDefaults/plain file. Logout, reinstalasi, backup/sinkronisasi, dan shared access memerlukan kebijakan eksplisit.
- Pertahankan App Transport Security dan validasi TLS. Jangan menambahkan exception global agar endpoint development bekerja. Izin memakai purpose string yang jelas dan menangani penolakan/perubahan izin.
- Capability/entitlement, APNs, background mode, URL scheme/universal link, dan provider OAuth disiapkan hanya bila diperlukan fitur. App state, notification permission, token provider, dan registrasi akun tidak disamakan. Background execution bergantung kebijakan OS; jangan menjanjikan pekerjaan terus berjalan.
- Pisahkan bundle ID, signing, endpoint, dan client config antar-environment. Private key APNs, credential server Firebase/OAuth, serta signing secret tidak masuk app.
- Tinjau [privacy manifest](https://developer.apple.com/documentation/bundleresources/privacy-manifest-files), required-reason API, SDK, purpose string, serta disclosure yang berlaku saat dependency/fitur berubah. File manifest saja bukan bukti kepatuhan maupun izin tracking.

Untuk host Kotlin/Compose, baca [multiplatform.md](multiplatform.md): lifetime controller, callback, error, Flow, dan cancellation perlu kontrak eksplisit.

## Bukti native

Build host serta test Swift/KMP yang relevan pada Mac/Xcode. Gunakan Swift Testing/XCTest sesuai test yang ada; UI automation memakai runner yang sesuai seperti XCUITest. Simulator build tanpa signing tidak membuktikan provisioning, APNs, distribusi, atau performa perangkat. Catat kebutuhan perangkat/entitlement/provider yang belum diverifikasi.
