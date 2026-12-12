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
            "1. Pilih mesin: ROOT (butuh root), SHIZUKU (butuh app Shizuku), atau ADB (bawaan, segera hadir).\n\n" +
            "2. Ketuk badge status di kanan atas untuk memberi izin.\n\n" +
            "3. Atur ASPECT RATIO, RESOLUTION, REFRESH RATE, DPI.\n\n" +
            "4. Pilih game di bagian 02.\n\n" +
            "5. Ketuk DEPLOY.\n\n" +
            "Saat bermain, ketuk ⚙ di tepi kanan untuk mengatur crosshair dan HUD secara langsung.",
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
        "coming_soon" to "Mesin ADB bawaan akan hadir di v0.5. Untuk sekarang pakai ROOT atau SHIZUKU.",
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
            "1. Pick an engine: ROOT (needs root), SHIZUKU (needs Shizuku app), or ADB (built-in, coming soon).\n\n" +
            "2. Tap the status badge top-right to grant permission.\n\n" +
            "3. Set ASPECT RATIO, RESOLUTION, REFRESH RATE, DPI.\n\n" +
            "4. Pick a game under 02.\n\n" +
            "5. Tap DEPLOY.\n\n" +
            "While playing, tap ⚙ at the screen edge to adjust crosshair and HUD live.",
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
        "coming_soon" to "Built-in ADB engine ships in v0.5. For now use ROOT or SHIZUKU.",
    )
    fun s(key: String): String = (if (current == Code.ID) id[key] else en[key]) ?: en[key] ?: key
    fun toggle() { current = if (current == Code.EN) Code.ID else Code.EN }
}
