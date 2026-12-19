package com.stretchplay

import android.content.Context

/** Small translation table (English / Indonesian). Keys map to (english, indonesian). */
object L {
    var lang = "en"

    fun load(ctx: Context) {
        lang = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("lang", "en") ?: "en"
    }

    fun save(ctx: Context, value: String) {
        lang = value
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("lang", value).apply()
    }

    fun t(key: String): String {
        val p = TABLE[key] ?: return key
        return if (lang == "id") p.second else p.first
    }

    fun f(key: String, vararg args: Any): String = String.format(t(key), *args)

    private val TABLE: Map<String, Pair<String, String>> = mapOf(
        "app_sub" to ("DISPLAY STRETCH" to "DISPLAY STRETCH"),
        "sec_display" to ("DISPLAY" to "TAMPILAN"),
        "sec_game" to ("SELECT GAME" to "PILIH GAME"),
        "sec_engine" to ("ENGINE" to "MESIN"),
        "sec_renderer" to ("RENDERING" to "RENDERING"),
        "renderer_backend" to ("RENDER BACKEND" to "JALUR RENDER"),
        "renderer_auto" to ("AUTO" to "OTOMATIS"),
        "renderer_gles2" to ("OPENGL ES 2.0" to "OPENGL ES 2.0"),
        "renderer_gles3" to ("OPENGL ES 3.x (DEVICE MAX)" to "OPENGL ES 3.x (MAKSIMAL PERANGKAT)"),
        "renderer_vulkan" to ("VULKAN · NATIVE" to "VULKAN · NATIVE"),
        "renderer_vulkan_available" to ("Vulkan device ready for RGBA blit: %s · API %s · %d device(s). Android surface compatibility is checked when starting." to "Perangkat Vulkan siap untuk blit RGBA: %s · API %s · %d perangkat. Kompatibilitas surface Android diperiksa saat dijalankan."),
        "renderer_vulkan_hint" to ("Native Vulkan swapchain renderer. Frames are copied through CPU RGBA staging for compatibility; direct HardwareBuffer import is not enabled yet." to "Renderer swapchain Vulkan native. Frame disalin melalui staging RGBA CPU untuk kompatibilitas; impor HardwareBuffer langsung belum diaktifkan."),
        "renderer_vulkan_soon" to ("VULKAN · NATIVE BACKEND IN DEV" to "VULKAN · BACKEND NATIVE DALAM PENGEMBANGAN"),
        "renderer_angle" to ("ANGLE (SYSTEM DRIVER)" to "ANGLE (DRIVER SISTEM)"),
        "renderer_vulkan_detected" to ("hardware feature detected" to "fitur perangkat terdeteksi"),
        "renderer_vulkan_unknown" to ("not reported by Android" to "tidak dilaporkan Android"),
        "renderer_vulkan_checking" to ("Checking native Vulkan support…" to "Memeriksa dukungan Vulkan native…"),
        "renderer_vulkan_ready_probe" to ("Vulkan device: %s · API %s · %d device(s). Android Hardware Buffer import is available. Rendering pipeline is still in development." to "Perangkat Vulkan: %s · API %s · %d perangkat. Impor Android Hardware Buffer tersedia. Jalur rendering masih dikembangkan."),
        "renderer_vulkan_no_ahb" to ("Vulkan device: %s · API %s · %d device(s), but Android Hardware Buffer import is missing. Native renderer is not available." to "Perangkat Vulkan: %s · API %s · %d perangkat, tetapi impor Android Hardware Buffer tidak tersedia. Renderer native belum tersedia."),
        "renderer_vulkan_unavailable" to ("Vulkan unavailable: %s" to "Vulkan tidak tersedia: %s"),
        "renderer_vulkan_error" to ("Vulkan probe error: %s" to "Kesalahan pemeriksaan Vulkan: %s"),
        "renderer_engine_required" to ("Choose and authorize Root, ADB, or Shizuku before changing the system graphics driver." to "Pilih dan izinkan Root, ADB, atau Shizuku sebelum mengubah driver grafis sistem."),
        "renderer_driver_applying" to ("Applying the per-app graphics driver setting..." to "Menerapkan pengaturan driver grafis khusus aplikasi..."),
        "renderer_driver_failed" to ("Could not change the graphics driver: %s" to "Tidak dapat mengubah driver grafis: %s"),
        "renderer_restart_title" to ("Restart StretchPlay" to "Mulai ulang StretchPlay"),
        "renderer_restart_message" to ("Android selects ANGLE when the app process starts. Close StretchPlay completely and open it again to activate the selected driver. This setting applies only to StretchPlay." to "Android memilih ANGLE saat proses aplikasi dimulai. Tutup StretchPlay sepenuhnya lalu buka kembali untuk mengaktifkan driver pilihan. Pengaturan ini hanya berlaku untuk StretchPlay."),
        "renderer_angle_restart" to ("ANGLE is configured for StretchPlay. Fully close and reopen the app to activate it. ANGLE availability depends on the Android system image." to "ANGLE telah dikonfigurasi untuk StretchPlay. Tutup aplikasi sepenuhnya lalu buka kembali untuk mengaktifkannya. Ketersediaan ANGLE bergantung pada sistem Android."),
        "renderer_hint" to ("Selected: %s. Android reports OpenGL ES support up to %s. Auto requests the highest supported major version; the graphics driver chooses the available 3.x minor version. Vulkan still needs a separate native rendering path." to "Pilihan: %s. Android melaporkan dukungan OpenGL ES hingga %s. Auto meminta versi mayor tertinggi yang didukung; driver grafis menentukan versi minor 3.x yang tersedia. Vulkan masih membutuhkan jalur rendering native tersendiri."),
        "sec_overlay" to ("OVERLAY" to "OVERLAY"),
        "sec_background" to ("BACKGROUND PROTECTION" to "PERLINDUNGAN LATAR BELAKANG"),
        "battery_settings" to ("OPEN BATTERY SETTINGS" to "BUKA PENGATURAN BATERAI"),
        "battery_unrestricted" to ("Battery status: Unrestricted ✓" to "Status baterai: Tidak dibatasi ✓"),
        "battery_optimized" to ("Battery status: Optimized · may be restricted" to "Status baterai: Dioptimalkan · mungkin dibatasi"),
        "battery_settings_fail" to ("Could not open battery settings on this device." to "Tidak dapat membuka pengaturan baterai di perangkat ini."),
        "background_note" to ("Choose StretchPlay in the battery settings and set it to Unrestricted / Don't optimize if your device offers that option. Some brands also have separate Auto-start or Background activity controls. This reduces restrictions but cannot prevent Android from stopping the app in every situation." to "Pilih StretchPlay di pengaturan baterai lalu atur ke Tidak dibatasi / Jangan optimalkan jika tersedia. Beberapa merek juga memiliki pengaturan Mulai otomatis atau Aktivitas latar belakang. Ini mengurangi pembatasan, tetapi tidak menjamin Android tidak akan pernah menghentikan aplikasi."),
        "aspect" to ("ASPECT RATIO" to "RASIO LAYAR"),
        "display_mode" to ("DISPLAY MODE" to "MODE TAMPILAN"),
        "mode_stretch" to ("Stretch (Fullscreen)" to "Stretch (Layar Penuh)"),
        "mode_fit" to ("Fit (Black Bar)" to "Fit (Bilah Hitam)"),
        "resolution" to ("RESOLUTION" to "RESOLUSI"),
        "refresh" to ("REFRESH RATE" to "REFRESH RATE"),
        "dpi" to ("DPI" to "DPI"),
        "native" to ("NATIVE" to "ASLI"),
        "custom" to ("CUSTOM" to "KUSTOM"),
        "custom_ratio" to ("CUSTOM ASPECT RATIO (W:H)" to "RASIO KUSTOM (L:T)"),
        "custom_resolution" to ("CUSTOM RESOLUTION (REFERENCE SIZE)" to "RESOLUSI KUSTOM (UKURAN ACUAN)"),
        "auto" to ("AUTO" to "OTOMATIS"),
        "games" to ("GAMES" to "GAME"),
        "all_apps" to ("ALL APPS" to "SEMUA APP"),
        "app_orientation" to ("APP ORIENTATION" to "ORIENTASI APLIKASI"),
        "landscape" to ("LANDSCAPE" to "LANDSKAP"),
        "portrait" to ("PORTRAIT" to "POTRET"),
        "loading_apps" to ("Loading apps…" to "Memuat aplikasi…"),
        "apps_count" to ("%d apps · tap to select" to "%d aplikasi · ketuk untuk memilih"),
        "no_games" to ("No apps marked as games. Showing all apps." to "Tidak ada app bertanda game. Menampilkan semua."),
        "invalid_size" to ("INVALID SIZE" to "UKURAN TIDAK VALID"),
        "deploy_pick" to ("SELECT A GAME" to "PILIH GAME"),
        "deploy_go" to ("DEPLOY  ▸  %s" to "DEPLOY  ▸  %s"),
        "engine_hint_none" to ("Choose how StretchPlay gets permission." to "Pilih cara StretchPlay mendapat izin."),
        "engine_hint_root" to ("Runs through root. No other app needed." to "Berjalan lewat root. Tidak perlu aplikasi lain."),
        "engine_hint_adb" to ("Built-in, no root. Needs Android 11+ and Wi-Fi. Pair once, reconnect after every reboot." to "Bawaan, tanpa root. Butuh Android 11+ dan Wi-Fi. Pairing sekali, sambungkan ulang setiap HP restart."),
        "engine_hint_shizuku" to ("Uses the Shizuku app. Start Shizuku first." to "Memakai aplikasi Shizuku. Jalankan Shizuku dulu."),
        "pair" to ("PAIR" to "PAIRING"),
        "connect" to ("CONNECT" to "SAMBUNGKAN"),
        "st_choose" to ("● CHOOSE ENGINE" to "● PILIH MESIN"),
        "st_root_ready" to ("● ROOT READY" to "● ROOT SIAP"),
        "st_checking" to ("● CHECKING…" to "● MEMERIKSA…"),
        "st_no_root" to ("● NO ROOT · TAP" to "● TANPA ROOT · KETUK"),
        "st_adb_old" to ("● NEEDS ANDROID 11+" to "● BUTUH ANDROID 11+"),
        "st_adb_pair" to ("● PAIR FIRST" to "● PAIRING DULU"),
        "st_adb_ok" to ("● ADB CONNECTED" to "● ADB TERHUBUNG"),
        "st_adb_tap" to ("● ADB PAIRED · TAP" to "● ADB SUDAH PAIR · KETUK"),
        "st_shiz_off" to ("● SHIZUKU OFF" to "● SHIZUKU MATI"),
        "st_shiz_old" to ("● UPDATE SHIZUKU" to "● UPDATE SHIZUKU"),
        "st_shiz_grant" to ("● TAP TO GRANT" to "● KETUK UNTUK IZIN"),
        "st_shiz_ok" to ("● SHIZUKU READY" to "● SHIZUKU SIAP"),
        "st_error" to ("● ERROR" to "● ERROR"),
        "t_choose_engine" to ("Choose an engine first (section 02)." to "Pilih mesin dulu (bagian 02)."),
        "t_pick_game" to ("Select an app first." to "Pilih aplikasi dulu."),
        "t_not_ready" to ("Engine is not ready. Tap the status badge." to "Mesin belum siap. Ketuk badge status."),
        "t_custom_invalid" to ("Custom size must be 200–4000 px." to "Ukuran kustom harus 200–4000 px."),
        "t_need11" to ("The ADB engine needs Android 11 or newer." to "Mesin ADB butuh Android 11 atau lebih baru."),
        "t_start_shizuku" to ("Start Shizuku first." to "Jalankan Shizuku dulu."),
        "t_shiz_denied" to ("Permission denied. Allow StretchPlay in the Shizuku app." to "Izin ditolak. Izinkan StretchPlay di aplikasi Shizuku."),
        "t_root_hint" to ("Allow root for StretchPlay in your root manager. If you denied it before, reopen the app." to "Izinkan root untuk StretchPlay di aplikasi root manager. Kalau pernah menolak, buka ulang aplikasi."),
        "t_connecting" to ("Connecting…" to "Menyambungkan…"),
        "t_adb_connected" to ("ADB connected." to "ADB terhubung."),
        "t_adb_fail" to ("Could not connect. Turn on Wireless debugging and use Wi-Fi." to "Gagal menyambung. Aktifkan Wireless debugging dan pakai Wi-Fi."),
        "t_pair_ok" to ("Paired! Now tap CONNECT." to "Pairing berhasil! Sekarang ketuk SAMBUNGKAN."),
        "t_pair_fail" to ("Pairing failed: %s" to "Pairing gagal: %s"),
        "pair_title" to ("Pair with Wireless debugging" to "Pairing lewat Wireless debugging"),
        "pair_steps" to (
            "1. Connect to Wi-Fi and turn on Wireless debugging in Developer options.\n2. Tap 'Pair device with pairing code'. Keep that screen open.\n3. Pull down the notification 'StretchPlay pairing' and type the 6-digit code in it.\n\nStretchPlay finds the pairing port automatically (a few seconds)." to
                "1. Sambungkan ke Wi-Fi dan aktifkan Wireless debugging di Opsi Pengembang.\n2. Ketuk 'Pair device with pairing code'. Biarkan layar itu terbuka.\n3. Tarik notifikasi 'StretchPlay pairing' dan ketik kode 6 digit di sana.\n\nStretchPlay menemukan port pairing otomatis (beberapa detik)."
            ),
        "open_dev" to ("DEVELOPER OPTIONS" to "OPSI PENGEMBANG"),
        "close" to ("CLOSE" to "TUTUP"),
        "pair_notif_title" to ("StretchPlay pairing" to "StretchPlay pairing"),
        "pair_notif_text" to ("Enter the 6-digit pairing code" to "Masukkan kode pairing 6 digit"),
        "pair_enter" to ("Enter code" to "Masukkan kode"),
        "pair_code_label" to ("Pairing code" to "Kode pairing"),
        "pair_done" to ("Paired successfully" to "Pairing berhasil"),
        "pair_failed" to ("Pairing failed" to "Pairing gagal"),
        "adb_server_fail" to ("The ADB service did not start." to "Layanan ADB tidak berhasil dimulai."),
        "adb_conn_fail" to ("ADB is not connected. Turn on Wireless debugging, use Wi-Fi and pair first." to "ADB belum terhubung. Aktifkan Wireless debugging, pakai Wi-Fi, dan pairing dulu."),
        "help" to ("?" to "?"),
        "help_title" to ("HOW TO USE" to "CARA PAKAI"),
        "help_text" to (
            "ROOT\nYour phone is rooted. Choose ROOT and allow the root prompt once. Nothing else is needed.\n\n" +
                "ADB (built-in, no root)\nNeeds Android 11+ and Wi-Fi (internet not required).\n" +
                "1. Settings > About phone: tap the OS version 7 times to enable Developer options.\n" +
                "2. Connect to Wi-Fi. In Developer options turn on Wireless debugging.\n" +
                "3. Here choose ADB and tap PAIR.\n" +
                "4. In Wireless debugging tap 'Pair device with pairing code'.\n" +
                "5. Pull down the notification 'StretchPlay pairing' and type the 6-digit code.\n" +
                "6. Tap CONNECT. After every phone restart repeat steps 2 and 6 (no code needed).\n\n" +
                "SHIZUKU (external app)\nInstall and start Shizuku, then choose SHIZUKU and tap the status badge to grant permission.\n\n" +
                "Then pick resolution, refresh rate and DPI, select a game and tap DEPLOY. Press back twice to exit the game view." to
                "ROOT\nHP kamu sudah root. Pilih ROOT dan izinkan permintaan root sekali. Tidak perlu apa pun lagi.\n\n" +
                "ADB (bawaan, tanpa root)\nButuh Android 11+ dan Wi-Fi (tidak perlu internet).\n" +
                "1. Setelan > Tentang ponsel: ketuk versi OS 7 kali untuk mengaktifkan Opsi Pengembang.\n" +
                "2. Sambungkan Wi-Fi. Di Opsi Pengembang aktifkan Wireless debugging.\n" +
                "3. Di sini pilih ADB lalu ketuk PAIRING.\n" +
                "4. Di Wireless debugging ketuk 'Pair device with pairing code'.\n" +
                "5. Tarik notifikasi 'StretchPlay pairing' dan ketik kode 6 digit.\n" +
                "6. Ketuk SAMBUNGKAN. Setelah HP restart ulangi langkah 2 dan 6 (tanpa kode).\n\n" +
                "SHIZUKU (aplikasi luar)\nPasang dan jalankan Shizuku, lalu pilih SHIZUKU dan ketuk badge status untuk memberi izin.\n\n" +
                "Lalu pilih resolusi, refresh rate dan DPI, pilih game, dan ketuk DEPLOY. Tekan back dua kali untuk keluar dari layar game."
            ),
        "lang" to ("LANGUAGE" to "BAHASA"),
        "crosshair" to ("CROSSHAIR" to "CROSSHAIR"),
        "show" to ("SHOW" to "TAMPILKAN"),
        "shape" to ("SHAPE" to "BENTUK"),
        "size" to ("SIZE" to "UKURAN"),
        "thick" to ("THICKNESS" to "KETEBALAN"),
        "gap" to ("GAP" to "CELAH"),
        "opacity" to ("OPACITY" to "KEPEKATAN"),
        "offx" to ("OFFSET X" to "GESER X"),
        "offy" to ("OFFSET Y" to "GESER Y"),
        "color" to ("COLOR" to "WARNA"),
        "hue" to ("HUE" to "NUANSA"),
        "hud" to ("HUD · SYSTEM INFO" to "HUD · INFO SISTEM"),
        "hud_bg_opacity" to ("HUD BACKGROUND OPACITY" to "OPASITAS LATAR HUD"),
        "hud_text_color" to ("HUD TEXT COLOR" to "WARNA TEKS HUD"),
        "h_fps" to ("FPS" to "FPS"),
        "h_batt" to ("BATT TEMP" to "SUHU BATERAI"),
        "h_batp" to ("BATTERY" to "BATERAI"),
        "h_cur" to ("CURRENT" to "ARUS"),
        "h_ram" to ("RAM" to "RAM"),
        "h_cput" to ("CPU TEMP" to "SUHU CPU"),
        "h_gput" to ("GPU TEMP" to "SUHU GPU"),
        "h_freq" to ("CPU FREQ" to "FREKUENSI CPU"),
        "h_clock" to ("CLOCK" to "JAM"),
        "hud_pos" to ("HUD POSITION" to "POSISI HUD"),
        "gear_pos" to ("SETTINGS BUTTON" to "TOMBOL PENGATURAN"),
        "tl" to ("TOP LEFT" to "KIRI ATAS"),
        "tr" to ("TOP RIGHT" to "KANAN ATAS"),
        "bl" to ("BOTTOM LEFT" to "KIRI BAWAH"),
        "br" to ("BOTTOM RIGHT" to "KANAN BAWAH"),
        "quick" to ("QUICK BUTTONS (✛ ▤)" to "TOMBOL CEPAT (✛ ▤)"),
        "hud_drag_hint" to ("In the game, long-press the HUD, then drag it anywhere." to "Di dalam game, tekan lama HUD lalu geser ke mana saja."),
        "hud_reset" to ("RESET HUD POSITION" to "RESET POSISI HUD"),
        "preview" to ("PREVIEW" to "PRATINJAU"),
        "panel_title" to ("OVERLAY" to "OVERLAY"),
        "exit_game" to ("EXIT GAME" to "KELUAR GAME"),
        "back_again" to ("Press back again to exit" to "Tekan back sekali lagi untuk keluar"),
        "deploying" to ("DEPLOYING…" to "MENJALANKAN…"),
        "start_fail" to ("Failed to start:\n%s" to "Gagal memulai:\n%s"),
        "svc_stopped" to ("The service stopped." to "Layanan berhenti."),
        "svc_fail" to ("Could not start the %s engine:\n%s" to "Tidak bisa memulai mesin %s:\n%s"),
        "footer_dev" to ("DEV D" to "DEV D"),
        "footer_about" to (
            "StretchPlay runs any app or game with the ratio and resolution you choose (for example 4:3), then stretches it to fill your screen. Touches are converted automatically so aiming stays accurate. Includes a crosshair overlay and a live system HUD. Works with root, built-in ADB or Shizuku." to
                "StretchPlay menjalankan aplikasi atau game dengan rasio dan resolusi pilihanmu (misalnya 4:3), lalu menyesuaikannya agar memenuhi layar. Sentuhan dikonversi otomatis agar bidikan tetap akurat. Dilengkapi crosshair dan HUD info sistem. Bekerja dengan root, ADB bawaan, atau Shizuku."
            ),
        "footer_contact" to ("CONTACT & SUGGESTIONS" to "KONTAK & SARAN"),
        "coming_soon" to ("Coming soon" to "Segera hadir"),
        "contact_open_fail" to ("Could not open the Facebook link. Please check your browser or internet connection." to "Tidak dapat membuka tautan Facebook. Periksa browser atau koneksi internet."),
        "footer_risk" to (
            "Use at your own risk. Online games may detect overlays and could restrict accounts. Some games forbid crosshair overlays." to
                "Pakai dengan risiko sendiri. Game online bisa mendeteksi overlay dan dapat membatasi akun. Sebagian game melarang overlay crosshair."
            ),
    )
}
