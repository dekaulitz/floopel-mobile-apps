# Peta Traveler Android

## Acuan produk dan visual

Peta dasar menggunakan Maps SDK for Android yang sudah dikonfigurasi per environment. Semua pin dan pencarian lokasi berasal dari repository Floopel, bukan Google Places/Geocoding/Routes. Key tetap dibatasi ke package, sertifikat, dan Maps SDK Android masing-masing environment.

Frame Figma pada file `ifQcOxbjGTXw9aNH2JGl9g`:

- Explorer: `5:284`, panel ringkas `16:475`, panel penuh `313:5166`, varian subregion `796:11095`/`840:11615`.
- Pencarian/hasil/kosong: `313:5334`, `313:5427`, `313:5533`.
- Lokasi perangkat/tidak tersedia: `313:5739`, `313:5834`.
- Detail Spot: `36:696`, slot `54:1001`; Detail Lokasi: `53:945`, slot `53:1054`. Varian komentar/Spot lain memakai komposisi peta detail yang sama.

Slot detail memiliki padding horizontal 20 dp, tinggi peta 238 dp dan radius 16 dp. Explorer memakai panel dengan tiga posisi, handle dan pencarian tetap di atas, konten vertikal dan rail horizontal. Komponen form, pencarian, discovery, tombol, top bar, serta navigasi bawah memakai design system yang ada. Ilustrasi pencarian dan izin diekspor dari frame Figma; basemap ilustratif digantikan provider nyata sesuai permintaan pemilik produk.

## Boundary dan kepemilikan

`TravelerMapRenderer` hanya menerima koordinat, kamera, pin, padding, dan callback tanpa tipe Google SDK. `MainActivity` menyediakan renderer Android dan adapter lokasi foreground. Common UI/domain tidak mengimpor Maps SDK atau API permission Android. Host iOS belum menyediakan renderer; API default tetap kompatibel dan menampilkan kondisi peta tidak tersedia.

`AndroidTravelerMap` mempertahankan satu `MapView` selama komposisinya hidup. Lifecycle, saved-state, dan low-memory diteruskan ke SDK; listener dilepas dan callback terlambat diabaikan setelah dispose. Kamera hanya dipindahkan saat key kamera berubah. Perubahan rail, loading, pencarian, atau pin tidak membuat ulang view. Marker diperbarui berdasarkan ID. Marker Spot yang memiliki cover memakai thumbnail lingkaran 38 dp berbingkai putih pada Explorer dan peta detail. Foto dicrop ke tengah tanpa mengubah rasio. Lokasi geografis mempertahankan indikator/keterangan lokasi.

`cover_url` opsional/nullable pada feed marker membawa cover publik Spot; klien lama yang belum menerima field ini tetap didukung. Foto rail dapat melengkapi marker dengan ID yang sama. Tidak ada detail-call per marker. URL media melewati resolver HTTPS yang sama dengan katalog. Unduhan thumbnail dibatasi empat pekerjaan bersamaan, memakai cache Coil yang sudah ada. Cache tambahan menyimpan maksimal 128 deskriptor ikon, tanpa memelihara salinan cache bitmap. Marker SDK yang sudah menerima foto mempertahankannya ketika deskriptor keluar dari cache; tidak ada batas delapan foto seperti implementasi sebelumnya. Foto yang gagal/belum tersedia memakai indikator sementara tanpa menghilangkan klik ke Spot.

`ExplorerViewModel` mengelola pencarian lokasi, konteks geografis, dan viewport secara terpisah. Permintaan viewport didebounce 300 ms melalui feed lean `/map/markers`; koordinat tanpa data valid tidak dibuat-buat. Viewport melintasi garis tanggal dipecah menjadi dua bbox dan pin dideduplikasi. Detail tidak difetch untuk setiap marker; klik baru membuka reader entitas terkait.

Pergantian lokasi membatalkan konteks sebelumnya; token generasi akun, versi permintaan, dan cancellation mencegah hasil lama menimpa state terbaru. Kamera dan data tetap tersimpan selama Back/pergantian tab pada owner yang sama. State panel dan scroll menggunakan saveable state milik Explorer. Retry menghormati `Retry-After`.

Lokasi perangkat hanya diminta melalui aksi pengguna. Tombol posisi membaca status izin dan provider saat ditekan: bila siap, ia langsung mencari fix dan menggeser kamera. Pada penggunaan pertama, adapter menampilkan izin sistem sambil mempertahankan Explorer. Halaman aktivasi hanya dipakai bila layanan lokasi dinonaktifkan; CTA dapat membuka pengaturan lokasi sistem, lalu melanjutkan setelah pengguna kembali. Penolakan izin atau kegagalan fix sementara dari Explorer ditampilkan di halaman yang sama. Konteks yang sama tidak dimuat ulang ketika hanya kamera perangkat yang berubah.

Adapter menerima coarse maupun fine, tidak melakukan tracking latar, dan menghentikan permintaan fix saat host berhenti. Provider yang tidak menerima izin approximate dilewati sehingga provider lain tetap dapat dipakai. Kebijakan ini terpisah dari bukti GPS Quest yang lebih ketat. Penolakan/ketidaktersediaan tetap menyediakan pencarian manual. Lokasi tidak dicatat ke log atau dijadikan histori; posisi kamera dapat masuk state pemulihan layar.

## Verifikasi

Test `ExplorerStateTest` mencakup debounce viewport, respons viewport/detail lama, pergantian akun, pembatalan lokasi, konteks lokasi terdekat tanpa mengubah pusat kamera perangkat, bbox lintas garis tanggal, serta retry dan retensi kamera saat Back.

Jalankan Gradle Wrapper untuk host test Traveler, assemble/lint Traveler dan Partner development. Untuk konfigurasi production yang tersedia, jalankan assemble/lint Traveler production release juga. Bukti provider di development harus dibedakan dari build production; build berhasil tidak membuktikan endpoint production atau deployment provider publik.

Pada emulator, periksa tile/pin, tidak adanya POI Google, ketiga posisi panel, pan/zoom, rail, pencarian berhasil/kosong, klik pin ke reader, peta detail, dan Back. Pengujian TalkBack/perangkat fisik serta kompilasi/pengujian iOS di macOS/Xcode tetap merupakan gate terpisah.

Rujukan resmi: [lifecycle MapView](https://developers.google.com/android/reference/com/google/android/gms/maps/MapView), [menyembunyikan fitur](https://developers.google.com/maps/documentation/android-sdk/hiding-features), [anchored dragging Compose](https://developer.android.com/develop/ui/compose/touch-input/pointer-input/drag-composables), dan [pembatasan key Maps](https://developers.google.com/maps/documentation/android-sdk/get-api-key).
