# Audit reuse komponen mobile Floopel — 21 November 2026

Seluruh 25 komponen UI di `core:designsystem` memiliki pemanggil pada source aplikasi yang diaudit. Android Traveler adalah fokus konsolidasi. Android Partner memakai tema dan templat sambutan bersama. Saat audit awal, host Swift iOS membungkus `TravelerKit` untuk layar sambutan.

Pemeriksaan mencocokkan deklarasi dengan pemanggil, memeriksa kontrol Material yang dibuat ulang, membandingkan peran dan geometri dengan frame Figma terkait, serta menelusuri dependensi Gradle. Graf modul yang dideklarasikan bebas siklus. Core hanya bergantung pada modul model. Traveler dan Partner memakai core melalui modul fitur masing-masing.

## Hasil konsolidasi

| Area | Hasil |
| --- | --- |
| Toolbar | Quest, Semua Spot, Notifikasi, dan pemilih crop banner memakai [FloopelTopBar](../../shared/core/designsystem/src/commonMain/kotlin/com/floopel/core/designsystem/component/FloopelTopBar.kt). Jumlah titik pemakaian naik dari 13 menjadi 17. Parameter layout mempertahankan ukuran dan padding tiap frame, termasuk header Semua Spot yang ikut scroll. Acuan [Quest 95:1089](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=95-1089), [Semua Spot 24:681](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=24-681), [Notifikasi 386:7783](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=386-7783), dan [banner 134:2933](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=134-2933). |
| Sandi dan pilihan | Login, registrasi, perubahan sandi, dan verifikasi penghapusan akun memakai [kontrol akun bersama](../../shared/core/designsystem/src/commonMain/kotlin/com/floopel/core/designsystem/component/FloopelAccountControls.kt). Pemilik form memegang nilai sandi dan status submit. Radio jawaban Quest memakai komponen yang ditunjuk Code Connect, dengan pilihan terkunci saat submit. Checkbox Trip memakai kontrol yang sama dengan form persetujuan. Acuan [Login 165:3552](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=165-3552) dan [jawaban Quest 218:3815](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=218-3815). |
| Input multiline | [FloopelMultilineField](https://github.com/dekaulitz/floopel-mobile-apps/blob/443a53f7953acb43fd0de1dfd790287c1ddf857e/shared/core/designsystem/src/commonMain/kotlin/com/floopel/core/designsystem/component/FloopelFormTextField.kt#L133) membungkus input dasar bersama dan menyediakan label aksesibilitas, tinggi minimum 112 dp, radius 8 dp, dan padding 16 × 14 dp. Dipakai pada editor Stop serta laporan Spot dan itinerary. Field dapat tumbuh mengikuti font. Acuan [Atur Spot 113:1882](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=113-1882) dan [tinjau laporan 445:11551](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=445-11551). |
| Avatar | [TravelerAvatar](../../shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerImages.kt) memakai FloopelAvatar di 11 titik pemakaian, termasuk Home, Profile, komentar, Quest, dan Trip. URL kosong memakai inisial jika tersedia. Gambar yang gagal dimuat memakai ikon orang. Ukuran dan gaya teks mengikuti layar pemanggil. |
| Form dan judul section | [TravelerFormLayout](../../shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerFormLayout.kt) melayani enam pemanggil dari akun, Trip, dan itinerary. Slot konten dan footer menjaga posisi tombol sesuai pola form yang ada. [FloopelCatalogSectionTitle](https://github.com/dekaulitz/floopel-mobile-apps/blob/443a53f7953acb43fd0de1dfd790287c1ddf857e/shared/core/designsystem/src/commonMain/kotlin/com/floopel/core/designsystem/component/FloopelCatalogSectionTitle.kt#L17) menerima `Modifier` agar pemanggil dapat mengatur posisi dan semantics dari luar. |
| Implementasi lama | Tiga layar tanpa referensi dihapus. Rute aktif merender [ProfileOverview](../../shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/account/ProfileScreens.kt), [PublicProfileContent](../../shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/catalog/PublicProfileScreens.kt), dan [NotificationScreen](../../shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/account/NotificationScreens.kt). |

## Batas reuse

Design system memegang token, geometri, dan semantics yang konsisten. Komponen menerima nilai, callback, slot, dan `Modifier`, sehingga fitur dapat mengatur state dan tindakan pengguna. Format nama dan pemuatan avatar dibagi pada level Traveler karena terkait data produk. [Panduan API komponen Compose](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/compose/docs/compose-component-api-guidelines.md) · [Panduan kepemilikan state](https://developer.android.com/develop/ui/compose/state-hoisting) · [Design system Compose](https://developer.android.com/develop/ui/compose/designsystems/custom).

Navbar tetap punya satu pemanggil di root yang mengatur seluruh tab. Kartu editorial dan QR Passport juga punya satu pemanggil dengan kontrak tampilan yang jelas. Tombol bermerek Google, input OTP berslot, dan penulis komentar berbentuk kapsul memakai Material dan tema bersama sesuai pola interaksi masing-masing.

Audit awal menemukan checkbox visibilitas di form pembuatan Trip. Frame Figma memakai kartu **Pilih jenis Trip** dengan langkah tersendiri. [Buat Trip 114:1739](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=114-1739).

## Verifikasi

| Pemeriksaan | Hasil |
| --- | --- |
| Gradle `assembleDevelopmentDebug` dan `lintDevelopmentDebug` Traveler dan Partner | **Lulus**. Lint mencatat 0 error, 56 warning pada Traveler, dan 2 warning pada Partner. |
| `testAndroidHostTest` Traveler | **689 lulus**. Percobaan pertama menemukan fixture recovery Trip dengan tanggal lampau. Test tersebut sekarang memakai jam tetap sebelum Trip dan memeriksa langsung bahwa upload banner dimulai. |
| Instrumentation Android Traveler | **57 lulus** pada emulator 5580, Android 15/API 35. Skenario mencakup fokus login dengan keyboard, pilihan Quest selama submit, navbar dan toolbar, profil/komentar, laporan, crop banner, format Stop, dan Simpan saat font 200% serta IME terbuka. |
| Pemeriksaan source | **Lulus** untuk referensi 25 komponen, graf dependensi yang dideklarasikan, dan `git diff --check` pada file perubahan. |
| iOS | **NOT_RUN**. Kompilasi framework dan pengujian host memerlukan macOS/Xcode. [Integrasi Compose dan SwiftUI](https://kotlinlang.org/docs/multiplatform/compose-swiftui-integration.html). |

Log lokal berada di `.gradle/provider-setup/component-audit-20261121`. `android-final.log` mencatat build, lint, dan test host. `native.log` mencatat 57 skenario emulator. Screenshot fixture yang diperiksa mencakup `notifications-all.png` dan `stop-hydrated.png`.

## Tindak lanjut

Form, pemilih jenis, pengaturan pendaftaran, dan tinjauan Trip publik memakai `TravelerFormLayout` serta kontrol dari design system. Pengguna meninjau deskripsi sebelum membuat Trip publik. Jika backend mendeteksi perubahan, aplikasi memuat deskripsi terbaru dan meminta persetujuan kembali. [Jenis Trip 424:8021](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=424-8021) · [Pendaftaran publik 424:8227](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=424-8227) · [Tinjauan dengan deskripsi berubah 660:10075](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g?node-id=660-10075).

Build dan lint Android Traveler Development Debug lulus dengan 0 error lint. Ada 690 tes host dan 50 tes di emulator 5580 yang lulus, termasuk pengenalan aplikasi yang dijalankan terpisah dengan penyimpanan fixture. Skenario mencakup rentang pendaftaran, persetujuan ulang setelah perubahan deskripsi, pemulihan Trip, crop banner, dan login. Satu skenario pemulihan sesi terhadap backend nyata berstatus skip. Log akhir berada di `.gradle/provider-setup/trip-kind-ios-20261121` dengan nama `android-verified.log`, `native-verified.log`, dan `native-startup.log`.

Host iOS kini masuk ke runtime Traveler bersama melalui `MainViewController`. Kode host menyediakan penyimpanan sesi Keychain, konfigurasi development dan production, dan share sheet. Struktur project dan plist lolos pemeriksaan statis. Build serta uji native iOS berstatus `NOT_RUN` dan memerlukan macOS/Xcode. [Konfigurasi iOS](../../config/environments/README.md#environment-ios-traveler).
