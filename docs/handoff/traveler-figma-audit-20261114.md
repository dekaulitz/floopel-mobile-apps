**Audit Figma — Android Traveler, 14 November 2026**

Hasil: **belum memenuhi keseluruhan desain**. Ada **14 temuan terbuka: 2 P1 dan 12 P2**, terdiri dari 13 gap implementasi produk dan 1 gap kualitas verifikasi. P1 menjadi prioritas perbaikan berikutnya karena memutus penyelesaian flow; P2 mengubah interaksi, informasi atau visual yang ditentukan Figma.

Basis pemeriksaan adalah working tree branch `feature/mobile-openapi-contracts`, base commit `0d4c757`, termasuk perubahan implementasi yang belum dikomit. Artifact yang diperiksa memakai package `com.floopel.traveler.dev`; SHA-256 aplikasi `9FFEF575B5A1EE8DF66A40711620E3BEDE1FD8C974F3A16F45A2702ED80C9CF1`. Audit menghasilkan laporan dan bukti tanpa mengubah implementasi, mengirim komentar PR, mengunggah APK baru atau melakukan commit/push.

**Cakupan dan cara membaca hasil**

Inventaris langsung pada file Figma menemukan **903 FRAME node bernama Android /…**. Angka tersebut mencakup label, QA dan varian full-scroll; bukan jumlah layar unik. **31 frame referensi** ditinjau langsung melalui design context dan screenshot; source, wiring route dan render fixture diperiksa pada flow utama. Tidak ada persentase “selesai Figma” yang dihitung dari jumlah frame atau test.

Temuan berlabel source/Figma dibuktikan oleh jalur kode yang aktif dan acuan desain; itu tidak otomatis berarti flow tersebut dijalankan dengan akun/backend nyata. PASS pada suatu komponen juga tidak menerima seluruh halaman atau semua role/error state.

[Inventaris frame](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/figma-frames.json), [manifest dan temuan terstruktur](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/manifest.json), serta [fingerprint 450 source/resource](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/source-freeze.json) disimpan bersama bukti.

**Temuan**

**AF-01 · P1 · Pengguna tanpa itinerary tidak dapat membuat rencana dan menambahkan Spot dari picker**

Dari Detail Spot → Tambahkan ke rencana, ItineraryList menyembunyikan tombol Buat itinerary ketika route adalah PICK_PLAN. Jika akun belum mempunyai itinerary, halaman hanya berisi state kosong; tidak ada Buat rencana baru. Flow create-and-add pada prototype tidak tersedia. saveItinerary yang terpisah juga belum membawa intent Spot untuk kelanjutan addStop.

Acuan: Prototype menuju “Buat rencana dan tambahkan”; Spot asal menjadi tempat pertama pada hari 1. Figma [449:12800](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=449-12800), [449:13212](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=449-13212). Source: [ItineraryScreens.kt:32](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/itinerary/ItineraryScreens.kt:32), [TravelerViewModel.kt:1219](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerViewModel.kt:1219).

Dampak: Pengguna baru yang belum memiliki itinerary tidak dapat menyelesaikan penambahan Spot dari flow ini.

Kriteria perbaikan: Pertahankan identitas Spot dan intent selama create/recovery, lalu tambahkan sekali setelah create terkonfirmasi. Uji sukses, retry hasil belum pasti, Back, dan pergantian akun tanpa membuat itinerary atau Stop ganda.

Batas bukti: Figma prototype dan source; audit tidak menjalankan POST pembuatan rencana nyata.

**AF-02 · P1 · Verifikasi email belum menyediakan pemulihan kode dan input enam digit**

VerificationScreen memakai satu field kode bebas. Tombol aktif untuk sembarang kode nonblank. Aksi Kirim ulang kode tidak dirender atau dihubungkan, walaupun kontrak registration.resend tersedia.

Acuan: Enam slot digit, alamat tujuan pada copy, Verifikasi email, Kirim ulang kode, dan Kembali ke login. Figma [239:3738](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=239-3738). Source: [AccountScreens.kt:162](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/account/AccountScreens.kt:162), [TravelerRegistrationRepositories.kt:10](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/domain/repository/TravelerRegistrationRepositories.kt:10).

Dampak: Kode tidak diterima atau kedaluwarsa membuat pengguna tidak mempunyai jalur kirim ulang pada halaman verifikasi.

Kriteria perbaikan: Hubungkan resend dengan pacing/cooldown server; validasi tepat enam digit dan dukung paste/autofill. Pertahankan target verifikasi serta state busy/error sesuai frame.

Batas bukti: Figma dan source; pengiriman email provider tidak dijalankan.

**AF-03 · P2 · Filter lokasi Community serta lokasi/tanggal Open Trip belum tersedia**

Setelah search langsung tampil judul hasil. Chip Semua lokasi pada Community dan chip Semua lokasi/Tanggal pada katalog Open Trip tidak dirender. Search publikasi dan kurasi masih mengirim locationId null.

Acuan: Kontrol filter sesuai frame, pilihan yang bertahan selama navigasi, dan hasil API tersaring sesuai lokasi/rentang tanggal. Figma [5:242](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-242), [5:326](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-326). Source: [PublicScreens.kt:54](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/catalog/PublicScreens.kt:54), [TravelerViewModel.kt:845](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerViewModel.kt:845), [TripScreens.kt:28](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/trip/TripScreens.kt:28).

Dampak: Pengguna hanya dapat mencari teks atau menggulir katalog global; kemampuan filter yang ditunjukkan desain tidak dapat digunakan.

Kriteria perbaikan: Tambahkan state filter dan aksi pemilih memakai kontrak repository existing; pertahankan filter saat membuka reader/Back, pagination, retry, dan empty result.

Batas bukti: Figma default terbaru dan source; tidak menganggap pencarian teks sebagai pengganti filter.

**AF-04 · P2 · Tanggal Trip masih diminta sebagai teks teknis**

TripForm meminta tanggal mulai/akhir melalui FloopelFormTextField, disertai helper format; waktu pendaftaran publik juga berupa field teks. Tidak ada route atau komponen kalender rentang pada flow ini.

Acuan: Kalender Tanggal perjalanan, sorotan rentang, ringkasan jumlah hari, dan aksi Gunakan tanggal. Figma [114:2509](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=114-2509). Source: [TripScreens.kt:209](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/trip/TripScreens.kt:209).

Dampak: Pengguna harus mengetik format tanggal/waktu sendiri dan tidak memperoleh pemilihan rentang seperti Figma.

Kriteria perbaikan: Hubungkan kalender rentang ke draft Trip dan format tampilan lokal. Uji batas bulan, rentang tidak valid, restore draft serta zona waktu tanpa mengubah otoritas backend.

Batas bukti: Figma kalender dan source form.

**AF-05 · P2 · Daftar itinerary dan Trip masih berupa ActionRow sederhana**

ItineraryList dan TripList hanya menampilkan judul/ringkasan dalam ActionRow. Kartu cover, label lokasi, status pribadi/aktif/selesai, peran/jumlah peserta, CTA per kartu dan ringkasan undangan pada Trip saya belum mengikuti komposisi frame.

Acuan: Kartu milik pengguna dengan hierarki identitas, status dan aksi yang sesuai konteks itinerary atau Trip. Figma [113:1442](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-1442), [114:1563](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=114-1563). Source: [ItineraryScreens.kt:30](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/itinerary/ItineraryScreens.kt:30), [TripScreens.kt:128](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/trip/TripScreens.kt:128).

Dampak: Pengguna kehilangan informasi pembeda antar rencana/perjalanan; halaman tetap berbeda besar dari desain walaupun klik row berfungsi.

Kriteria perbaikan: Buat consumer kartu sesuai kedua frame memakai media dan metadata server. Pisahkan status kosong/error dari list berisi; data yang tidak tersedia tidak diganti contoh Figma.

Batas bukti: Perbandingan Figma/source. Test navigasi milik pengguna yang lulus hanya membuktikan row dapat dibuka.

**AF-06 · P2 · Reader itinerary publik belum mengikuti hierarki dan footer Figma**

PublicPlanScreen memakai cover 216 dp, ActionRow pemilik dan semua aksi di dalam Column verticalScroll. Badge PUBLIKASI MILIKMU serta ringkasan pemilik/hari/Spot tidak dibentuk seperti frame. Kelola publikasi/Simpan salinan ikut menggulir dan Kelola publikasi memakai secondary.

Acuan: Frame owner memakai hero 184 dp, identitas/ringkasan ringkas, dan Kelola publikasi primary pada Pinned actions di luar viewport. Figma [290:6459](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=290-6459). Source: [PublicScreens.kt:202](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/catalog/PublicScreens.kt:202).

Dampak: Aksi utama hilang dari layar saat membaca itinerary panjang dan visual reader publik berbeda dari reader kurasi yang baru diperbaiki.

Kriteria perbaikan: Gunakan struktur viewport + pinned action sesuai capability dan pemilik. Pertahankan snapshot publik, nav Spot, larangan clone publikasi sendiri, serta state loading/error.

Batas bukti: Figma dan source. Native test owner reader lulus untuk larangan clone, bukan untuk footer atau seluruh layout.

**AF-07 · P2 · Reader kurasi belum menyediakan akses komentar dan menu toolbar**

Reader kurasi sudah membaca Spot per hari dan menyediakan footer salin, tetapi tombol komentar itinerary serta menu overflow pada toolbar belum dirender. Komentar yang tersedia saat ini terikat pada flow Detail Spot.

Acuan: Akses komentar dan menu pada frame kurasi; setiap kontrol memiliki tujuan dan capability yang nyata. Figma [276:5962](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-5962). Source: [CatalogItineraryScreen.kt:39](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/catalog/CatalogItineraryScreen.kt:39), [TravelerRoot.kt:169](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerRoot.kt:169).

Dampak: Perbaikan rincian itinerary belum memenuhi semua interaksi pada frame kurasi.

Kriteria perbaikan: Hubungkan komentar target itinerary dan aksi menu yang didukung. Jika tujuan profil/aksi editorial membutuhkan kontrak tambahan, tetapkan kontraknya; jangan menambahkan tombol tanpa aksi atau memakai profil fiktif.

Batas bukti: Figma dan source; native journey mengonfirmasi nav Spot/Back/footer salin, tidak menguji komentar itinerary.

**AF-08 · P2 · Artikel masih memakai reader cerita generik**

CatalogKind.STORY masuk CatalogDetail dengan toolbar Cerita perjalanan, hero full-bleed 240 dp, Rating generik dan judul relasi nearby. Metadata lokasi/waktu baca, intro dan tombol komentar Artikel tidak mengikuti frame, meski StoryMetadata menyimpan readingMinutes.

Acuan: Toolbar Artikel, cover rounded 184 dp dalam gutter 20 dp, metadata bacaan, intro, aksi komentar dan bagian Spot dalam cerita. Figma [276:7976](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-7976). Source: [CatalogScreens.kt:55](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/catalog/CatalogScreens.kt:55), [TravelerRoot.kt:360](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerRoot.kt:360).

Dampak: Artikel dari Home atau relasi Spot kehilangan hierarki serta akses komentar yang dirancang.

Kriteria perbaikan: Bedakan reader artikel dari tipe konten lain menggunakan tipe konten otoritatif. Pertahankan rich body aman, tautan Spot yang benar, dan metadata opsional tanpa membuat rating atau hitungan palsu.

Batas bukti: Figma dan jalur root/source.

**AF-09 · P2 · Detail Open Trip tidak menampilkan status dan jendela pendaftaran**

Reader hanya menampilkan InfoCard pesan admission umum. registrationOpensAt dan registrationClosesAt tersedia pada model tetapi tidak dirender; tanggal perjalanan dicetak sebagai startsOn/endsOn mentah. canApply tetap membatasi aksi.

Acuan: Panel Pendaftaran dibuka/belum dibuka/ditutup dengan waktu pembukaan-penutupan dan jadwal perjalanan yang terbaca sesuai locale/zona. Figma [316:5228](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=316-5228). Source: [TripScreens.kt:98](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/trip/TripScreens.kt:98), [OpenTrip.kt:30](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/domain/model/OpenTrip.kt:30).

Dampak: Saat CTA tidak tersedia, pengguna tidak mendapat konteks kapan pendaftaran berlaku; visual state tidak sesuai desain.

Kriteria perbaikan: Render status dan window dari kontrak server dengan format lokal. Clock perangkat tidak dipakai untuk mengotorisasi admission. Uji sebelum/saat/sesudah window dan status aplikasi existing.

Batas bukti: Figma dan source/model. Temuan ini tidak menyatakan canApply atau aturan kapasitas backend rusak.

**AF-10 · P2 · Home belum mempunyai jalur menampilkan nama lokasi perangkat**

Di bawah label Lokasi perangkat, teks selalu location_optional/Jelajahi semua lokasi dan klik membuka browser lokasi. Composable tidak menerima atau membaca hasil lokasi perangkat untuk mengganti label dengan lokasi yang terdeteksi.

Acuan: State Home berlokasi menampilkan nama lokasi aktual; state izin/lokasi tidak tersedia mempunyai fallback yang sesuai. Figma [5:200](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-200). Source: [TravelerHomeContent.kt:63](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/home/TravelerHomeContent.kt:63).

Dampak: State berlokasi pada Figma belum dapat dicapai melalui Home, walaupun Explorer memiliki integrasi lokasi tersendiri.

Kriteria perbaikan: Hubungkan state lokasi melalui boundary platform/repository yang ada, termasuk denied, GPS off dan ready. Resolusi nama lokasi mengikuti layanan yang disepakati; basic Maps tidak berarti menambah Places/POI.

Batas bukti: Source tanpa kondisi serta frame Home. Native capture memperlihatkan fallback fixture; audit tidak mengklaim GPS nyata diuji.

**AF-11 · P2 · Community kosong dan gagal masih memakai pesan generik**

PublicPlanList memanggil EmptyContent default; ReadContent memakai ErrorPanel umum. Ilustrasi, copy khusus itinerary publik, ruang kosong terpusat dan penempatan retry pada frame terbaru belum diimplementasikan.

Acuan: Belum ada itinerary publik dengan artwork empty; gangguan koneksi mempunyai artwork, copy dan Coba lagi sesuai state tanpa membuang header/filter. Figma [717:10800](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=717-10800), [717:10908](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=717-10908). Source: [PublicScreens.kt:58](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/catalog/PublicScreens.kt:58), [TravelerComponents.kt:132](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerComponents.kt:132).

Dampak: Halaman paling awal untuk akun/katalog kosong dan jaringan gagal berbeda dari Figma; error tampil sebagai panel generik di alur feed.

Kriteria perbaikan: Terapkan state reader Community yang khusus dan retry read-only. Pertahankan query/filter dan pisahkan empty hasil valid dari failure.

Batas bukti: Frame state terbaru 717 dan source; tidak mengasumsikan semua EmptyContent di aplikasi harus diganti.

**AF-12 · P2 · Test geometri mengunci ukuran/density tertentu**

Pada emulator physical 1080×2400, density 420 (~411.43 dp), 3 dari 13 test gagal: cover 945 vs 974 px, rail bintang 168 vs 172 px, peek kartu 136.5 vs 166 px. Ketiganya lulus pada 1080×2430/density 432 (400 dp).

Acuan: Baseline Figma mempunyai viewport terkontrol, sementara pemeriksaan responsif mengukur gutter/bounds relatif dan pembulatan child dp dengan toleransi yang sesuai. Figma [276:7604](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-7604), [97:1286](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=97-1286). Source: [TravelerCollectionDesignTest.kt:79](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/apps/android/traveler/src/androidTest/kotlin/com/floopel/traveler/TravelerCollectionDesignTest.kt:79), [TravelerQuestDesignTest.kt:127](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/apps/android/traveler/src/androidTest/kotlin/com/floopel/traveler/TravelerQuestDesignTest.kt:127), [TravelerHomeArticleDesignTest.kt:109](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/apps/android/traveler/src/androidTest/kotlin/com/floopel/traveler/TravelerHomeArticleDesignTest.kt:109).

Dampak: Gate visual memberi false failure pada ukuran perangkat yang sah. Kegagalan ini tidak membuktikan tiga regresi tampilan aplikasi.

Kriteria perbaikan: Pisahkan test baseline 400 dp dari test ukuran lain; hitung lebar cover/peek dari viewport dan toleransi rounding. Pertahankan pemeriksaan konten/aksi agar test tidak sekadar dibuang atau dilonggarkan secara luas.

Batas bukti: Dua runner native disimpan; konfigurasi emulator sudah dikembalikan ke physical 1080×2400/density 420.

**AF-13 · P2 · Varian kartu Spot reader masih memakai panel abu-abu**

CatalogCard compact memberi background surfaceContainerLow dan shape card pada seluruh row. Reader itinerary milik pengguna/publik serta Trip/Open Trip menggunakan default ini. Frame terkait memakai row putih, foto 72×80 dan susunan metadata khusus; Collection/kurasi sudah memakai consumer frameless.

Acuan: Varian komponen mengikuti consumer dan frame, bukan satu anatomi kartu untuk seluruh aplikasi. Figma [113:1618](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-1618), [290:6459](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=290-6459), [316:5228](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=316-5228), [316:5971](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=316-5971). Source: [TravelerComponents.kt:140](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/TravelerComponents.kt:140), [ItineraryScreens.kt:89](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/itinerary/ItineraryScreens.kt:89), [PublicScreens.kt:215](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/catalog/PublicScreens.kt:215), [TripScreens.kt:112](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/trip/TripScreens.kt:112).

Dampak: Kartu pada beberapa reader tetap berbeda warna/hierarki, meskipun token search dan navbar sudah dibagikan.

Kriteria perbaikan: Gunakan/komposisikan varian design-system yang sesuai frame pada caller tersebut. Verifikasi judul panjang, foto absen, rating suppressed, unknown comment count dan area sentuh.

Batas bukti: Figma dan definisi/callsite komponen. Foto dinamis tidak diwajibkan sama dengan contoh Candi Borobudur.

**AF-14 · P2 · My Trip belum menampilkan ringkasan pengelola dan peserta sesuai frame**

TripDetail memakai hero 132 dp dan label role pengguna. Ringkasan nama pengelola, kapasitas/peserta serta daftar peserta inline pada frame belum ditampilkan; anggota dibuka melalui halaman terpisah. Kartu Spot dan aksi leave yang sudah ada tetap bekerja.

Acuan: My Trip menampilkan cover 168 dp dan konteks pengelola/peserta sebelum daftar Spot, dengan data yang dapat dilihat oleh role pengguna. Figma [316:5971](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=316-5971). Source: [TripScreens.kt:138](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/shared/features/traveler/src/commonMain/kotlin/com/floopel/feature/traveler/presentation/trip/TripScreens.kt:138).

Dampak: Pengguna harus membuka halaman lain untuk konteks kelompok, dan komposisi reader berbeda dari desain My Trip.

Kriteria perbaikan: Gunakan data anggota/capacity yang berizin melalui repository, dengan state loading/error yang jelas. Jangan menampilkan anggota atau status contoh saat data/izin belum tersedia.

Batas bukti: Figma participant reader dan source; tidak mengklaim hak akses anggota atau transaksi leave rusak.

**Matriks pemeriksaan flow**

| Area | Frame utama | Hasil dan batas |
| --- | --- | --- |
| Login | [165:3376](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=165-3376) | Referensi/source; interaksi login, keyboard dan provider tidak diulang. |
| Verifikasi email | [239:3738](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=239-3738) | OPEN AF-02. |
| Home | [5:200](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-200) | OPEN AF-10; slider artikel diuji di dua konfigurasi (AF-12). |
| Community / publikasi | [5:242](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-242) | OPEN AF-03 dan AF-11; empty/error terbaru juga 717:10800/10908. |
| Explorer | [5:284](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-284) | Referensi/source; native map/GPS dan denial/settings perangkat tidak diuji ulang. |
| Katalog Open Trip | [5:326](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-326) | OPEN AF-03. |
| Detail Open Trip | [316:5228](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=316-5228) | OPEN AF-09 dan AF-13. |
| My Trip | [316:5971](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=316-5971) | OPEN AF-14 dan AF-13. |
| Trip saya | [114:1563](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=114-1563) | OPEN AF-05. |
| Tanggal perjalanan | [114:2509](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=114-2509) | OPEN AF-04. |
| Itinerary saya | [113:1442](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-1442) | OPEN AF-05. |
| Itinerary milik pengguna | [113:1618](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-1618) | OPEN AF-13; tidak menerima seluruh editor/publikasi hanya dari nav yang lulus. |
| Itinerary publik / pemilik | [290:6459](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=290-6459) | OPEN AF-06 dan AF-13. Larangan copy publikasi sendiri lulus pada fixture. |
| Itinerary kurasi | [276:5962](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-5962) | Nav Spot per hari/Back/footer copy lulus; OPEN AF-07. |
| Tambahkan ke rencana | [449:12800](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=449-12800) | OPEN AF-01; referensi loading, pilih hari dan create-and-add juga dibaca. |
| Semua Spot | [24:681](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=24-681) | Referensi/source; native test khusus arsip tidak diulang pada audit ini. |
| Detail Spot | [36:696](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=36-696) | Fixture gallery/relasi/entry komentar dan nav lulus pada skenario dipilih; bukan semua state. |
| Collection | [276:7604](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-7604) | Geometri dan nav lulus pada 400 dp; baseline test gagal pada ~411 dp (AF-12). |
| Artikel | [276:7976](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-7976) | OPEN AF-08. |
| Katalog Quest | [95:1089](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=95-1089) | Referensi/source; katalog dilalui oleh test detail, bukan seluruh mode/filter state. |
| Detail Quest | [97:1286](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=97-1286) | Reward/checkpoint dan nav lulus pada 400 dp; rounding test gagal pada 420 dpi (AF-12). |
| Profile | [5:368](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=5-368) | Avatar 72 dp, aksi editor dan toolbar pinned lulus pada fixture; belum sign-off seluruh metadata. |
| Profil publik | [22:522](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=22-522) | Empat panel pemilik dan nav itinerary privat lulus pada fixture. |
| Pengaturan | [116:2506](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=116-2506) | Referensi/routing; flow edit, erasure dan semua preference state tidak diulang. |
| Passport | [274:4284](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=274-4284) | Overview, slot QR 128 dp dan payload sintetis yang bisa didekode lulus. |
| Notifikasi | [386:7783](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=386-7783) | Filter 48 dp, read-status dan halaman device-unavailable lulus; prompt/FCM asli tidak dijalankan. |

**Pengujian yang benar-benar dijalankan**

| Runner | Konfigurasi | Hasil |
| --- | --- | --- |
| [native.log](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/native.log) | Android 15/API 35, emulator-5580, 1080×2400 px, density 420 (~411,43 dp lebar), system fontScale 1,0 | 13 test: 10 PASS, 3 FAIL geometri, 152,367 detik. |
| [native-400dp.log](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/native-400dp.log) | Emulator yang sama, sementara 1080×2430 px, density 432 (400×900 dp) | Tiga test yang gagal diulang: 3 PASS, 43,932 detik. |

Tiga kegagalan pertama tetap dicatat, bukan dihapus dari hasil keseluruhan atau disebut PASS pada ukuran awal. Keduanya memakai app/test APK yang sama. Pemeriksaan label navbar menggunakan Compose fontScale 2,0 pada salah satu test, sedangkan font OS tetap 1,0; ini berbeda dari audit aksesibilitas seluruh aplikasi.

Konfigurasi physical 1080×2400/density 420 telah dipulihkan dan dibaca kembali setelah runner kedua. Seluruh actor/data pada test adalah fixture sintetis. Tidak ada penghapusan data aplikasi, login akun nyata, pengiriman email/komentar ke backend, pembuatan Trip nyata, atau recording.

Checkpoint sebelum audit pada source/APK aplikasi yang sama memiliki assemble/lint Traveler development dan production PASS serta 613 host test PASS, 0 failure/skip. Pemeriksaan build/lint/host tersebut tidak diulang pada audit ini dan tidak dipakai untuk menyatakan visual sudah cocok.

**Bukti render terpilih**

| Bukti | Konfigurasi | Hal yang bisa dinilai |
| --- | --- | --- |
| [Profile](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/profile-personal.png) | ~411 dp | Identitas, editor entry, header pinned. |
| [Profil publik](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/public-profile-owner-published.png) | ~411 dp | Header/panel pemilik dan kartu publikasi. |
| [Notifikasi](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/notifications-all.png) | ~411 dp | Filter dan read-status; fixture provider unavailable. |
| [Detail Spot](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/spot-detail-summary.png) | ~411 dp | Komposisi reader dan entry komentar. |
| [Navbar font 200%](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/navigation-font-200.png) | ~411 dp, Compose fontScale 2,0 | Tidak ada overflow menurut text layout; label dapat membungkus. Bukan bukti TalkBack. |
| [Padding Open Trip lokasi](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/location-rating-location-three-trips-line-spacing.png) | ~411 dp | Tiga item, line box dan gap vertikal 8 dp. |
| [Kurasi per hari](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/curated-itinerary-daily-places.png) | ~411 dp | Hari/Spot, footer copy; gambar sintetis absen. |
| [Passport](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/passport-overview.png) | ~411 dp | Kartu, QR sintetis, tabs dan overview. |
| [Collection](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/collection-filled.png) | 400 dp | Gutter, hero 184 dp dan row Spot. |
| [Detail Quest](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/detail-ready-summary.png) | 400 dp | Reward/summary; [checkpoint](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/detail-ready-checkpoints.png) dari runner yang sama. |
| [Slider artikel](C:/Users/Dekaulitz/Projects/floopel/floopel-mobile-apps/docs/handoff/traveler-android-audit/figma-20261114/home-articles-two.png) | 400 dp | Cover sintetis hijau, aspect ratio dan peek; bukan foto editorial. |

**Keputusan produk yang dipertahankan**

Header Profile, Profil publik dan itinerary tetap pinned/sejajar sesuai persetujuan pemilik, meskipun varian Figma lama ikut scroll. Galeri menampilkan jumlah foto aktual sesuai koreksi pemilik; empat slot contoh di Figma tidak dijadikan empat gambar production. Maksimal Open Trip tetap 5 peserta + 1 pengelola, durasi Stop 0 menit valid, dan login wajib sebelum fitur. Peta mengikuti keputusan basic Maps dengan marker foto milik Floopel, tanpa menambah Google POI/Places.

Perbaikan avatar composer dan galeri satu foto dari checkpoint sebelumnya tetap ada pada source. Audit ini tidak mengklaim foto akun Google nyata diuji ulang; screenshot fixture berinisial bukan bukti kegagalan avatar production. Rincian Spot pada kurasi diuji kembali dan berhasil, dengan sisa gap komentar/menu AF-07 dicatat terpisah.

**Pemeriksaan yang belum menjadi penerimaan**

Varian di luar 31 frame, semua flow owner/participant/moderation, seluruh keadaan erasure/legal/registration/recovery, pergantian lifecycle/process death, provider Maps/GPS/FCM/Google/email/upload, Samsung fisik, TalkBack, pixel-diff dan seluruh aset statis pada semua ukuran masih memerlukan pemeriksaan sesuai cakupan perbaikannya. iOS tidak diuji; laporan ini khusus Android Traveler. Tidak ada hasil yang disimpulkan dari NO-SOURCE atau target iOS yang dilewati di Windows.

Urutan pengerjaan yang disarankan: AF-01/02, kemudian filter dan tanggal AF-03/04, reader/list AF-05/06/08/09/13/14, kelengkapan kurasi/Home/state Community AF-07/10/11, serta perbaikan matriks geometri AF-12 sebelum menjadikannya gate desain lintas perangkat.
