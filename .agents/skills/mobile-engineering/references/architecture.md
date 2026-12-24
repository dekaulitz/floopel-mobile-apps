# Desain arsitektur mobile

Mulai dari sistem yang ada. Prinsip di bawah berlaku pada Android, iOS native, atau KMP sesuai targetnya; tidak mengharuskan satu framework maupun jumlah lapisan/modul tertentu. Identitas produk dan batas distribusi berada dalam instruksi repo.

## A1. Komposisi dan arah dependensi

Host aplikasi memiliki bootstrap, lifecycle, serta wiring layanan platform. Root produk/flow mengoordinasikan navigasi dan fitur. Library reusable tidak bergantung balik ke host atau fitur konsumennya. Core/design system tidak menjadi tempat pengumpulan seluruh implementasi aplikasi.

```text
Host / composition root -> fitur + implementasi adapter
Presentation           -> kontrak data/bisnis
Data / adapter         -> kontrak data/bisnis
Presentation           -> design system
```

Panah adalah dependensi kode, bukan urutan request. Constructor/factory memilih implementasi pada composition root. Graf modul/package tanpa siklus; fitur berkoordinasi melalui root atau kontrak kecil. Pisahkan modul berdasarkan cohesion, reuse, ownership, atau isolasi build yang nyata. [Pola modularisasi Android](https://developer.android.com/topic/modularization/patterns) adalah referensi, bukan kewajiban membuat modul per screen.

## A2. Tanggung jawab dan kontrak

| Area | Tanggung jawab |
| --- | --- |
| Presentation | Tampilan, state UI, aksi pengguna, dan pengikatan lifecycle |
| Domain bila diperlukan | Aturan bisnis, model, atau orkestrasi yang bermanfaat dipisahkan |
| Data | Repository/service boundary, mapping, penyimpanan, remote, serta sinkronisasi |
| Design system | Token, tema, dan komponen reusable tanpa repository/navigation produk |
| Native adapter | SDK/izin/penyimpanan platform di balik boundary yang dibutuhkan |

Aturan bisnis tidak bergantung pada Compose, SwiftUI/UIKit, transport DTO, atau database. Repository/protokol menyembunyikan detail sumber data; jangan menambah interface atau mapper tanpa boundary yang berbeda.

Use case/domain layer berguna untuk logika kompleks, reusable, atau orkestrasi. Screen statis tidak wajib memiliki ViewModel. Ini selaras dengan sifat bersyarat domain layer pada [rekomendasi Android](https://developer.android.com/topic/architecture/recommendations); SwiftUI/UIKit tetap mengikuti ownership yang sesuai, tanpa memaksakan MVVM.

## A3. Scope dan native boundary

Nyatakan lifetime dependency: aplikasi, sesi, flow, screen, atau satu operasi. Dependency singleton tidak boleh menahan Activity/controller/screen atau credential akun lama. Listener/delegate, resource native, dan scope mempunyai jalur cleanup.

Platform entry point menangani callback OS/SDK, lalu meneruskan hasil bertipe melalui boundary. Test double ditempatkan pada boundary yang dapat diganti. Pemilihan DI manual/framework mengikuti repo; perubahan lokal tidak membenarkan penggantian container.

Untuk source set, framework export, serta Kotlin–Swift interop, baca [multiplatform.md](multiplatform.md).

## A4. State dan aliran aksi

UI membaca state dan mengirim aksi ke pemiliknya. Bedakan state tampilan sementara, state flow yang dipertahankan, data persisten, dan status transaksi server. Bentuk state mencegah kombinasi mustahil, sambil memungkinkan konten lama tetap tampil ketika refresh gagal.

Gunakan mekanisme observasi sesuai stack: misalnya read-only StateFlow pada Kotlin atau model Swift terisolasi dengan mutation yang terkendali. Jangan menyamakan recomposition, evaluasi SwiftUI body, recreation, dan pemulihan process death.

Hasil bisnis penting dapat dipulihkan melalui state/data; jangan hanya bergantung pada event sekali lewat yang hilang saat UI tidak aktif. Efek sementara menggunakan mekanisme lifecycle sesuai toleransi kehilangan efek. Uji respons terlambat saat owner/akun berubah.

## A5. Navigation dan pemulihan

Root/flow memiliki navigation state dengan identitas yang stabil. Tab mengganti konten yang dimilikinya tanpa membuang owner induk tanpa kebutuhan. Perilaku stack, state per tab, toolbar, scroll, dan inset mengikuti kontrak produk.

Route membawa ID/argumen kecil yang divalidasi, bukan token, DTO besar, atau mutable object graph. Restored route/deep link hanyalah niat membuka resource: sesi dan akses diperiksa kembali sebelum data privat ditampilkan. Uji back/up, iOS swipe-back, modal, serta deep link pada platform terkait.

## A6. Data dan konsistensi

Tentukan sumber utama, freshness, invalidasi, serta rekonsiliasi per jenis data. Cache dipisahkan berdasarkan akun bila datanya privat. Offline read/write merupakan keputusan fitur, bukan default semua aplikasi.

Antrean tulis membutuhkan idempotency, konflik, dan pemulihan. Backend tetap menentukan hak akses serta hasil transaksi. [Offline-first Android](https://developer.android.com/topic/architecture/data-layer/offline-first) memberi pola sinkronisasi, bukan jaminan transaksi offline.

ID stabil, nullability, uang/presisi/rounding, serta perbedaan instant dan waktu lokal mengikuti makna bisnis. Jangan menghitung uang dengan floating point biner tanpa kontrak yang membenarkannya. Migrasi menjaga kompatibilitas data/protokol yang masih dipakai.

## A7. UI dan performa

Token dan komponen bersama mengurangi perbedaan yang tidak disengaja. Acuan desain repo menentukan visual; safe area, keyboard, fokus, aksesibilitas, dan gesture tetap mengikuti platform. Shared UI tidak otomatis memiliki perilaku native identik.

Daftar memakai identitas stabil ketika diperlukan; state/item tidak dibentuk ulang hanya akibat refresh tampilan. Optimasi mengikuti pengukuran. Jangan menambahkan Kotlin `@Stable`/`@Immutable`, Swift concurrency escape hatch, atau cache global untuk menyembunyikan kontrak mutable yang salah.

## A8. Evolusi dan keputusan

Catat keputusan besar sesuai proses ADR repo: perubahan batas produk/modul, storage/sinkronisasi, kontrak lintas konsumen, DI/navigation, atau komitmen platform. Sertakan konteks, pilihan, alasan, konsekuensi, migrasi/pemulihan, dan verifikasi.

Perubahan rutin tidak membutuhkan ADR baru. Dokumentasi keputusan tidak menciptakan approval tambahan; lanjutkan pekerjaan dalam otorisasi yang sudah tersedia. Standar ini adalah panduan, sedangkan enforcement compiler/CI perlu konfigurasi nyata.
