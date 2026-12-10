# KDC Android

App Android native untuk **KDC (Kukuh Dissertation Control)** yang hanya berisi
WebView ke https://kdc-2026.vercel.app/.

Semua konten diambil langsung dari web, jadi **setiap deploy ke Vercel otomatis
tampil di app** tanpa build ulang APK. Vercel mengirim
`Cache-Control: max-age=0, must-revalidate`, sehingga WebView selalu mengecek
versi terbaru saat online.

## Fitur

- Splash screen dan ikon adaptif (topi wisuda, warna `kdcPrimary` #1E3A8A).
- Tarik ke bawah untuk refresh (hanya aktif bila konten sudah di posisi paling atas).
- Tombol back mengikuti riwayat halaman (Dashboard → Agenda → back → Dashboard).
- Link luar (Google Drive, DOI, jurnal, Google Forms, mailto:) dibuka di app/browser terkait.
- Offline: menampilkan versi tersimpan terakhir; bila belum ada, muncul layar "Coba lagi".
- Otomatis memuat ulang bila app dibuka lagi setelah >30 menit di background.
- Link `https://kdc-2026.vercel.app/...` dari app lain bisa dibuka langsung di app.
- `localStorage` aktif: tema gelap dan checklist agenda tetap tersimpan.
- User-Agent ditambah `KDCAndroid/<versi>` bila web ingin mendeteksi app.

## Build

Buka folder ini di Android Studio, atau lewat terminal:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleRelease
```

Hasil APK: `app/build/outputs/apk/release/app-release.apk`

Pasang ke HP yang terhubung via USB:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

> Build release saat ini ditandatangani dengan debug key agar bisa langsung
> dipasang. Untuk Play Store, buat keystore sendiri dan ganti `signingConfig`
> di `app/build.gradle.kts`.

## Mengganti alamat web

Ubah `KDC_URL` di `app/build.gradle.kts` dan host pada intent-filter di
`app/src/main/AndroidManifest.xml`.

## Kapan perlu build ulang APK?

Hanya bila kode Android ini yang berubah (mis. ganti ikon, URL, atau perilaku
WebView). Perubahan isi KDC cukup di-deploy ke Vercel.
