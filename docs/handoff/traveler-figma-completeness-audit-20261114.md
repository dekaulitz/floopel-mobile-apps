**Audit kelengkapan Figma — Android Traveler, 14 November 2026**

Tindak lanjut: [remediasi 15 November 2026](traveler-android-remediation-20261115.md) mencatat 12 temuan ditutup pada cakupan source/verifikasi lokal dan 2 tetap PARTIAL. Uraian di bawah dipertahankan sebagai snapshot audit awal.

Implementasi **belum lengkap terhadap seluruh alur dan state Figma**. Inventaris dan peninjauan source menemukan **15 gap: 5 P1 dan 10 P2**. FC-11 sudah diperbaiki dan diverifikasi terbatas pada development; deployment/asosiasi production masih tertunda. Empat belas temuan lain tetap terbuka.

Audit memakai working tree `feature/mobile-openapi-contracts`, base `0d4c75701275bea667df526829ce3ce6fe152439`, termasuk perubahan lokal yang belum dikomit. Scope penerimaan visual adalah Android Traveler. iOS dan Partner tidak diaudit menyeluruh di sini.

**Cakupan dan kekuatan bukti**

- File acuan: [Final Mobile Layouts](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile), halaman `01 · Final Mobile Layouts`.
- Inventaris baru berisi **903 node FRAME bernama Android /…**; termasuk label/spacing, state, QA, full-scroll dan contoh data. Ini bukan 903 layar unik.
- **39 frame** ditinjau melalui design context dan screenshot, ditambah pembacaan heading pada **186 referensi state** untuk memperjelas pemetaan; sebagian beririsan. Ini bukan pemeriksaan visual satu per satu atas seluruh 903 frame.
- [Matriks frame CSV](traveler-android-audit/completeness-20261114/frame-traceability.csv) dan [JSON](traveler-android-audit/completeness-20261114/frame-traceability.json) menyertakan setiap ID, link Figma, jenis referensi, kandidat owner source, status pemeriksaan dan temuan. Pemetaan kandidat bukan penerimaan implementasi.
- `NOT_VERIFIED` dan `HEADINGS_ONLY_NOT_VERIFIED` tetap memerlukan pemeriksaan visual/runtime. `DIRECT_REVIEW_BOUNDED` berarti scope yang benar-benar diperiksa; bukan sign-off seluruh role, bahasa, ukuran layar atau error state.
- [Temuan terstruktur](traveler-android-audit/completeness-20261114/findings.json), [indeks referensi](traveler-android-audit/completeness-20261114/design-review-index.json), dan [ringkasan cakupan](traveler-android-audit/completeness-20261114/coverage-summary.json) menyimpan rincian. Tidak ada persentase “selesai Figma” yang dihitung dari jumlah frame atau test.

**P1 — alur yang belum dapat diselesaikan**

| ID | Temuan dan dampak | Acuan / owner |
| --- | --- | --- |
| FC-01 | **Push dan izin notifikasi perangkat belum terhubung.** Inbox ada, tetapi halaman perangkat selalu unavailable; kedua aksinya kembali ke inbox. Auto-init FCM sengaja disabled; API registrasi token belum dipanggil host. Penerima tidak mendapat alur aktifkan izin/push ketika app ditutup. | [Aktifkan notifikasi](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=389-9242), [Notifikasi perangkat](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=389-9346); NotificationScreens.kt:54, AndroidManifest.xml:24. |
| FC-02 | **Edit Trip umum belum tersedia.** Organizer dapat membuat Trip dan mengganti banner inline, tetapi tidak mempunyai form untuk memperbarui nama, rentang tanggal dan banner Trip existing bersama-sama. | [Edit Trip](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=114-1827), [konfirmasi simpan](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=315-17127); TravelerState.kt:14, TripScreens.kt:203. |
| FC-11 | **PARTIAL — Bagikan/tautan publik diperbaiki pada development.** Android kini menyertakan URL Open Trip/Spot/Quest/profil dan menangani incoming link setelah login. Reader web serta assetlinks development tersedia; production503 dan deployment/asosiasi production masih perlu dituntaskan. | [Kontrak tautan](../architecture/traveler-public-links.md), [manifest bukti](traveler-android-audit/completeness-20261114/verification.json). |
| FC-12 | **Pemindahan pengelola Trip belum ada di UI.** Kontrak dan adapter `transferOrganizer` sudah tersedia, tetapi Members hanya menawarkan hapus anggota. Pemindahan pengelola Quest Group adalah flow berbeda. | [Kelola peserta](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=315-16226), [konfirmasi pemindahan](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=315-18517); TripScreens.kt:336, TravelerTripsRepositories.kt:54, NativeTripApi.kt:360. |
| FC-13 | **Maintenance belum punya jalur pemulihan UI.** Transport melatch maintenance dan menahan request biasa; `recheckSystemMaintenance` tidak diekspos oleh runtime dan tidak dipanggil presentation. Retry generik tetap tertahan lokal setelah backend pulih. | [Maintenance](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=135-2181); FloopelRestClient.kt:56, NativeApi.kt:43, TravelerRuntime.kt:10. |

Kriteria P1: izin/token/account binding dan delivery native untuk FC-01; form edit dengan konfirmasi dan recovery untuk FC-02; URL kanonis, halaman web tujuan, parser serta asosiasi domain/signing untuk FC-11; pilihan peserta yang eligible dan pemindahan sekali per intent untuk FC-12; overlay/countdown dan explicit read-only probe yang mempertahankan draft tanpa replay mutasi untuk FC-13.

**P2 — komposisi, state dan pemulihan yang belum sesuai**

| ID | Temuan | Acuan / lokasi |
| --- | --- | --- |
| FC-03 | Wizard registrasi empat langkah sudah ada, tetapi judul/bantuan per langkah masih disederhanakan. DOB masih field teks, bukan aksi pemilih tanggal dan tampilan tanggal lokal. | [Profil](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=235-3251), [Data diri](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=235-3534); AccountScreens.kt:124/141. |
| FC-04 | Registrasi menampilkan dua HTML dokumen penuh dan satu flag persetujuan; belum ada daftar dokumen, buka/kembali, serta state sudah dibaca/siap seperti frame registrasi. LegalReviewScreen dari Settings adalah flow berbeda. | [Persetujuan registrasi](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=235-3861); AccountScreens.kt:153. Temuan ini visual/flow, bukan penilaian kepatuhan hukum. |
| FC-05 | Sukses/gagal simpan pengaturan masih berupa teks/panel generik atau langsung Back. Halaman hasil, ilustrasi dan aksi kembali/retry belum mengikuti frame. | [Minat diperbarui](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=318-5945), [gagal simpan profil](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=318-5582); ProfileScreens.kt:178, TravelerViewModel.kt:739. Frame318:5582 adalah gagal simpan jaringan, bukan dialog buang draft. |
| FC-06 | Konfirmasi lifecycle Trip ada, tetapi memakai AlertDialog generik. Sukses langsung Back; penolakan422sebelum tanggal mulai jatuh ke pesan validasi generik, bukan halaman “Trip belum bisa diselesaikan”. | [Belum bisa selesai](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=315-20924); TripScreens.kt:188, TravelerViewModel.kt:1674, TravelerComponents.kt:127. |
| FC-07 | Nama pengelola/anggota bisa kosong sehingga tampil “ · Pengelola” atau “ · Kamu”. Kontrak backend mengizinkan display_name kosong dan menyediakan username. | TripScreens.kt:157/172/340. Perbaikan: display name trim nonblank → @username publik → placeholder lokal. Jangan mengambil nama pribadi milik profil lain. |
| FC-08 | Kota administratif aktual GPS pada Home belum terhubung ke resolver/adapter. Default port membalas503DEVICE_AREA_UNAVAILABLE; lokasi katalog terdekat bukan pengganti kota aktual. | [Home](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=9-210); TravelerCatalogRepositories.kt:18, TravelerViewModel.kt:629. Melanjutkan AF-10 yang masih terbuka dari audit sebelumnya. |
| FC-09 | Draft Edit profil disimpan dengan remember lokal; Activity recreation membuang nama/username/kewarganegaraan yang belum disimpan dan menampilkan nilai server. | ProfileScreens.kt:131. Bukti source; recreation khusus kasus ini belum dijalankan dalam audit ini. Jangan menyimpan password/foto besar ke Bundle untuk memperbaikinya. |
| FC-10 | Tinjau publikasi belum mengikuti urutan callout, cover dan metadata Figma; Izinkan salinan menjadi checkbox ketiga, padahal desain memakai switch dan dua acknowledgement. Guard publish/cover readiness existing tetap ada. | [Tinjau publikasi](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=113-2058); ItineraryScreens.kt:227/239. |
| FC-14 | Halaman wajib update aplikasi dan gagal buka Google Play belum diimplementasikan. Kontrak pemicu minimum versi dari server juga belum ditetapkan dalam audit ini. | [Wajib update](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=135-2445). Mengirim app-version pada request saja tidak menyediakan flow update. |
| FC-15 | Reader artikel menempatkan tombol komentar sebelum intro/subtitle; Figma menempatkan intro dahulu. | [Artikel](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-7976); ArticleScreen.kt:46. Frame ini memang tidak memuat penulis/tanggal terbit, sehingga absennya dua metadata tersebut tidak dihitung sebagai gap. |

Kriteria rinci, sumber satu per baris dan batas bukti masing-masing tersedia di findings.json. Perubahan aturan username, kelayakan, versi server atau sumber geografi memerlukan kontrak produk/backend yang sesuai; contoh teks Figma tidak mengubahnya.

**Alur dan komponen yang sudah ditemukan**

Source aktif sudah mencakup login wajib/pemulihan sesi; registrasi/verifikasi/resend; Home; tiga feed Community; Explorer/pemilih wilayah; arsip/detail Spot, galeri nyata, rating unknown dan komentar/balasan; detail lokasi beserta daftar Open Trip; itinerary/day/Stop, publikasi/copy/share-link; create Trip, banner dan kalender; undangan/aplikasi/lifecycle/recovery; Profile/profil publik/tab/saved; dokumen dan penghapusan akun; Quest/detail/progres/aktivitas serta kelompok; Passport/QR/badge/statistik; Collection dan artikel; laporan/moderasi/banding. Keberadaan source ini tidak menerima seluruh state atau provider nyata.

Uji fixture pada audit ini memeriksa contoh inbox, profil publik, All Spot, Quest detail, Passport, Collection, Community gagal/retry, slider Quest Home, komentar/laporan itinerary, login wajib, pembacaan dokumen yang sudah disetujui, status Trip dan crop native. Seluruh903frame, GPS Samsung, FCM nyata, provider email dan semua transaksi backend tidak diuji.

**Permintaan banner dan status Trip yang berjalan bersama audit**

- Banner baru mempunyai pratinjau crop dengan geser, pinch/zoom dan rotasi sebelum upload. Cancel tidak mengunggah; foto dikirim setelah crop dikonfirmasi dan Trip terkonfirmasi dibuat. Rasio pratinjau/export sama dengan hero400:168; hero mengikuti lebar viewport agar hasil tidak dicrop ulang pada layar sekitar411dp. Foto lama tetap memerlukan dipilih ulang untuk mengubah area crop.
- Jadwal memakai schedule_state server dalam zona Trip, terpisah dari lifecycle active. Upcoming menjadi Terjadwal/Trip akan datang; ongoing Sedang berlangsung; ended Menunggu penyelesaian; unknown tidak ditebak dari jam ponsel. Completed/cancelled tetap mengalahkan snapshot jadwal.
- Geometri dan preview mengikuti Figma134:2933/316:5971. Interaksi crop adalah pilihan eksplisit pemilik; viewport360×151,2mengikuti rasio hero, berbeda dari preview seleksi360×165pada frame lama agar pilihan tidak terpotong kembali. Status label dibuat read-only karena mapped FilterChip membutuhkan aksi klik; tidak dipasang handler kosong.
- Bukti crop memakai gambar sintetis, bukan foto anak/pengguna. Uji native memeriksa warna area terpilih pada bytes hasil export, rasio dan jumlah create/upload; ini bukan klaim upload crop baru ke storage backend nyata.

**Bagikan dan kecocokan dengan web — FC-11, development terverifikasi**

Pemilik memilih Web Traveler di `dekaulitz/com.github.floopel.prjct`. Implementasi Web berada pada checkout terpisah `feature/mobile-public-sharing`, base main `58a570799e47222fb0529c2e5d869bbb152f0390`; checkout utama tidak diganti. GitHub environment production `TRAVELER_SITE_URL` terverifikasi `https://floopel.com`. Pemeriksaan HTTP langsung mengembalikan 503 dengan Retry-After 60 pada 14 November 2026.

Android membentuk URL HTTPS locale id/en dari identitas otoritatif: `/open-trips/{id}`, `/spots/{slug}`, `/quests/{slug}`, `/u/{username}`, `/public-itineraries/{slug}`. Web menambah reader Open Trip anonymous/view-only; `/trips/{id}` tetap khusus anggota. URL API JSON dan bearer share itinerary tidak dijadikan URL Open Trip. MainActivity menangani cold/warm Intent; Root menunggu sesi/login, persetujuan dan recovery, lalu membuka reader tanpa mutasi.

Development memakai `https://77f6-103-145-244-255.ngrok-free.app`; origin API tetap terpisah. Public assetlinks 200 sesuai package `.dev` dan sertifikat signing APK. Android `pm verify-app-links --re-verify` menghasilkan **verified**; resolver default menunjuk MainActivity. Tidak memakai `pm set-app-links`. Reader web ID/EN, preview → Spot → Back serta reflow 320px diperiksa dengan backend lokal nyata. Laporan Web memuat batas perbandingan shell existing dengan proposal Figma.

Empat native Compose test membuktikan pending link saat login, reader sesudah submit login fixture, pergantian target hangat tanpa replay dan URL dalam payload Community/Quest. Ini bukan klaim uji MainActivity end-to-end memakai akun nyata. Emulator dibuka kembali pada login; alur klik link melalui Chrome belum dituntaskan karena browser meminta persetujuan first-run. Percobaan membuka URI lewat ADB ditolak peninjauan persetujuan otomatis dengan alasan yang dikembalikan hanya `blocked by policy`; verifikasi domain/resolver dan instrumentation tetap dijalankan melalui jalur terpisah.

Production memerlukan deployment reader/assetlinks serta verifikasi package/signing distribusi. iOS Universal Links belum dihubungkan. FC-11 tetap **PARTIAL**, bukan lulus production.

**Metadata Artikel sesuai Figma**

Frame [Android / Artikel276:7976](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=276-7976) tidak menampilkan nama penulis atau tanggal publikasi. Metadata yang ada adalah lokasi, estimasi waktu baca dan jumlah komentar. Android mempertahankan susunan metadata tersebut. FC-15 membahas urutan intro dan tombol komentar yang terbalik; ketiadaan penulis/tanggal bukan gap terhadap frame ini.

**Verifikasi dan batas saat checkpoint audit**

Gradle Wrapper: developmentDebug assemble, AndroidTest assemble, lint; productionRelease assemble dan lint lulus. Host suite **652 test PASS, 0 failure/error/skipped**. Lint masing-masing **0 error dan 47 warning**. Native link/share pada APK final **4/4 PASS**; run crop/status dan audit keluarga sebelumnya mempunyai checkpoint tersendiri. [Manifest verifikasi](traveler-android-audit/completeness-20261114/verification.json) mencatat run, hasil historis gagal, batas artifact dan digest log; hasil lintas checkpoint tidak dilabel sebagai satu full-suite pada APK final.

Emulator 5580: Android 15,1080 × 2400,density 420. Crash renderer host dipulihkan melalui cold boot software GPU tanpa wipe data. Dialog Windows Security ditutup sesuai instruksi pemilik; laporan crash tidak dikirim. Native proof tidak menyatakan seluruh artwork/data sesuai pixel di semua viewport. Samsung fisik dan iOS/Mac: NOT_RUN pada checkpoint ini.

Pengecualian desain yang sudah diputuskan pemilik tetap berlaku: toolbar Profile/profil publik/itinerary pinned/sejajar; jumlah thumbnail hanya foto API yang nyata; crop diatur sebelum upload;5peserta+1pengelola; durasi0menit valid; mandatory login. Tidak ada rekaman layar, commit/push atau komentar PR dari audit ini.

APK development final terpasang di 5580, SHA-256 `124AC46BA2595909B7CF13E37BFB552CA2CE8A8606FED7C7B613B32088FE91FC`,28.213.271 byte. Checksum APK terpasang cocok. File [Drive yang sama](https://drive.google.com/file/d/1kpCv0dCHpoCZ2pByePkdUvIG6t1VMvL9/view?usp=drivesdk) diperbarui dan ukuran/ID/folder diverifikasi melalui readback; checksum remote tidak dikembalikan connector. Data aplikasi tidak dihapus.

Bukti visual native crop: [pilihan banner Trip](traveler-android-audit/completeness-20261114/portrait-selection.png). Snapshot source beserta hash disimpan pada [source-freeze.json](traveler-android-audit/completeness-20261114/source-freeze.json).
