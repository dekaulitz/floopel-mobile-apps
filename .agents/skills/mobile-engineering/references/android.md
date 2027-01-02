# Android: Kotlin, Compose, dan integrasi native

Gunakan bersama [aturan engineering](engineering-rules.md) dan [verifikasi](verification.md). Periksa minSdk/targetSdk, varian, pola navigation, serta dependency nyata sebelum memilih API. Untuk Compose Multiplatform, baca juga [multiplatform.md](multiplatform.md).

## State dan lifecycle

- Hoist state ke owner terendah yang sesuai. `remember` untuk state komposisi sementara; `rememberSaveable`/`SavedStateHandle` untuk data pemulihan kecil yang didukung. Jangan menyimpan credential, bitmap besar, atau seluruh respons backend di saved state. Pulihkan ID/intensi lalu muat ulang data yang otoritatif.
- Gunakan ViewModel ketika state/logika screen memerlukan lifetime dan boundary tersebut. Expose state read-only; UI mengirim aksi. ViewModel tidak menyimpan Activity/View atau menjadi tempat semua dependency aplikasi.
- Collect Flow mengikuti lifecycle: `collectAsStateWithLifecycle` di Compose Android, atau `repeatOnLifecycle` pada owner Android yang sesuai. Coroutine milik ViewModel/flow/sesi memiliki cleanup dan cancellation yang jelas.
- Body composable bebas side effect. Gunakan `LaunchedEffect` dengan key yang mewakili pekerjaan, `DisposableEffect` untuk register/unregister resource, dan scope UI untuk aksi yang memang dimiliki UI. Effect tidak menjadi jaminan transaksi hanya sekali.

Alasan: pemulihan state dan masa hidup operasi berbeda dari recomposition. Lihat [saved state](https://developer.android.com/develop/ui/compose/state-saving), [Flow/lifecycle](https://developer.android.com/kotlin/flow/stateflow-and-sharedflow), serta [Compose effects](https://developer.android.com/develop/ui/compose/side-effects).

## Navigation, layout, dan aksesibilitas

- Gunakan back/up, deep link, serta predictive back melalui mekanisme navigation yang sesuai stack/version. Validasi sesi dan argumen; route bukan bukti akses. Hindari mengganti navigation framework untuk memperbaiki satu layar.
- Tentukan owner insets/system bar/IME agar padding tidak diterapkan dua kali. Periksa focus dan keyboard terbuka/tertutup; jangan menghitung layout dari ukuran layar statis saja. Edge-to-edge mengikuti targetSdk/perilaku OS yang digunakan.
- Pertahankan identitas state dan posisi scroll sesuai flow/tab. Gunakan key stabil pada daftar yang memerlukannya. Jangan memaksa height teks/tombol yang memotong font besar atau terjemahan.
- Gunakan semantics, role, label, state, urutan fokus, dan kontras yang sesuai. Targetkan area sentuh minimal 48 × 48 dp untuk kontrol Android; gambar ikon boleh lebih kecil di dalam area tersebut. Periksa actual hit bounds dan jarak, bukan hanya ukuran visual. Uji TalkBack pada interaksi penting terdampak.

Dasar area sentuh dan semantics: [Compose accessibility defaults](https://developer.android.com/develop/ui/compose/accessibility/api-defaults). Figma/token repo tetap menentukan visual; konflik perilaku atau aksesibilitas perlu dijelaskan secara konkret.

## SDK, izin, dan pekerjaan latar

- Activity/host atau adapter platform menangani Activity Result, picker foto, Credential Manager, lokasi, notification permission, dan callback SDK. Kontrak shared/domain tidak membawa Activity/Context.
- Minta izin saat kemampuan digunakan. Tangani ditolak, dicabut, pembatalan picker, dan kembali dari Settings. Jangan meminta akses seluruh media jika picker sistem memenuhi kebutuhan.
- Pekerjaan durable yang harus bertahan melewati screen/proses menggunakan scheduler platform yang sesuai, misalnya [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent) untuk persistent work yang sesuai. Coroutine screen bukan jaminan pekerjaan latar selesai; WorkManager juga bukan timer presisi.
- Push perlu ownership instalasi/akun, token refresh, registrasi/disable yang sesuai sesi, serta deep link tervalidasi. Permission tampilan notifikasi, token provider, dan data inbox adalah status yang berbeda. Terapkan hanya bila fitur terkait dikerjakan.

## Keamanan dan varian

Credential sensitif disimpan melalui solusi terenkripsi dengan kunci yang dikelola [Android Keystore](https://developer.android.com/privacy-and-security/keystore) sesuai ancaman dan aturan backup. Keystore menyimpan/melindungi kunci; bukan database untuk menaruh semua token secara langsung.

Pisahkan application ID, endpoint, OAuth client, Firebase project/config, serta Maps restriction per environment sesuai repo; jangan fallback ke production ketika development belum diatur. Identitas debug, release lokal, dan sertifikat Play App Signing dapat berbeda. Client key tidak dianggap secret backend dan tetap perlu pembatasan provider.

Perubahan Android memerlukan build/lint varian terdampak, lalu bukti perilaku sesuai risiko. Recreation, process death, permission revoke, provider nyata, dan signed release merupakan pemeriksaan berbeda; laporkan yang benar-benar dijalankan.
