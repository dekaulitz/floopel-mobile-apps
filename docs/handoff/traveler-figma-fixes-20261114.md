**Perbaikan audit Figma Android Traveler — 14 November 2026**

13 temuan visual/flow sudah diperbaiki dan diverifikasi pada branch `feature/mobile-openapi-contracts`. AF-10 tetap **OPEN**: kota administratif aktual Home menunggu pilihan cakupan Indonesia/global dari pemilik dan resolver backend. Aplikasi menampilkan unavailable/retry selama belum dikonfigurasi; centroid katalog terdekat tidak dipakai sebagai kota perangkat.

[Acuan audit awal](traveler-figma-audit-20261114.md) dipertahankan sebagai bukti sebelum perubahan. [Manifest perbaikan](traveler-android-audit/fixes-20261114/manifest.json) menyimpan log, hasil terakhir setiap kasus native, hash source/APK, dan 15 gambar fixture. Ini bukan penerimaan menyeluruh seluruh 903 frame pada inventaris Figma.

| Temuan | Hasil |
| --- | --- |
| AF-01 | Picker mengikuti Figma 449:12800/12902/12998/13105/13212, selalu menawarkan rencana baru, dan dapat memilih hari yang tersedia. Create-and-add memiliki journal dua fase, checkpoint sebelum POST kedua, dan retry memakai key asli. Tiga regresi repository, native daftar kosong, serta tambah ke hari 3 dengan feedback/footer lulus. |
| AF-02 | Enam kotak digit dari satu editor, paste tersaring, resend/cooldown server, ilustrasi resmi dan tombol kembali tersedia. Verifikasi hanya dikirim setelah aksi pengguna. Keyboard ditutup saat CTA ditekan. Native register sampai verifikasi/resend serta host validasi/cooldown lulus. |
| AF-03 | Filter lokasi per feed serta tanggal Open Trip mencapai query/pagination. State antar feed terpisah. Native cari/pilih lokasi dan buka/batalkan kalender mempertahankan scope; regresi query/pagination host lulus. |
| AF-04 | Tanggal Trip menggunakan kalender revisi 337:7742/7923; filter tanggal memakai Material range picker 691:11264. Pendaftaran menggunakan pemilih tanggal/jam lokal zona Trip, tanpa input ISO. Native mempertahankan nama/tanggal draft dan recovery window; konversi leap year, lintas tengah malam, dan DST diuji. |
| AF-05 | Daftar milik pengguna memakai cover 148 dp, metadata, status dan CTA terkait. Trip saya memiliki ringkasan undangan dari API. Jumlah tidak direka bila pagination belum lengkap. Native membuka kartu itinerary dan Trip lulus. |
| AF-06 | Reader publik membedakan pemilik/pengunjung; hero 184 dp, identitas/metadata dan CTA di bawah viewport. Native membuktikan footer tidak berpindah saat daftar hari digulir. Guard copy publikasi sendiri dipertahankan. |
| AF-07 | Komentar itinerary/artikel memakai ID canonical pada repository komentar yang sama. Menu kurasi berisi Laporkan itinerary/Tutup; alasan memakai FloopelRadioRow yang dipetakan Figma. Preview, tinjau, detail opsional dan receipt terhubung repository. Native komentar/report serta host larangan mengirim ulang draft dengan hasil belum pasti lulus. |
| AF-08 | Artikel memiliki toolbar, hero 184 dp, metadata, komentar serta heading Spot/lokasi terkait sendiri. Native membuka reader dan target komentar content lulus. |
| AF-09 | Detail Open Trip menampilkan status/alasan pendaftaran dari server, jendela waktu lokal dan kapasitas 5+1. Native membuktikan canApply server mengatur aksi, bukan jam telepon. |
| AF-10 | OPEN: GPS/lifecycle/izin/Retry-After/stale result sudah diuji, tetapi port administratif belum dihubungkan ke resolver. Tidak ada fallback nearest, aktivasi provider baru atau perubahan DB. Keputusan cakupan sudah ditanyakan dan dikoordinasikan dengan chat backend. |
| AF-11 | Empty/network error Community memakai SVG resmi 192×128 di ruang tersisa. Native error/retry/empty lulus. |
| AF-12 | Asumsi viewport400dp dan rounding diperbaiki. Collection, artikel, Quest detail dan slider Quest lulus pada sekitar 411 dp dan 400 dp. Emulator dipulihkan ke 1080×2400/density 420. |
| AF-13 | Kartu Spot pada reader memakai varian tanpa panel abu-abu; rating tersedia/unknown tetap terlihat. Native reader kurasi, artikel dan daftar Spot lulus. |
| AF-14 | My Trip memakai hero 168 dp sesuai konteks rinci Figma, pengelola, kapasitas, peran dan anggota inline. Native membuka Trip serta memeriksa hero dan anggota lulus. |

Tambahan permintaan pemilik: slider Quest Home memakai kartu 304 dp, badge 44×51.333 dp, gap 12 dp dan metadata authoritative. Nol/satu item tidak diisi data contoh atau duplikasi; status owner yang belum diketahui tidak diklaim belum diambil. Rating Semua Spot memakai skor API, atau “—” bila tidak tersedia; tidak membuat rating 0. Keduanya lulus native. Pembacaan live Jalan Braga mengonfirmasi score 4.8, origin ai, suppressed false; ini rating referensi, bukan klaim agregat ulasan pengguna.

Validasi akhir: 628 host test, 0 gagal, 0 dilewati. 35 kasus native unik memiliki hasil terakhir PASS dalam beberapa run; subset 4 kasus juga lulus pada 400 dp. Log historis tetap menyimpan kegagalan locator/asinkron uji yang sudah diperbaiki dan diulang. Build dan lint developmentDebug serta productionRelease lulus; lint memiliki 0 error dan 46 warning pada masing-masing varian. Keberhasilan build production tidak membuktikan integrasi provider/layanan production.

Aset statis baru: verification_mail.svg 176×117.333, community_search.svg 192×128, community_search_alert.svg 192×128. Aset diunduh dari konteks Figma, dimensi root dipertahankan, dan tidak ada URL Figma sementara pada runtime. Foto/badge API tetap dinamis. Konversi zona memakai [kotlinx-datetime 0.7.1](https://github.com/Kotlin/kotlinx-datetime/releases/tag/v0.7.1) dan [TimeZone](https://kotlinlang.org/api/kotlinx-datetime/kotlinx-datetime/-time-zone/), untuk menghindari hitungan offset IANA manual.

APK development terpasang di emulator 5580 dan [file Drive yang sama](https://drive.google.com/file/d/1kpCv0dCHpoCZ2pByePkdUvIG6t1VMvL9/view?usp=drivesdk) diperbarui. Local SHA256 dan APK terpasang: 484926E9111DAE3B2F7E0A1F1302CAD4B43FD14470B7B9F3B73FCE791AA6A1B1. Ukuran Drive 28202438 byte dan MIME diverifikasi melalui metadata; connector tidak menyediakan checksum remote. Folder dan sharing tidak diubah.

iOS: NOT_RUN pada Windows; shared code memerlukan Mac/Xcode atau CI Mac. Samsung fisik: NOT_RUN karena tidak tersambung. Pengujian native memakai repository fixture, tidak membuktikan pengiriman email, GPS fisik, atau transaksi provider nyata. Task ini belum membuat commit/push.
