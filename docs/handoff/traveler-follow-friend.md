# Follow Friend di Android Traveler

Acuan implementasi adalah PRD Follow Friend v0.11.2 dan [Figma Traveler V2 halaman 05](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/?node-id=3228-97861). Pengujian halaman ini terpisah dari audit 560 frame halaman 04.

## Aktivasi

Ketiga tahap nonaktif secara bawaan. Android development membaca tiga pilihan yang terpisah. Konfigurasi host iOS tidak berubah.

Untuk Android production, pilih satu tahap saat membuat paket melalui properti Gradle `floopelProductionFollowStage` atau variabel lingkungan `FLOOPEL_PRODUCTION_FOLLOW_STAGE`. Konfigurasi ini terpisah dari semua sakelar development. Gradle menolak tahap yang tidak valid.

| Tahap | Fitur dalam paket production |
| --- | --- |
| 0 (bawaan) | Semua fitur Follow nonaktif |
| 1 | Relasi dan jumlah pengikut |
| 2 | Tahap 1 ditambah Feed dan Cerita |
| 3 | Tahap 2 ditambah pencarian Traveler, Inbox sosial dan pengaturan notifikasi |

Periksa kesiapan layanan untuk tahap yang dipilih sebelum merilis paket. Opsi ini hanya mengatur klien. Akses dan pengiriman push tetap mengikuti kebijakan server.

| Properti Gradle untuk development | Environment variable | Efek |
| --- | --- | --- |
| `floopelDevelopmentFollowEnabled` | `FLOOPEL_DEVELOPMENT_FOLLOW_ENABLED` | Relasi dan hitungan Apps 5.9.0. |
| `floopelDevelopmentTravelerFeedEnabled` | `FLOOPEL_DEVELOPMENT_TRAVELER_FEED_ENABLED` | Memerlukan Follow juga. Mengaktifkan Feed dan Cerita pada paket uji Apps 5.10. |
| `floopelDevelopmentTravelerSocialEnabled` | `FLOOPEL_DEVELOPMENT_TRAVELER_SOCIAL_ENABLED` | Memerlukan Follow dan Feed. Mengaktifkan pencarian Traveler, notifikasi, preferensi dan lonceng per penulis untuk Apps 5.11. |

Untuk Samsung dengan Apps 5.9.0 gunakan hanya opsi Follow. Pertahankan origin API, konfigurasi Google serta Maps development yang sesuai. Tidak ada data uji atau pemilih akun di APK. Host tautan web memakai konfigurasi terpisah. Tanpa konfigurasi itu, akses profil lewat nama penulis di Community, penyelenggara Open Trip, atau pratinjau username dalam formulir undangan milik pengelola yang berhak. Mengetuk pratinjau membuka profil, hanya tombol Kirim undangan yang mengirim. Saat tidak ada akses tersebut, jangan memakai tautan dengan host API sebagai pengganti origin web.

Dari akun A buka profil B, pilih Ikuti dan konfirmasikan. Dari akun B buka Profil → Permintaan → Masuk. Terima permintaan dan periksa Pengikut B serta Mengikuti A setelah pemuatan ulang. Permintaan arah sebaliknya perlu persetujuan tersendiri. Gunakan dua sesi uji yang terpisah.

Kontrak final Apps 5.9.0 dan indeks 13 contoh telah dicocokkan dalam format LF dan CRLF. [Manifest snapshot](../../api-contract/snapshot.json) memuat hash pada bagian `follow_friend_update`. [Contoh untuk tes host](../../shared/features/traveler/src/androidHostTest/resources/follow-friend/index.json) sama dengan berkas backend. Respons privat mengikuti `private, no-store`. Saat fitur dimatikan, respons 404 bersifat netral dan penghitung publik tidak dikirim.

Sebelum aktivasi, periksa ketersediaan layanan dan kebijakan follow di lingkungan yang dituju. Uji dua sesi independen pada dua perangkat dan pastikan hasil privat hilang setelah logout atau pergantian akun. Jalankan kompilasi dan pengujian iOS pada macOS untuk perubahan commonMain.

## Integrasi tahap 1

| Alur | Sumber | Pemeriksaan Android |
| --- | --- | --- |
| Profil sendiri | GET /summary | Total Pengikut dan Mengikuti, jumlah Permintaan masuk dari incoming. |
| Profil publik | GET /profiles/{username} pada layanan follow dan counts.followers dari profil publik | Ikuti menggunakan target_ref dan username terakhir. Hanya outgoing mengubah status tombol. Nilai 0 ditampilkan, nilai tidak tersedia tidak diisi. |
| Daftar privat | GET /lists/{list} | Mulai pada halaman pertama, 20 baris per halaman. Arah dan status harus sesuai daftar. Relasi ditangguhkan hanya menyimpan ID permintaan serta arah. |
| Pengajuan | POST /requests | Konfirmasi eksplisit. Idempotency-Key berupa UUID per tindakan. |
| Perubahan relasi | PUT /requests/{request_id} | Terima, tolak, batalkan, berhenti, hapus, blokir dan buka blokir mengikuti arah yang diizinkan. Server menentukan akses. |

Kelima operasi memakai awalan `/api/apps/v1/mobile/follows` dan sesi native. Setelah perubahan, Android membaca ulang layar aktif. Halaman lain dimuat ulang ketika dibuka. Jika hasil pengiriman tidak pasti, aplikasi memeriksa keadaan terbaru tanpa mengirim ulang otomatis. Kunci percobaan yang belum terkonfirmasi hanya disimpan dalam memori untuk tindakan identik pada sesi yang sama. Status 429 menghormati Retry-After. Daftar yang kehilangan akses tidak mempertahankan baris lama.

## Verifikasi lokal

- Pindah dari profil B yang mendapat 429 ke profil C, lalu kembali ke B. Jeda tetap mengikuti `target_ref` B hingga tenggat dalam sesi yang sama. Server memeriksa kuota pengirim saat menghubungi C.
- Jika ada permintaan masuk di profil publik, **Tinjau permintaan** memeriksa ID permintaan pada daftar privat. Kembali tanpa mengambil keputusan harus mempertahankan kedua arah relasi.
- Saat kembali dari latar, profil publik diperiksa ulang. Jika akses dicabut, identitas dan tindakan lama harus hilang.
- Saat membatasi profil publik, periksa dampak privasi sebelum mengonfirmasi. Membatalkan konfirmasi mempertahankan draf dan tidak mengirim perubahan.

- `NativeFollowApiTest` memakai MockEngine dengan salinan 13 respons sintetis backend di `shared/features/traveler/src/androidHostTest/resources/follow-friend`. Dua sesi menguji permintaan silang, status kedaluwarsa, penolakan peran, pembatasan dan konflik. Variasi payload yang sengaja salah diuji terpisah.
- `NativePublicTravelerApiTest` memeriksa jumlah pengikut yang tidak tersedia, nol, positif dan negatif.
- `FriendControllerTest` memeriksa keputusan dua arah dengan dua pengendali sesi, pemulihan koneksi, idempotensi, pergantian akun, serta keadaan pratinjau.
- `TravelerFriendTest` menguji Compose dalam emulator terisolasi. Skenario tahap 1 memakai repositori uji khusus relasi. Skenario aktivitas memakai repositori uji di memori tanpa layanan push. Pratinjau menggunakan jam virtual untuk menguji autoplay tujuh detik dan tekan tahan.

Gunakan Gradle Wrapper dan tugas `:shared:features:traveler:testAndroidHostTest`. Jalankan `com.floopel.traveler.TravelerFriendTest` hanya pada paket uji terisolasi. Opsi pengambilan bukti visual memerlukan aset uji lokal dan tidak diperlukan untuk menjalankan tes biasa.

## Tahap 2 lokal

`NativeTravelerFeedApi` memakai sesi native yang sama dengan Follow. Tampilan memerlukan `TravelerFeedRepository`. Pengaturan push, mute dan navigasi inbox sosial memerlukan tahap 3. Jangan aktifkan tahap 2 ke layanan 5.9.0. Berkas uji 5.10.0 ada di androidHostTest dan tidak mengubah snapshot produksi.

| Operasi di bawah `/api/apps/v1/mobile/follows` | Perilaku yang diuji |
| --- | --- |
| GET `/feed` | Filter `kind=all\|itinerary\|open_trip`, limit 3 di Profil, 20 di Community. Penanda berikutnya berasal dari `next_cursor`. |
| GET `/stories` | Ringkasan penulis dengan `author_ref`, `author`, `story_count`, `latest_published_at` dan `has_unseen`. Tidak membaca setiap profil atau cerita saat membuka Home. |
| GET `/stories/{author_ref}` | Muat publikasi yang diizinkan ketika membuka penulis atau melanjutkan dari detail. Urutan saat menonton hanya menyimpan referensi, tanpa menyalin gambar. |
| PUT `/stories/items/{publication_ref}/seen` | Setelah kartu tampil. Tidak dikirim saat membaca daftar, pramuat atau gagal. Dapat diputar kembali tanpa tambahan publikasi. |

## Pemeriksaan Apps 5.10.0

[Indeks 16 respons sintetis](../../shared/features/traveler/src/androidHostTest/resources/traveler-feed/index.json) berasal dari worktree backend khusus Feed. Bandingkan SHA-256 sumber dengan versi lokal backend setiap kali kontrak berubah. Pada verifikasi 428, OpenAPI memakai SHA-256 `61478e99c501f8e342eb1d8ef2726a9497c1929f48a962d6705eed7cba741314` dan indeks memakai `e886e76ce9e1c01f6252c19231c6f873c147d306e4e8c3b54adc1f6e1cf43ed8`. Semua contoh hanya masuk tes host. Tidak ada token atau profil perangkat dalam contoh.

- Permintaan GET mengirim bahasa sesi melalui `Accept-Language` dan melewati cache. Kursor ada pada `data.next_cursor`, berisi string URL-safe atau null. Penanda disimpan pada pemirsa dan filter yang sedang aktif. Saat kembali dari detail, klien memuat ulang halaman dengan kursor baru sampai posisi gulir semula. Bila kursor tidak berlaku (422), daftar dimulai ulang satu kali dan tidak menggabungkan halaman dari dua hasil berbeda. Identitas publikasi dan penulis berbentuk UUID. Target itinerary memakai `target.slug`, sedangkan Open Trip memakai `target.trip_id` dan `trip_date` menurut kalender Trip.
- Penanda grup dan publikasi diproses terpisah. Pembaca melewati kelompok yang sudah ada di urutan sesi meski satu halaman seluruhnya tumpang tindih. Respons 404 saat menyimpan status satu tayangan memicu pembacaan ulang pada Home. Jika respons baru tiba setelah pindah penulis, pembaca tetap menampilkan penulis yang sedang dibuka. UI tidak memindahkan informasi ke sesi berikutnya.
- Contoh `seen` dan `retry` mengembalikan waktu pertama yang sama. Contoh `refreshed` mewakili Nara setelah melihat kedua cerita Ayu. Contoh `rani` memakai sesi terpisah. MockEngine memeriksa jalur, metode, parameter, body PUT kosong, header platform dan isolasi pemirsa. Ketersediaan lintas perangkat secara nyata masih memerlukan uji server terisolasi.
- Desain menampilkan rincian opsional seperti lokasi, jumlah Spot dan sisa kuota. Respons 5.10.0 memuat judul dan tanggal untuk Trip. Lokasi (`place`), rincian (`details`), label (`badge`), ringkasan dan sampul bersifat nullable. Jika null, elemen terkait disembunyikan tanpa membuat data pengganti. Klien menggunakan informasi yang benar-benar diterima. Status pendaftaran dimuat ulang di detail. Tidak ada permintaan detail per kartu.
- Backend menentukan waktu pertama Open Trip memenuhi syarat katalog, periode follow, blokir, moderasi dan publikasi terkini. Uji Android memakai proyeksi server simulasi. Uji tersebut tidak membuktikan jaminan database, pengiriman push, atau koneksi dua perangkat ke layanan aktif.

Jalankan `NativeTravelerFeedApiTest`, `FriendControllerTest` dan `TravelerFriendTest`. Pengujian UI memakai repository terisolasi. Untuk memeriksa izin tahap 1 saja, gunakan `relationsAloneDoNotEnableActivityFeedStoriesOrPush`. Untuk memeriksa penarikan satu item gunakan `withdrawnItemKeepsTheOtherStoryUntilItTooIsWithdrawn`. Jalur halaman lanjutan dan Kembali diuji oleh `revalidatesFilteredPagesAndRestoresScrollOnBack`. Verifikasi iOS memerlukan macOS/Xcode.

## Tahap 3 lokal

Saat membangun untuk perangkat development, impor `config/environments/development.env` dengan `tools/config/import-mobile-environment.ps1`. Cocokkan Web Client ID dengan audience Android di backend serta klien web pada berkas Google development. Periksa paket `com.floopel.traveler.dev` dan SHA-1 penanda tangan terhadap klien Android pada proyek Google yang sama. Perubahan origin API tidak mengharuskan penggantian ID ini. Jangan menimpa nilai yang sudah sesuai menggunakan properti lama.

- Pencarian nama dan @username dari Home memakai `/mobile/travelers/search`. Hasil profil dan katalog memiliki status pemuatan dan kegagalan terpisah.
- `NativeTravelerSocialApi` menyimpan empat preferensi di `/mobile/follows/preferences`. Lonceng pada profil memakai `/mobile/follows/requests/{request_id}/mute` hanya untuk relasi keluar aktif. Izin perangkat tetap terpisah.
- Ketukan notifikasi membaca ulang detail melalui sesi aktif. Hanya target terdaftar untuk jenis pesan yang sama dapat dibuka. Permintaan masuk dibaca dari daftar penerima. Status baca diperbarui setelah tujuan sah tampil, tanpa menyetujui permintaan.
- `NativeTravelerSocialApiTest` memakai respons sintetis Apps 5.11. `TravelerSocialPushTest` membuat notifikasi di memori untuk memeriksa isi layar kunci serta sasaran ketukan. Tes ini tidak mengirim ke FCM. Pengiriman langsung memerlukan konfigurasi Firebase tersendiri, izin perangkat dan binding yang sesuai.
