# Kontrak API Mobile Traveler

Apps 6.3.0 menambahkan gulir berkelanjutan untuk pencarian global `GET /search` dan Traveler `GET /mobile/travelers/search`. Kirim `pagination=cursor&limit=20` tanpa `page` atau `per_page`. Permintaan pertama tidak menyertakan `cursor`. Untuk memuat hasil berikutnya, kirim nilai `meta.next_cursor` sebagai `cursor` dengan kata kunci dan filter yang sama. Nilai `null` menandai akhir daftar. Simpan cursor setiap pencarian secara terpisah dan buang saat sesi berganti. Jika server menolak cursor dengan 422, mulai lagi dari awal saat pengguna mengetuk Coba lagi.

Sejak Apps 6.2.0, pemetaan 20 ikon dan warna kategori Explorer untuk sementara ditulis langsung di backend pada `internal/modules/catalog/domain/category/marker.go`. Belum ada pengaturan Admin. Respons `GET /map/markers` dan `GET /categories` membawa `marker_icon_key` dan `marker_color` opsional. Android memilih gambar lokal berdasarkan kunci, lalu slug kategori untuk server lama atau kunci yang belum dikenal. Tanpa kategori atau gambar yang cocok, gunakan penanda netral. Jika warna bukan RGB enam digit dengan awalan `#`, gunakan palet gambar terpilih. Peta cukup membaca respons area yang terlihat sekali, tanpa mengambil kategori per Spot.

Apps 6.1.0 memakai `first_published_at` untuk urutan dan tanggal publikasi pertama. Detail menampilkan `last_published_at` hanya bila ada revisi. Pada respons lama, gunakan `published_at`. Waktu perubahan draf `updated_at` tidak menentukan urutan publik.

Pemilik membuka `GET /itineraries/{id}/versions` dan pratinjau `GET /itineraries/{id}/versions/{publication_id}`. Penanda `is_current` menunjukkan versi terbaru meski publikasi sudah ditarik. Setelah konfirmasi, kirim `POST /itineraries/{id}/versions/{publication_id}/restore` dengan `Idempotency-Key` UUID, `confirm: true` dan `draft_token` persis dari pratinjau. Pemulihan hanya mengubah draf. Bila respons hilang, periksa draf sebelum mencoba lagi. Jika terjadi konflik, tinjau ulang versi dan minta konfirmasi baru.

Apps 6.0.0 memisahkan sampul profil dan avatar. Kirim satu foto yang sudah dipangkas ke `POST /me/profile-banner-uploads`, periksa `GET /me/profile-banner-uploads/{upload_id}` sampai siap, lalu baca lagi `GET /me`. Setelah `DELETE /me/profile-banner` berhasil, tampilkan doodle bawaan. Profil pemilik dan profil publik membaca `banner_url` masing-masing. Untuk profil terbatas yang dibuka langsung, tampilkan hanya username, avatar dan sampul. Tanpa `counts`, hentikan pembacaan galeri, progres dan relasi.

Apps 5.15.0 menambahkan foto pengelola publik serta tiga informasi opsional pada Open Trip, yaitu `meeting_area`, `activity_label`, dan `solo_friendly`. Filter `solo_friendly=true` memilih Trip yang secara eksplisit mengizinkan peserta ikut sendiri sebelum paginasi. Kelayakan mengajukan permohonan tetap mengikuti `can_apply`. Saat mengedit, abaikan kolom yang tidak berubah dan kirim `null` untuk menghapus nilainya.

Apps 5.14.0 menambahkan notifikasi diskusi dua arah. Baca detail notifikasi, lalu gunakan `focus_id` di utas Open Trip untuk membuka komentar atau balasan yang dituju.

Apps 5.13.0 menggabungkan 14 operasi Follow Friend untuk relasi, Feed, Cerita, pengaturan aktivitas, mute dan pencarian Traveler dengan diskusi Open Trip. Skema `Notification` mencakup tujuan sosial. [Manifest](snapshot.json) mencatat sumber dan indeks 36 contoh respons untuk tiga tahap Follow.

Apps 5.12.0 mendukung diskusi di `/comment-threads/open_trip/{trip_id}`. Gunakan ID Open Trip dari detail publik. Komentar dan balasan dengan `is_organizer: true` menampilkan badge Pengelola. Jika penanda tidak ada, sembunyikan badge. Baca jumlah komentar beserta balasan dari `/total` saat panel dibuka dan sesudah berhasil mengirim. Like dan laporan memakai ID komentar seperti pada Artikel dan Spot.

Apps 5.9.0 menambahkan [Follow Friend tahap 1](../docs/handoff/traveler-follow-friend.md) di `/mobile/follows`. Kelima operasi memakai sesi Traveler native. Tindakan tulis memerlukan UUID `Idempotency-Key` dan pembacaan ulang status. Penghitung publik `counts.followers` bersifat opsional. Angka nol sah. Saat fitur nonaktif, layanan mengembalikan 404 netral dan menghilangkan penghitung publik. [Manifest](snapshot.json) mencatat hash sumber, snapshot parsial dan 13 contoh uji terisolasi.

Apps 5.6.0 menambahkan pencarian publik berhalaman untuk Spot, Lokasi, Koleksi, Quest, Open Trip dan Artikel. Klien lama memakai `GET /search` dengan `page` dan `per_page` tanpa `limit`. `meta.pagination` mencakup semua kelompok. Identitas hasil adalah pasangan jenis dan ID. Buka Open Trip dengan ID publik. Permintaan lama tanpa parameter halaman tetap mencakup tiga jenis tanpa total.

Paket OpenAPI 3.1 untuk pengembangan Android Traveler dan iOS Traveler. Snapshot berasal dari kontrak backend pada branch lokal aktif `main` tanggal 6 November 2026, termasuk perubahan Apps dan identitas native yang belum di-commit. Paket memuat bentuk request/response, parameter, security, status/error, pagination dan schema untuk integrasi pada layer data fitur pemilik.

## File dan cakupan

| File | Server relatif | Operasi | Pemakaian |
| --- | --- | --- | --- |
| [openapi-mobile.json](openapi-mobile.json) | `/` | 17 | Identitas native mencakup login, refresh, logout, challenge Google dan onboarding, registrasi, verifikasi email/OTP, username, nationality, pemulihan password, serta konteks penghapusan akun di `/api/mobile/v1/auth/...`. Status keamanan dan penautan Google memakai path `/api/apps/v1/me/...`. |
| [openapi-apps.json](openapi-apps.json) | `/api/apps/v1` | 183 | API produk Traveler meliputi Follow Friend, katalog Location/Spot/Collection/Content, pencarian, profil/Passport, consent/legal, saved places, itinerary/publication/sharing, Trip/open trip/application, Quest/kelompok/attestation/execution, komentar/report, media dan notifikasi/push. |
| [snapshot.json](snapshot.json) | N/A | N/A | Branch/revision sumber, status working tree, hash sumber/hasil ekspor, jumlah path/operasi, seleksi operasi/security dan normalisasi. |

Total **200 operasi pada 174 entri path** dalam dua dokumen. Operasi Trip untuk organizer, anggota dan pelamar tetap termasuk kemampuan Traveler. Endpoint Apps `/auth/nationalities` dipakai `NativeAccountApi` pada branch lokal. Endpoint `/auth/logout-all` menyediakan pengelolaan sesi Traveler dengan `nativeBearer`.

Pembaruan aditif 14 November 2026 menyinkronkan **hanya** schema `MapMarker`/`MapMarkers` dari handoff backend: `cover_url` opsional dan nullable memuat thumbnail cover publik Spot, tanpa permintaan detail per marker. Provenance dan hash sumber pembaruan tercatat pada `snapshot.json`. Bagian snapshot lainnya tetap berasal dari ekspor sebelumnya; pembaruan marker ini tidak menyatakan seluruh dokumen sudah menjadi kontrak backend v2.

Delta Trip pada tanggal yang sama menambahkan deskripsi `starts_on`/`ends_on` pada `CreateTripRequest` dan `UpdateTripRequest`, serta respons 422 create/update dari backend. Tanggal akhir harus sama dengan atau setelah tanggal mulai dan hari ini menurut zona waktu Trip; tanggal mulai boleh lampau. Setelah format/urutan/zona sah, tanggal akhir lampau memakai HTTP 422, kode `VALIDATION`, dan `details: [{field: "ends_on", code: "not_in_past", ...}]`. Mobile memetakan field/code ke pesan lokal, tanpa bergantung pada teks `detail`. Delta ini juga tidak menyinkronkan seluruh snapshot ke v2.

Pembaruan 22 November 2026 menyinkronkan challenge, login, dan penyelesaian onboarding Google dari kontrak native backend v3.0.0. Aplikasi meminta challenge sebelum membuka pemilih akun Google, lalu mengirim ID token dan `challenge_id` bersama. Setiap percobaan ulang memakai challenge baru. Jika email cocok dengan akun yang belum ditautkan, HTTP 409 `GOOGLE_LINK_REQUIRED` mengarahkan pengguna ke login Floopel. Proof onboarding sebelumnya memerlukan login Google ulang. APK lama memerlukan build baru saat backend menerapkan kontrak ini. Rincian sumber tercatat di [snapshot](snapshot.json).

Mobile v3.1.0 menambahkan penautan Google dari Keamanan akun setelah login Floopel. `GET /api/apps/v1/me/security` memberi status kata sandi dan tautan. `POST /api/apps/v1/me/identities/google/challenge` menerbitkan nonce terikat sesi untuk penautan. `POST /api/apps/v1/me/identities/google` memverifikasi ulang kata sandi dan kecocokan email Google dengan akun pemilik sesi. Respons sukses mengonfirmasi `google_connected` pada sesi yang sama. Jika hasil submit belum diketahui, baca ulang status keamanan sebelum membuka percobaan baru. Semua percobaan baru meminta challenge baru. [Rincian snapshot](snapshot.json)

Pembaruan pagination 23 Desember 2026 menyinkronkan `GET /api/apps/v1/me/itineraries` dari kontrak Apps 3.3.0 pada commit backend `a5daa71`. Parameter `page` dan `per_page` bersifat opsional dengan nilai default 1 dan 20, serta maksimum 100 item per halaman. Respons sukses `ITINERARIES` memuat array `data` dan `meta.pagination` wajib berisi `page`, `per_page`, `total`, dan `total_pages`. Urutan memakai `updated_at DESC, id DESC`. Daftar kosong memiliki `total: 0` dan `total_pages: 0`. Traveler membaca semua halaman sampai selesai sebelum menyimpulkan daftar itinerary atau meninjau record pemulihan. Envelope sukses dan meta kanonis dibatasi pada operasi ini, dengan security `nativeBearer` sesuai proyeksi Traveler. Provenance, hash, dan cakupan delta tercatat di [snapshot](snapshot.json).

Apps 5.3.0 menambahkan `GET /mobile/gamification/quest-group-history`. Server menentukan kelompok yang selesai dan siapa yang berhak melihatnya. Aplikasi menggunakan waktu `completed_at` dan judul Quest yang diizinkan. Riwayat tidak memberi akses ke anggota atau detail kelompok aktif. Layanan versi lama tanpa endpoint ini tetap dapat membuka daftar kelompok dan undangan.

Apps 5.4.0 menambahkan `description` dan `question_count` pada ringkasan Quest di `GET /gamification/quests` dan `GET /gamification/me/quests`. Kartu di area peta memakai deskripsi publik sesuai bahasa permintaan. Jumlah pertanyaan nol tetap sah. Jika jumlah tidak tersedia atau jenis aktivitas beragam, kartu menampilkan jumlah aktivitas. Klien tidak perlu mengambil detail per kartu. Sampul resmi berasal dari `cover_image` bila tersedia. Contoh publik memakai `null` dan contoh terautentikasi menghilangkan kolom ini untuk menguji respons versi lama.

Apps 5.2.0 menyediakan daftar kategori Spot aktif di `GET /categories` dengan label sesuai bahasa. Saat pengguna memilih kategori tanpa kata kunci, Pencarian memakai `GET /spots` dengan `category` dan `location_id` opsional sebelum paginasi. Untuk minimal tiga karakter, `GET /search` menggabungkan `kinds=spot`, `category` dan `location_scope` opsional. Semua kategori menghilangkan parameter `category`.

Pembaruan Apps 5.1.0 menambahkan `has_gps` pada ringkasan katalog Quest publik dan katalog akun. Tab Check-in meminta `has_gps=true` bersama filter aktif sebelum penghitungan total dan pembagian halaman. Semua tidak menyertakan parameter itu. Penanda ini tidak memberikan akses ke koordinat, radius, atau bukti aktivitas.

Pembaruan 26 Desember 2026 mengikuti Apps 5.0.0 lokal untuk visibilitas Spot tersimpan. Pemilik memakai `GET /me/saved-spots` dan jumlah dari `meta.pagination.total`. Pengunjung memakai `counts.spots` dan `GET /profiles/{username}/spots` hanya jika `saved_spots_visible` bernilai `true`. Bila penanda tidak ada pada server lama, sembunyikan angka dan daftar dari pengunjung. Izin `privacy.show_saved_spots` bawaan nonaktif. Kirim hanya perubahan eksplisit melalui `PATCH /me/settings`. Pembatasan seluruh profil tetap berlaku.

Pembaruan Apps 4.6.0 menambahkan `POST /comments/{id}/reports` ke kontrak untuk laporan komentar dan balasan.

Pembaruan katalog Open Trip 25 Desember 2026 mengikuti Apps 4.5.0 lokal untuk `GET /api/apps/v1/open-trips`. `OpenTrip.route_preview` opsional memuat satu atau dua nama kunjungan publik sesuai urutan, termasuk kunjungan ulang. Tampilkan jam hanya dari `first_arrive_time` yang dikirim server. Jika ringkasan tidak ada, pakai `preview_spot` tanpa mengambil detail rute per kartu. Skema detail dan keamanan Traveler tetap sama. [Snapshot](snapshot.json) mencatat hash sumber dan hasil seleksi.

Pembaruan banding 24 Desember 2026 menyelaraskan skema `Appeal` dengan Apps 4.4.1 lokal. Field `decision_code` tetap opsional. Nilai `null` hanya berlaku untuk status `submitted` atau `under_review`. Sesudah keputusan, kode yang dikirim harus berupa `uphold`, `restore`, atau `request_changes`. [Snapshot](snapshot.json) mencatat sumber dan hash pembaruan ini.

Pembaruan Profil publik 24 Desember 2026 mengikuti Apps 4.0.0 lokal. Pemilik dan pengunjung menerima data publik yang sama. Profil tersembunyi, nonaktif atau hilang mengembalikan 404 untuk profil, progress, lencana dan Quest selesai. Daftar `GET /profiles/{username}/itineraries` dan `GET /profiles/{username}/spots` memakai `page` dan `per_page` dengan `meta.pagination`. Untuk profil terbatas, keduanya kosong dengan total nol. `counts.spots` menghitung Spot publik unik dari publikasi terkini. `stop_count` pada ringkasan itinerary boleh nol. Data simpanan pribadi hanya berasal dari akses privat. Proyeksi dan hash tercatat di [snapshot](snapshot.json). Penerapan server belum diverifikasi.

Pembaruan Home 24 Desember 2026 mengambil tiga perubahan dari kontrak lokal Apps 3.7.0. `GET /api/apps/v1/itineraries` mendukung `day_count=1` sebelum pagination. Pada `GET /api/apps/v1/collections`, `spot_count` menghitung anggota Spot publik langsung, termasuk Spot tanpa foto. `preview_images` opsional berisi hingga tiga media Spot berbeda sesuai urutan anggota. Home memakai `cover_image` saat pratinjau kosong dan menampilkan `member_count` sebagai jumlah item bila server belum mengirim `spot_count`. [Snapshot](snapshot.json) mencatat sumber lokal dan hash perubahan ini. Ketersediaan di server development perlu diperiksa terpisah.

Seleksi mengeluarkan identitas Web yang mempunyai padanan native, sitemap, liveness, webhook provider, anonymous itinerary claim Web dan static page Web. Kontrak Console Admin dan Console Partner tidak disertakan. Daftar operasi yang dikeluarkan beserta alasannya tercatat pada manifest.

Security requirement hanya memuat alternatif native/public yang sudah tersedia pada kontrak sumber. Alternatif autentikasi cookie serta parameter cookie/CSRF Web dikeluarkan dari proyeksi ini. Komponen yang tidak lagi dirujuk dipangkas dengan menelusuri dependensi kedua dokumen bersama-sama; schema dan field yang masih digunakan tetap mengikuti sumber.

## URL dan penggunaan dua kontrak

Gabungkan origin API environment dengan `servers.url` dan path operasi. Jangan menambahkan `/api/apps/v1` dua kali. Server pada operation atau path item menggantikan server tingkat dokumen. Route delivery `/media/variants/{token}` dan `/media/restricted-variants/{token}` memakai override server `/`.

Contoh origin sintetis `https://api.example.invalid`:

- Native login: `POST https://api.example.invalid/api/mobile/v1/auth/login`.
- Katalog: `GET https://api.example.invalid/api/apps/v1/locations`.
- Profil pemilik: `GET https://api.example.invalid/api/apps/v1/me`.
- Eksekusi Quest: `POST https://api.example.invalid/api/apps/v1/mobile/gamification/quests/{quest_id}/start`.
- Media: `GET https://api.example.invalid/media/variants/{token}`.

Simpan kedua dokumen berdampingan. Kontrak native mereferensikan komponen bersama melalui `./openapi-apps.json`; import setiap spec dengan base URI file yang benar agar resolver/codegen menemukan referensi tersebut.

## Sesi, header dan akses

- Autentikasi native memakai operasi pada `openapi-mobile.json`, dengan `X-App-Platform: ANDROID` atau `IOS` sesuai host. Refresh/logout mengirim `refresh_token` pada body sesuai operasi. Token dan proof tidak disimpan pada source, BuildConfig, resource, log, URL atau contoh credential nyata.
- Metadata `X-App-Platform` dan `X-App-Version` berasal dari host/build. Metadata bukan bukti attestation atau otorisasi; signed channel token tetap diverifikasi server. Ikuti required/enum pada operasi, termasuk perbedaan native auth dan endpoint Apps bersama.
- Private Apps memakai `Authorization: Bearer <native_access_token>` sesuai security scheme `nativeBearer`. Onboarding memakai `nativeOnboarding`; context penghapusan akun memakai `nativeDeletionContext` sesuai kombinasi security dan header yang didefinisikan operasi.
- Credential eksekusi Quest memakai `questExecutionBearer`, terpisah dari identity access token. Dapatkan melalui challenge/attestation/credential flow yang didefinisikan spec. Onboarding dan account-deletion context juga mempunyai purpose/lifetime tersendiri.
- iOS memakai adapter App Attest existing dengan `QUEST_IOS_APP_ID` dan `QUEST_IOS_VERSIONS` yang lengkap. Server memverifikasi App ID, environment, distribution category dan versi; konfigurasi kosong menonaktifkan eksekusi iOS, konfigurasi parsial/invalid menolak startup. Snapshot tidak membuktikan konfigurasi environment atau perangkat sudah siap.
- Proyeksi security berlaku untuk consumer native. Deskripsi sumber yang membahas channel Web tetap dibaca sesuai channel; seleksi paket tidak mengubah policy cookie/CSRF pada backend.
- `Idempotency-Key`, revision/version, expected timestamp dan header multipart mengikuti operasi terkait. Request yang hasilnya belum diketahui direkonsiliasi lewat kontrak recovery pemilik; jangan membuat key baru atau retry mutasi otomatis tanpa aturan operasi.
- Public/private access, consent, ownership, membership, moderation, state dan capability tetap diperiksa backend. Role UI atau keberadaan object ID bukan izin akses.

## Bentuk data dan respons

- Operasi Google v3 mengirim `meta` dan `data` pada respons sukses. Respons `application/problem+json` membawa `code` dan rincian terstruktur. Operasi pada snapshot awal juga mendokumentasikan envelope `meta/error/data`. Gunakan kode dari respons terstruktur untuk memilih perilaku. HTTP 204 tidak diparse sebagai JSON. Respons biner dan redirect mengikuti media type operasi.
- Bedakan field absent, null dan array kosong. Jangan mengisi field required yang hilang dengan data fiktif. UUID, enum, timestamp, satuan dan nullable/required mengikuti schema.
- Visibilitas read itinerary mengikuti state distribusi `private`, `unlisted`, atau `public`; enum ini tidak memberi akses ke working plan pengguna lain. Guard owner atau publikasi eligible tetap berlaku.
- Durasi Stop 0 menit valid pada working plan dan publikasi. `duration_minutes:0` tetap nol pada snapshot publik; `null` berarti durasi tidak ditentukan, bukan nol.
- Hasil pencarian dan nearby Spot tanpa rating tetap mengirim `reference_rating:null`. Metadata media `placeholder.blurhash` dan `dominant_color` yang tidak tersedia dihilangkan pada pencarian, list/detail Spot, gallery dan nearby; bila hadir nilainya string.
- `GET /locations/{id}` menerima UUID atau slug. UUID menghasilkan `LocationDetail` dengan `geo`, `counts`, `children` dan `spots:[]`; slug menghasilkan `LocationPublicDetail` dengan `centroid_lat`, `centroid_lng`, `boundary` dan `timezone`. Pilih bentuk sesuai identifier yang diminta; jangan menganggap kedua proyeksi identik.
- `locations[]` adalah projection server pada entitas yang mendefinisikannya; Spot tetap memakai `location_id` tunggal. Query `location_id` memilih wilayah beserta descendant menurut reader. Jangan mengirim field derived sebagai input atau mengubah geography public snapshot menjadi working plan privat.
- Body HTML Content/Quest yang memang rich text mengikuti kontrak sanitasi; field plain text tidak dianggap HTML. DTO transport dipetakan ke model domain dan state presentasi pada owner fitur.
- Descriptor media memakai logical ID, capability/variant dan metadata yang disediakan backend. Pilih variant sesuai penggunaan; jangan merakit storage key, menggunakan original/staging, atau menganggap metadata pemrosesan sama dengan delivery siap.
- Pertahankan pagination, cursor/count, source order, empty state dan error state sesuai operasi. Jangan menghitung total dari ukuran satu page atau memfilter ulang page untuk menggantikan filter server.
- Hormati `Retry-After`, no-store dan scope credential. HTTP401/403/409/422/429/503 mengikuti kode/meaning operasi; network failure atau timeout tidak membuktikan mutasi dibatalkan.

## Handoff notifikasi ke reader berizin

Push membawa `notification_id`. Baca `GET /notifications/{notification_id}` untuk memperoleh `target_url` terkini dari registry server, lalu buka reader berdasarkan tujuan tersebut:

| Tujuan | Reader Apps | Identitas |
| --- | --- | --- |
| `/me/trip-notices/{notice_id}` | `GET /me/trip-notices/{notice_id}` | Lifecycle `member_removed`, `cancelled` atau `schedule_changed`; notice milik penerima. |
| `/trip-applications/{application_id}` | `GET /trip-applications/{application_id}` | Status pengajuan yang boleh dibaca penerima/organizer. |

`Notification.id` adalah ID inbox, berbeda dari ID source pada tujuan. Contoh `lifecycle_member_removed`, `lifecycle_schedule_changed_applicant` dan `lifecycle_cancelled_applicant` pada reader/list inbox berpasangan dengan named examples `OwnedTripNotice` pada reader status. Reader tetap memeriksa ownership dan tidak memberi akses Trip penuh kepada mantan anggota atau pemohon. `current_member` merupakan fakta terkini; pembukaan Trip penuh tetap memerlukan pemeriksaan akses server.

Kirim `PUT /notifications/{notification_id}/read` dengan **ID inbox asli** hanya setelah detail tujuan yang berizin berhasil ditampilkan. Loading, error, target null atau tujuan tidak tersedia tidak membuat acknowledgement. GET notifikasi/status tidak menandai read.

## Pemeriksaan paket

Jalankan dari root repository:

```sh
node api-contract/check-examples.mjs
node --test api-contract/check-examples.test.mjs
```

Guard semantik ini memakai Node bawaan dan menolak `example` + `examples` bersamaan pada Media Type/Parameter Object. Guard melengkapi validasi OpenAPI 3.1, resolver lintas dokumen dan validasi contoh JSON Schema/format; bukan pengganti pemeriksaan tersebut.

## Provenance dan pembaruan

Sumber: repository [backend Floopel](https://github.com/dekaulitz/com.github.floopel.prjct), folder `application/api-contract`. Snapshot diambil dari branch `feature/local-session-delivery-20261107` pada commit `1658157a5c076714bfe1ca55919d74ae7bb0027c`. Kontrak dan dependensi yang dicatat sudah berada pada commit sumber tersebut; gunakan hash setiap file pada [manifest](snapshot.json) untuk mengidentifikasi sumber dan hasil proyeksi secara tepat.

Ekspor memakai UTF-8/LF. Koreksi kontrak sudah diterapkan pada sumber lokal; dependensi DTO placeholder pencarian/Spot dan hash guard juga tercatat pada manifest. Response `GET /me/trips` 200 sudah berbentuk Response Object pada kontrak kanonis, dengan `Cache-Control:no-store`, sehingga ekspor tidak lagi memerlukan normalisasi response khusus. Field request/response yang dipertahankan cocok dengan sumber setelah seleksi channel native.

Saat sinkronisasi berikutnya, cocokkan kontrak pada branch lokal yang dituju dan kebutuhan Traveler, terapkan seleksi operasi/security pada manifest, lalu telusuri ulang komponen lintas dokumen. Perbarui hash/jumlah dan tinjau perubahan field/error/version. Validasi OpenAPI 3.1 serta seluruh relative reference dari base URI file dan periksa contoh JSON terhadap schema/format. Metadata historis `x-*` pada sumber tidak membuktikan runtime environment sudah memakai revision yang sama.

Snapshot/validasi kontrak tidak membuktikan backend telah dideploy, provider native tersedia atau aplikasi telah mengimplementasikan seluruh flow. Perubahan client berikutnya mengikuti [aturan repository](../AGENTS.md) dan verifikasi Android/iOS sesuai dampaknya.
