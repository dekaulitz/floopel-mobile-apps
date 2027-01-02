# Traveler Android · Jurnal Jogja

## Acuan desain

Gunakan [Floopel Mobile, halaman 04](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=2275-71438) dan [komponen](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=2290-83583). Halaman 01 adalah arsip.

- [Detail Open Trip](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=2278-71530) dan [Buat Open Trip](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=2278-71636)
- [Trip privat](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=2278-71612), [tinjauan](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=2278-71644) dan [jadwal harian](https://www.figma.com/design/ifQcOxbjGTXw9aNH2JGl9g/Floopel-Mobile?node-id=2482-91361)

## Implementasi

Formulir privat dan publik berbagi editor jadwal di `shared/features/traveler`. Ketuk baris catatan di bawah Spot untuk memasukkan, mengubah atau menghapus catatan dan durasi. Urutan mengikuti hari dan posisi. Saat rute berubah sebelum dibuat, aplikasi menyalin itinerary dan mengikat persetujuan ke ID stop yang dikembalikan server. Jika koneksi terputus di antara permintaan, periksa pemulihan dan itinerary parsial sebelum membuat salinan baru.

Pada tinjauan Open Trip, jam dan durasi serta catatan Spot memiliki persetujuan terpisah. Keduanya nonaktif secara bawaan. `approved_schedule` pada Apps 3.6.0 hanya berisi nilai yang disetujui. Tip dan catatan perjalanan tetap di itinerary anggota. Rute publik hanya membaca `GET /open-trips/{trip_id}/spots` beserta cursor. Sampul, bilah atas, pengelola, periode, kuota, peserta, deskripsi dan rute memakai proyeksi publik.

## Verifikasi berikutnya

1. Jalankan `node api-contract/check-examples.mjs`, tes host `:shared:features:traveler:testAndroidHostTest`, build dan lint DevelopmentDebug. Uji UI melalui `TravelerOpenTripScheduleDesignTest`. Tangkapan disimpan ke direktori eksternal aplikasi `files/audit-schedule/`. Foto lokal opsional bernama `borobudur-local.jpg` dan `borobudur1-local.jpg`.
2. Bandingkan tampilan terang, gelap, layar sempit dan teks besar dengan halaman 04. Uji tombol Kembali, pelaporan, status pendaftaran serta pemindahan Spot antartanggal.
3. Tes host dan tangkapan emulator memakai data simulasi. Verifikasi dengan backend Apps 3.6.0 yang telah dipasang di lingkungan uji, termasuk akun nonanggota, penggantian urutan, persetujuan usang dan pemulihan operasi. Build dan pengujian iOS memerlukan Mac dengan Xcode.
