package com.stretchplay

object Lang {
    enum class Code { EN, ID }
    var current: Code = Code.EN
    private val id = mapOf(
        "subtitle" to "DISPLAY STRETCH",
        "display" to "DISPLAY",
        "aspect_ratio" to "RASIO LAYAR",
        "resolution" to "RESOLUSI",
        "refresh_rate" to "REFRESH RATE",
        "dpi" to "DPI",
        "engine" to "MESIN",
        "select_game" to "PILIH GAME",
        "games" to "GAME",
        "all_apps" to "SEMUA APP",
        "select_first" to "PILIH GAME DULU",
        "deploy" to "JALANKAN",
        "grant" to "IZINKAN",
        "checking" to "MEMERIKSA…",
        "no_engine" to "MESIN BELUM SIAP · KETUK",
        "tap_grant" to "KETUK IZINKAN",
        "no_root" to "TANPA ROOT · KETUK",
        "invalid_size" to "UKURAN TIDAK VALID",
        "loading" to "Memuat aplikasi…",
        "tap_select" to "ketuk untuk memilih",
        "no_games" to "Tidak ada game terdeteksi. Menampilkan semua aplikasi.",
        "apps_count" to "aplikasi · ketuk untuk memilih",
        "select_game_toast" to "Pilih game dulu.",
        "no_engine_toast" to "Mesin belum siap. Ketuk badge status untuk memberi izin.",
        "custom_size_toast" to "Ukuran custom harus 200–4000 px.",
        "help" to "PANDUAN",
        "help_title" to "Cara Pakai",
        "help_body" to
            "1. ENGINE ROOT: Butuh akses root (Magisk/KernelSU).\n\n" +
            "2. ENGINE SHIZUKU: Butuh aplikasi Shizuku terpasang & berjalan.\n\n" +
            "3. ENGINE ADB (Bawaan): Tanpa aplikasi tambahan! Syaratnya:\n" +
            "   - Buka Opsi Pengembang HP, nyalakan 'Wireless Debugging' (harus tersambung Wi-Fi).\n" +
            "   - Di StretchPlay, pilih ADB. Masukkan IP (127.0.0.1), Pairing Port, dan 6-digit kode dari menu 'Pair device with pairing code'.\n" +
            "   - Masukkan Connect Port (port utama Wireless Debugging), lalu ketuk PAIR & CONNECT.\n\n" +
            "4. Pilih GAME, atur rasio & DPI, lalu DEPLOY.\n\n" +
            "Saat bermain, geser tombol ⚙ atau HUD, dan ketuk ⚙ untuk mengatur crosshair.",
        "dev" to "Dev D",
        "dev_desc" to "StretchPlay menjalankan game di layar virtual dengan rasio pilihanmu, lalu menariknya memenuhi layar. Sentuhan dikonversi otomatis. Gunakan dengan risiko sendiri: game online bisa mendeteksi pemakaian layar virtual.",
        "contact" to "Kontak & saran:",
        "lang" to "ID",
        "crosshair" to "CROSSHAIR",
        "hud" to "HUD",
        "shape" to "BENTUK",
        "size" to "UKURAN",
        "thickness" to "KETEBALAN",
        "gap" to "CELAH",
        "alpha" to "TRANSPARANSI",
        "color" to "WARNA",
        "offset_x" to "GESER X",
        "offset_y" to "GESER Y",
        "show_fps" to "FPS",
        "show_batt_temp" to "Suhu baterai",
        "show_batt" to "Baterai",
        "show_ram" to "RAM",
        "show_clock" to "Jam",
        "close" to "TUTUP",
        "reset" to "RESET",
        "adb_setup" to "Pengaturan ADB",
        "adb_pair_title" to "1. Pairing (Sekali saja)",
        "adb_ip" to "IP Address (misal: 127.0.0.1)",
        "adb_pair_port" to "Pairing Port (dari menu Pairing Code)",
        "adb_code" to "6-Digit Pairing Code",
        "adb_conn_title" to "2. Connect (Setiap HP restart)",
        "adb_conn_port" to "Connect Port (Port utama Wireless Debugging)",
        "adb_btn" to "PAIR & CONNECT"
    )
    private val en = mapOf(
        "subtitle" to "DISPLAY STRETCH",
        "display" to "DISPLAY",
        "aspect_ratio" to "ASPECT RATIO",
        "resolution" to "RESOLUTION",
        "refresh_rate" to "REFRESH RATE",
        "dpi" to "DPI",
        "engine" to "ENGINE",
        "select_game" to "SELECT GAME",
        "games" to "GAMES",
        "all_apps" to "ALL APPS",
        "select_first" to "SELECT A GAME",
        "deploy" to "DEPLOY",
        "grant" to "GRANT",
        "checking" to "CHECKING…",
        "no_engine" to "NO ENGINE · TAP",
        "tap_grant" to "TAP TO GRANT",
        "no_root" to "NO ROOT · TAP",
        "invalid_size" to "INVALID SIZE",
        "loading" to "Loading apps…",
        "tap_select" to "tap to select",
        "no_games" to "No apps marked as games. Showing all apps.",
        "apps_count" to "apps · tap to select",
        "select_game_toast" to "Select a game first.",
        "no_engine_toast" to "No engine ready. Tap the status badge to grant permission.",
        "custom_size_toast" to "Custom size must be 200–4000 px.",
        "help" to "HELP",
        "help_title" to "How to Use",
        "help_body" to
            "1. ROOT ENGINE: Needs root access (Magisk/KernelSU).\n\n" +
            "2. SHIZUKU ENGINE: Needs external Shizuku app running.\n\n" +
            "3. ADB ENGINE (Built-in): No extra app needed! Requirements:\n" +
            "   - Enable 'Wireless Debugging' in Developer Options (requires Wi-Fi).\n" +
            "   - In StretchPlay, select ADB. Enter IP (127.0.0.1), Pairing Port, and 6-digit code from 'Pair device with pairing code'.\n" +
            "   - Enter the main Wireless Debugging Port as Connect Port, then tap PAIR & CONNECT.\n\n" +
            "4. Select a GAME, adjust ratio & DPI, then DEPLOY.\n\n" +
            "While playing, drag the ⚙ button or HUD, and tap ⚙ to adjust crosshair.",
        "dev" to "Dev D",
        "dev_desc" to "StretchPlay runs your game on a virtual display at your chosen ratio, then stretches it to fill the screen. Touches are converted automatically. Use at your own risk: online games may detect virtual display usage.",
        "contact" to "Contact & feedback:",
        "lang" to "EN",
        "crosshair" to "CROSSHAIR",
        "hud" to "HUD",
        "shape" to "SHAPE",
        "size" to "SIZE",
        "thickness" to "THICKNESS",
        "gap" to "GAP",
        "alpha" to "ALPHA",
        "color" to "COLOR",
        "offset_x" to "OFFSET X",
        "offset_y" to "OFFSET Y",
        "show_fps" to "FPS",
        "show_batt_temp" to "Battery temp",
        "show_batt" to "Battery",
        "show_ram" to "RAM",
        "show_clock" to "Clock",
        "close" to "CLOSE",
        "reset" to "RESET",
        "adb_setup" to "ADB Setup",
        "adb_pair_title" to "1. Pairing (Once only)",
        "adb_ip" to "IP Address (e.g., 127.0.0.1)",
        "adb_pair_port" to "Pairing Port (from Pairing Code menu)",
        "adb_code" to "6-Digit Pairing Code",
        "adb_conn_title" to "2. Connect (Every reboot)",
        "adb_conn_port" to "Connect Port (Main Wireless Debugging Port)",
        "adb_btn" to "PAIR & CONNECT"
    )
    fun s(key: String): String = (if (current == Code.ID) id[key] else en[key]) ?: en[key] ?: key
    fun toggle() { current = if (current == Code.EN) Code.ID else Code.EN }
}
