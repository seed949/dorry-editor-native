# Dorry Editor (Native)

Editor video Android **NATIVE** (Kotlin, 100% tanpa WebView) — seperti CapCut
versi sederhana. Dibangun sebagai pengganti Dorry Editor web
(`~/workspace/video-editor-apk/editor/`), dengan daftar fitur yang sama:

- Import video/foto/audio dari galeri (foto jadi klip still-image)
- Timeline: trim, split di playhead, hapus, susun ulang klip
- Rasio 9:16 / 16:9 / 1:1 / 4:5 / 3:4
- Teks/subtitle drama (posisi, ukuran, warna, keyframe posisi + opacity)
- Overlay/PiP (gambar/video, posisi + ukuran, chroma key, keyframe skala/rotasi)
- Trek audio + fade, rekam voiceover di dalam aplikasi
- Filter & adjust per klip: brightness, contrast, saturation, temperature
- Transisi: potong, fade hitam, dissolve
- Kecepatan per klip 0,5x–2x
- Efek: Ken Burns, blur background, reverse, freeze frame
- Export MP4 720p / 1080p / 4K lengkap dengan audio
- Autosave proyek (media + struktur tersimpan di penyimpanan aplikasi)

## Teknologi

- Kotlin + AppCompat, pratinjau Media3/ExoPlayer
- Export lewat **FFmpegKit** (AAR prebuilt, tanpa build NDK). Catatan:
  upstream `com.arthenica` dihapus dari Maven Central April 2025, jadi
  dipakai fork terpelihara `dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.7`
  (paket/API sama persis). Varian `-gpl` dipakai karena encoder `libx264`
  hanya ada di varian GPL; repo ini publik sehingga kewajiban copyleft
  GPL terpenuhi lewat kode sumber terbuka.
- Filter graph export adalah port setia `graph.js` versi web (sudah
  tervalidasi render sungguhan). Teks dirender jadi PNG lewat Canvas
  (bukan `drawtext`) supaya aman dari karakter `%` / `'`.
- Tanpa permission INTERNET untuk fitur inti — semua proses jalan di HP.

## Build

Push ke `main` memicu GitHub Actions (`.github/workflows/build-apk.yml`):
build debug APK, verifikasi `apksigner`, cek tidak ada WebView di dex dan
tidak ada permission INTERNET, lalu rilis ke GitHub Release
`v1.0.0-native`.

APK: https://github.com/seed949/dorry-editor-native/releases/download/v1.0.0-native/app-debug.apk
