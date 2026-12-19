# Jarvis Assistant (Android, Kotlin)

Asisten suara untuk Android. Sistem hanya aktif setelah kata kunci **"Jarvis"** terdengar.

## Fitur

- Wake word "Jarvis" offline (Vosk, tanpa akun atau API key) lewat foreground service. Model suara kecil (sekitar 40 MB) diunduh otomatis oleh workflow Actions saat build; untuk build lokal di Android Studio, unduh `vosk-model-small-en-us-0.15` dari alphacephei.com/vosk/models dan taruh isinya di `app/src/main/assets/model-en`.
- UI melayang (overlay) muncul saat dipanggil.
- Perintah suara: `Jarvis buka <nama app>` dan `Jarvis tutup <nama app>`. Daftar app ditambahkan manual lewat UI.
- Suara AI: Text-to-Speech Android (bahasa Indonesia, nada berat).
- Keamanan lapis kedua: password (hash PBKDF2) + sidik jari / wajah lewat BiometricPrompt sistem.
  - Layar utama Jarvis bisa dikunci.
  - Tiap app di daftar bisa ditandai "kunci": membukanya lewat Jarvis butuh verifikasi dulu.

## Mode ngobrol

Di Pengaturan, aktifkan **Mode ngobrol**, pilih Claude atau Gemini, lalu tempel API key. Perintah bawaan (buka/tutup app, jam) tetap diproses lokal; ucapan lain dijawab AI dengan suara. Setelah menjawab, Jarvis menunggu pertanyaan lanjutan sampai kamu diam atau berkata "sudah" / "terima kasih" (maksimal 8 giliran). Riwayat percakapan diingat sampai 5 menit tanpa bicara.

- Claude: key dari console.anthropic.com (berbayar). Model bawaan `claude-haiku-5-5`.
- Gemini: key dari aistudio.google.com (ada paket gratis). Model bawaan `gemini-flash-latest`; jika muncul "model tidak ditemukan", isi kolom nama model dengan nama yang tertera di AI Studio.
- Privasi: suara diproses layanan suara Google; teks dikirim ke penyedia AI pilihanmu. API key tersimpan di penyimpanan privat app.

## Desain UI

Tampilan mengikuti skill `ui-designer`: tema gelap bergaya HUD dengan token semantik di `res/values/colors.xml` dan `dimens.xml`, skala tipografi kecil (5 gaya), komponen seragam (kartu, tombol utama/sekunder/bahaya, input), serta status yang selalu memakai teks selain warna. Target sentuh minimal 48dp, fokus terlihat, dan label terhubung ke input untuk pembaca layar. Ada keadaan kosong (daftar aplikasi) dan galat yang muncul langsung di kolom yang salah.

## Batasan Android (jujur)

- **Tutup app**: Android tidak mengizinkan app biasa mematikan app lain. Perintah "tutup" memakai Accessibility Service untuk kembali ke layar beranda.
- **Bukan pengganti layar kunci sistem**: verifikasi hanya berlaku untuk Jarvis dan app yang dibuka lewat Jarvis.
- Wajah memakai biometrik sistem; tersedia hanya jika perangkat mendukung dan sudah didaftarkan.
- Proyek ini belum pernah dikompilasi di lingkungan pembuatnya, jadi kemungkinan ada galat kecil saat build pertama.

## Cara pakai di Codespace

1. Upload ZIP ke Codespace, lalu: `unzip jarvis-assistant.zip && cd jarvis-assistant`
2. Push ke GitHub:
   ```
   git init && git add . && git commit -m "Jarvis"
   git branch -M main
   git remote add origin https://github.com/<user>/<repo>.git
   git push -u origin main
   ```
3. Buka tab **Actions** di GitHub, tunggu workflow "Build APK" selesai, unduh artifact `jarvis-debug-apk`, pasang di HP.

Alternatif: buka folder ini di Android Studio dan klik Run.

## Setelah terpasang

1. Buka Jarvis > **Pengaturan**: atur password dan aktifkan sakelar yang diinginkan (opsional: mode ngobrol).
2. Beri izin "tampil di atas aplikasi lain" dan aktifkan layanan aksesibilitas Jarvis.
3. Kembali ke layar utama, **Tambah Aplikasi**, lalu **Aktifkan Jarvis** (pertama kali butuh beberapa detik untuk menyiapkan model suara).
4. Coba ucapkan: "Jarvis" ... "buka WhatsApp".

## Struktur kode

| File | Fungsi |
| --- | --- |
| `JarvisService.kt` | Wake word, dengar perintah, balas suara |
| `CommandProcessor.kt` | Parsing perintah buka/tutup dan balasan |
| `TtsManager.kt` | Suara AI (Text-to-Speech) |
| `OverlayView.kt` | UI melayang saat Jarvis dipanggil |
| `LockActivity.kt` | Verifikasi sidik jari / wajah / password |
| `SecurityManager.kt` | Hash password dan sesi verifikasi |
| `SettingsActivity.kt` | Menu pengaturan |
| `JarvisAccessibilityService.kt` | Aksi "kembali ke beranda" untuk perintah tutup |

## Ide pengembangan berikutnya

- Suara AI lebih natural lewat layanan TTS cloud.
- Jawaban percakapan lewat API model bahasa.
- Kunci otomatis app tertentu setiap kali dibuka (butuh Usage Access, tidak hanya lewat Jarvis).
