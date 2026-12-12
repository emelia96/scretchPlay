package com.stretchplay

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private class AppEntry(val label: String, val component: String, val icon: Drawable, val game: Boolean)

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var shortSide = 1080
    private var baseDpi = 440
    private var rates = listOf(60)

    private var ratio = "4:3"
    private var quality = 1080
    private var rate = 60
    private var dpiMode = "AUTO"
    private var customDpi = 420
    private var selected: String? = null
    private var gamesOnly = true
    private var engine = "root"
    private var rootOk: Boolean? = null

    private val allApps = ArrayList<AppEntry>()
    private lateinit var statusPill: TextView
    private lateinit var resultText: TextView
    private lateinit var customRow: LinearLayout
    private lateinit var customW: EditText
    private lateinit var customH: EditText
    private lateinit var dpiRow: LinearLayout
    private lateinit var dpiField: EditText
    private lateinit var appGrid: LinearLayout
    private lateinit var gridNote: TextView
    private lateinit var deployBtn: TextView
    private lateinit var subtitle: TextView
    private lateinit var helpBtn: TextView
    private lateinit var langBtn: TextView
    private lateinit var footer: LinearLayout

    private val ratioChips = ArrayList<Pair<String, TextView>>()
    private val qualityChips = ArrayList<Pair<Int, TextView>>()
    private val rateChips = ArrayList<Pair<Int, TextView>>()
    private val dpiChips = ArrayList<Pair<String, TextView>>()
    private val filterChips = ArrayList<Pair<Boolean, TextView>>()
    private val engineChips = ArrayList<Pair<String, TextView>>()

    private val binderReceived = Shizuku.OnBinderReceivedListener { runOnUiThread { updateStatus() } }
    private val binderDead = Shizuku.OnBinderDeadListener { runOnUiThread { updateStatus() } }
    private val permResult = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { updateStatus() } }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.current = if (prefs.getString("lang", "EN") == "ID") Lang.Code.ID else Lang.Code.EN
        AdbEngine.init()

        val disp = windowManager.defaultDisplay
        val m = DisplayMetrics()
        disp.getRealMetrics(m)
        shortSide = min(m.widthPixels, m.heightPixels)
        baseDpi = m.densityDpi
        rates = disp.supportedModes.map { it.refreshRate.roundToInt() }.distinct().sorted().ifEmpty { listOf(60) }

        ratio = prefs.getString("ratio", "4:3") ?: "4:3"
        quality = prefs.getInt("quality", 1080)
        rate = prefs.getInt("rate", rates.last()).let { if (it in rates) it else rates.last() }
        dpiMode = prefs.getString("dpiMode", "AUTO") ?: "AUTO"
        customDpi = prefs.getInt("customDpi", 420)
        selected = prefs.getString("app", null)
        gamesOnly = prefs.getBoolean("gamesOnly", true)
        engine = prefs.getString("engine", "root") ?: "root"

        window.statusBarColor = BG
        window.navigationBarColor = BG

        buildRoot()
        refreshChips()
        updateResult()
        updateDeploy()

        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permResult)
        loadApps()
        checkRoot(false)
    }

    override fun onResume() { super.onResume(); updateStatus() }
    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permResult)
        super.onDestroy()
    }

    private fun buildRoot() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }
        buildHeader(content)
        buildDisplaySection(content)
        buildGameSection(content)
        buildFooter(content)

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        deployBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 17f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.15f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setOnClickListener { deploy() }
        }
        val bottom = LinearLayout(this).apply {
            setPadding(dp(18), dp(10), dp(18), dp(16))
            setBackgroundColor(BG)
            addView(deployBtn, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bottom)
        }
        setContentView(root)
    }

    private fun buildHeader(parent: LinearLayout) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = "STRETCHPLAY"
            textSize = 26f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.12f
            setTextColor(ACCENT)
            setShadowLayer(dp(10).toFloat(), 0f, 0f, ACCENT)
        })
        subtitle = TextView(this).apply {
            text = Lang.s("subtitle")
            textSize = 11f
            letterSpacing = 0.25f
            typeface = Typeface.MONOSPACE
            setTextColor(SUB)
        }
        titles.addView(subtitle)
        row.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        helpBtn = TextView(this).apply {
            text = "?"
            textSize = 15f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setTextColor(ACCENT)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = rounded(withAlpha(ACCENT, 0x22), dp(50), withAlpha(ACCENT, 0x88))
            setOnClickListener { showHelp() }
        }
        row.addView(helpBtn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(6) })

        langBtn = TextView(this).apply {
            text = if (Lang.current == Lang.Code.EN) "EN" else "ID"
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ACCENT)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = rounded(withAlpha(ACCENT, 0x22), dp(50), withAlpha(ACCENT, 0x88))
            setOnClickListener { toggleLang() }
        }
        row.addView(langBtn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(6) })

        statusPill = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { checkRoot(true) }
        }
        row.addView(statusPill)
        parent.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(22) })
    }

    private fun buildDisplaySection(parent: LinearLayout) {
        val card = sectionCard(parent, "01", Lang.s("display"))

        card.addView(label(Lang.s("aspect_ratio")))
        card.addView(chipRow(RATIOS.map { name ->
            chip(name) { ratio = name; refreshChips(); updateResult() }.also { ratioChips.add(name to it) }
        }))

        card.addView(label(Lang.s("resolution")))
        card.addView(chipRow(QUALITIES.map { q ->
            chip(if (q == 0) "NATIVE" else "${q}P") { quality = q; refreshChips(); updateResult() }
                .also { qualityChips.add(q to it) }
        }))

        customW = numberField(prefs.getInt("customW", 1440))
        customH = numberField(prefs.getInt("customH", 1080))
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = updateResult()
        }
        customW.addTextChangedListener(watcher)
        customH.addTextChangedListener(watcher)
        customRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
            addView(customW, LinearLayout.LayoutParams(0, dp(46), 1f))
            addView(TextView(this@MainActivity).apply {
                text = "×"; textSize = 18f; setTextColor(SUB); gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(32), WRAP_CONTENT))
            addView(customH, LinearLayout.LayoutParams(0, dp(46), 1f))
        }
        card.addView(customRow)

        card.addView(label(Lang.s("refresh_rate")))
        card.addView(chipRow(rates.map { r ->
            chip("${r}HZ") { rate = r; refreshChips() }.also { rateChips.add(r to it) }
        }))

        card.addView(label(Lang.s("dpi")))
        dpiField = numberField(prefs.getInt("customDpi", 420)).apply {
            setOnFocusChangeListener { _, _ -> }
        }
        dpiRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
            addView(dpiField, LinearLayout.LayoutParams(0, dp(46), 1f))
        }
        val dpiChipsRow = chipRow(listOf("AUTO", "240", "320", "400", "480", "CUSTOM").map { k ->
            chip(k) {
                dpiMode = k
                if (k == "CUSTOM") customDpi = dpiField.text.toString().toIntOrNull() ?: 420
                refreshChips()
            }.also { dpiChips.add(k to it) }
        })
        card.addView(dpiChipsRow)
        card.addView(dpiRow)

        card.addView(label(Lang.s("engine")))
        card.addView(chipRow(listOf("root", "adb", "shizuku").map { e ->
            chip(e.uppercase()) {
                if (e == "adb" && engine != "adb") showAdbSetup()
                engine = e; refreshChips(); updateStatus()
            }.also { engineChips.add(e to it) }
        }))

        resultText = TextView(this).apply {
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(TEXT)
            setPadding(0, dp(14), 0, dp(14))
            background = rounded(withAlpha(ACCENT, 0x14), dp(12), withAlpha(ACCENT, 0x55))
        }
        card.addView(resultText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(16) })
    }

    private fun buildGameSection(parent: LinearLayout) {
        val card = sectionCard(parent, "02", Lang.s("select_game"))
        card.addView(chipRow(listOf(true, false).map { g ->
            chip(if (g) Lang.s("games") else Lang.s("all_apps")) {
                gamesOnly = g; refreshChips(); rebuildGrid()
            }.also { filterChips.add(g to it) }
        }))
        gridNote = TextView(this).apply {
            textSize = 12f; setTextColor(SUB); setPadding(0, dp(10), 0, 0)
            text = Lang.s("loading")
        }
        card.addView(gridNote)
        appGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(appGrid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun buildFooter(parent: LinearLayout) {
        footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(24), dp(6), dp(4))
        }
        footer.addView(TextView(this).apply {
            text = Lang.s("dev")
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(ACCENT)
        })
        footer.addView(TextView(this).apply {
            text = Lang.s("dev_desc")
            textSize = 11f
            setTextColor(SUB)
            setPadding(0, dp(6), 0, dp(10))
        })
        footer.addView(TextView(this).apply {
            text = "${Lang.s("contact")} @agustin0_d3ni"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(ACCENT2)
            setPadding(0, 0, 0, dp(4))
            setOnClickListener {
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/agustin0_d3ni")))
                }
            }
        })
        parent.addView(footer)
    }

    private fun showAdbSetup() {
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        
        view.addView(TextView(this).apply { 
            text = Lang.s("adb_pair_title"); setTextColor(Color.GRAY); setTypeface(typeface, Typeface.BOLD) 
        })
        
        val ipField = EditText(this).apply { 
            hint = Lang.s("adb_ip"); setText("127.0.0.1"); setTextColor(Color.BLACK) 
        }
        val pairPort = EditText(this).apply { 
            hint = Lang.s("adb_pair_port"); inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(Color.BLACK) 
        }
        val pairCode = EditText(this).apply { 
            hint = Lang.s("adb_code"); inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(Color.BLACK) 
        }
        
        view.addView(ipField)
        view.addView(pairPort)
        view.addView(pairCode)
        
        view.addView(TextView(this).apply { 
            text = "\n" + Lang.s("adb_conn_title"); setTextColor(Color.GRAY); setTypeface(typeface, Typeface.BOLD) 
        })
        
        val connPort = EditText(this).apply { 
            hint = Lang.s("adb_conn_port"); inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(Color.BLACK) 
        }
        view.addView(connPort)

        AlertDialog.Builder(this)
            .setTitle(Lang.s("adb_setup"))
            .setView(view)
            .setPositiveButton(Lang.s("adb_btn")) { _, _ ->
                val ip = ipField.text.toString()
                val pPort = pairPort.text.toString().toIntOrNull() ?: 0
                val code = pairCode.text.toString()
                val cPort = connPort.text.toString().toIntOrNull() ?: 0

                Thread {
                    var msg = ""
                    if (pPort > 0 && code.isNotEmpty()) {
                        val paired = AdbEngine.pair(ip, pPort, code)
                        msg += if (paired) "Pair OK. " else "Pair Gagal. "
                    }
                    val connected = if (cPort > 0) AdbEngine.connect(ip, cPort) else false
                    msg += if (connected) "Connect OK!" else "Connect Gagal!"

                    runOnUiThread {
                        toast(msg)
                        updateStatus()
                    }
                }.start()
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun toggleLang() {
        Lang.toggle()
        prefs.edit().putString("lang", Lang.current.name).apply()
        recreate()
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle("${Lang.s("help")} · ${Lang.s("help_title")}")
            .setMessage(Lang.s("help_body"))
            .setPositiveButton(Lang.s("close"), null)
            .show()
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val result = pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map {
                    val ai = it.activityInfo.applicationInfo
                    @Suppress("DEPRECATION")
                    val game = ai.category == ApplicationInfo.CATEGORY_GAME ||
                        (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                    AppEntry(
                        it.loadLabel(pm).toString(),
                        it.activityInfo.packageName + "/" + it.activityInfo.name,
                        it.loadIcon(pm),
                        game,
                    )
                }
                .sortedBy { it.label.lowercase() }
            runOnUiThread {
                allApps.clear(); allApps.addAll(result); rebuildGrid(); updateDeploy()
            }
        }.start()
    }

    private fun rebuildGrid() {
        appGrid.removeAllViews()
        var list = if (gamesOnly) allApps.filter { it.game } else allApps
        gridNote.text = when {
            gamesOnly && list.isEmpty() && allApps.isNotEmpty() -> {
                list = allApps
                Lang.s("no_games")
            }
            else -> "${list.size} ${Lang.s("apps_count")}"
        }
        list.chunked(COLUMNS).forEach { rowApps ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowApps.forEach { row.addView(appCell(it), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
            repeat(COLUMNS - rowApps.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            appGrid.addView(row)
        }
    }

    private fun appCell(app: AppEntry): View {
        val isSel = app.component == selected
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(10), dp(4), dp(10))
            background = if (isSel) rounded(withAlpha(ACCENT, 0x22), dp(14), ACCENT, dp(2))
            else rounded(Color.TRANSPARENT, dp(14))
            addView(ImageView(this@MainActivity).apply { setImageDrawable(app.icon) },
                LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(TextView(this@MainActivity).apply {
                text = app.label
                textSize = 11f; maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(if (isSel) ACCENT else TEXT)
                setPadding(0, dp(6), 0, 0)
            })
            setOnClickListener { selected = app.component; rebuildGrid(); updateDeploy() }
        }
    }

    private fun currentSize(): Pair<Int, Int>? {
        if (ratio == "CUSTOM") {
            val w = customW.text.toString().toIntOrNull() ?: return null
            val h = customH.text.toString().toIntOrNull() ?: return null
            return if (w in 200..4000 && h in 200..4000) w to h else null
        }
        val (rw, rh) = ratio.split(":").map { it.toInt() }
        val h = if (quality == 0) shortSide else min(quality, shortSide)
        val w = (h * rw / rh) / 2 * 2
        return w to h
    }

    private fun resolveDpi(size: Pair<Int, Int>): Int = when (dpiMode) {
        "AUTO" -> (baseDpi.toFloat() * size.second / shortSide).roundToInt().coerceIn(72, 1000)
        "CUSTOM" -> (dpiField.text.toString().toIntOrNull() ?: customDpi).coerceIn(72, 1000)
        else -> dpiMode.toIntOrNull()?.coerceIn(72, 1000) ?: baseDpi
    }

    private fun refreshChips() {
        ratioChips.forEach { (k, v) -> styleChip(v, k == ratio) }
        qualityChips.forEach { (k, v) ->
            styleChip(v, k == quality && ratio != "CUSTOM")
            v.alpha = if (ratio == "CUSTOM") 0.35f else 1f
        }
        rateChips.forEach { (k, v) -> styleChip(v, k == rate) }
        dpiChips.forEach { (k, v) -> styleChip(v, k == dpiMode) }
        filterChips.forEach { (k, v) -> styleChip(v, k == gamesOnly) }
        engineChips.forEach { (k, v) -> styleChip(v, k == engine) }
        customRow.visibility = if (ratio == "CUSTOM") View.VISIBLE else View.GONE
        dpiRow.visibility = if (dpiMode == "CUSTOM") View.VISIBLE else View.GONE
        updateResult()
    }

    private fun updateResult() {
        val size = currentSize()
        if (size == null) {
            resultText.text = Lang.s("invalid_size")
            resultText.setTextColor(DANGER)
        } else {
            val d = resolveDpi(size)
            resultText.text = "${size.first} × ${size.second} · ${rate}HZ · $d DPI"
            resultText.setTextColor(TEXT)
        }
    }

    private fun updateDeploy() {
        val app = allApps.firstOrNull { it.component == selected }
        deployBtn.text = if (app == null) Lang.s("select_first")
            else "${Lang.s("deploy")}  ▸  ${app.label.uppercase()}"
        deployBtn.maxLines = 1
        deployBtn.ellipsize = TextUtils.TruncateAt.END
        deployBtn.background = if (app == null) rounded(CARD, dp(16), STROKE)
        else GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(ACCENT_DARK, ACCENT2)).apply {
            cornerRadius = dp(16).toFloat()
        }
        deployBtn.setTextColor(if (app == null) SUB else Color.WHITE)
    }

    private fun resolveEngine(): String? = when (engine) {
        "root" -> if (rootOk == true) "root" else null
        "shizuku" -> if (try { Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch(e:Throwable){false}) "shizuku" else null
        "adb" -> "adb"
        else -> null
    }

    private fun checkRoot(thenShizuku: Boolean) {
        Thread {
            val ok = try {
                val p = ProcessBuilder("su", "-c", "id -u").redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().use { it.readText() }.trim()
                p.waitFor(); out == "0"
            } catch (t: Throwable) { false }
            runOnUiThread {
                rootOk = ok; updateStatus()
                if (!ok && thenShizuku && engine == "shizuku") requestShizuku()
            }
        }.start()
    }

    private fun updateStatus() {
        val (txt, color) = try {
            when (resolveEngine()) {
                "root" -> "● ROOT" to OK
                "shizuku" -> ("● SHIZUKU · " + if (Shizuku.getUid() == 0) "ROOT" else "ADB") to OK
                "adb" -> "● ADB READY" to OK
                else -> when {
                    rootOk == null -> "● ${Lang.s("checking")}" to WARN
                    engine == "root" -> "● ${Lang.s("no_root")}" to DANGER
                    Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                        "● ${Lang.s("tap_grant")}" to WARN
                    else -> "● ${Lang.s("no_engine")}" to DANGER
                }
            }
        } catch (t: Throwable) { "● ERROR" to DANGER }
        statusPill.text = txt
        statusPill.setTextColor(color)
        statusPill.background = rounded(withAlpha(color, 0x1F), dp(50), withAlpha(color, 0x88))
    }

    private fun requestShizuku() {
        try {
            if (!Shizuku.pingBinder()) toast("Shizuku tidak berjalan.")
            else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) updateStatus()
            else Shizuku.requestPermission(1)
        } catch (t: Throwable) { toast("Shizuku error: $t") }
    }

    private fun deploy() {
        val comp = selected
        if (comp == null || allApps.none { it.component == comp }) {
            toast(Lang.s("select_game_toast")); return
        }
        if (engine == "adb" && resolveEngine() == null) {
            toast("Hubungkan ADB Wireless terlebih dahulu di menu ENGINE."); return
        }
        val use = resolveEngine() ?: run { toast(Lang.s("no_engine_toast")); updateStatus(); return }
        val size = currentSize() ?: run { toast(Lang.s("custom_size_toast")); return }
        val dpi = resolveDpi(size)
        prefs.edit()
            .putString("ratio", ratio).putInt("quality", quality).putInt("rate", rate)
            .putString("dpiMode", dpiMode).putInt("customDpi", customDpi)
            .putString("app", comp).putBoolean("gamesOnly", gamesOnly).putString("engine", engine)
            .putInt("customW", customW.text.toString().toIntOrNull() ?: 1440)
            .putInt("customH", customH.text.toString().toIntOrNull() ?: 1080)
            .apply()
        startActivity(
            Intent(this, StretchActivity::class.java)
                .putExtra(StretchActivity.EXTRA_COMPONENT, comp)
                .putExtra(StretchActivity.EXTRA_WIDTH, size.first)
                .putExtra(StretchActivity.EXTRA_HEIGHT, size.second)
                .putExtra(StretchActivity.EXTRA_DPI, dpi)
                .putExtra(StretchActivity.EXTRA_RATE, rate)
                .putExtra(StretchActivity.EXTRA_ENGINE, use)
        )
    }

    private fun sectionCard(parent: LinearLayout, num: String, title: String): LinearLayout {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        head.addView(TextView(this).apply {
            text = num; textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(BG); setPadding(dp(8), dp(3), dp(8), dp(3))
            background = rounded(ACCENT, dp(6))
        })
        head.addView(TextView(this).apply {
            text = title; textSize = 16f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.15f; setTextColor(TEXT); setPadding(dp(10), 0, 0, 0)
        })
        parent.addView(head)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
            background = rounded(CARD, dp(18), STROKE)
        }
        parent.addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(22) })
        return card
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text; textSize = 11f; letterSpacing = 0.2f
        typeface = Typeface.MONOSPACE; setTextColor(SUB)
        setPadding(0, dp(12), 0, dp(8))
    }

    private fun chipRow(chips: List<View>): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chips.forEach { row.addView(it); row.addView(View(this), LinearLayout.LayoutParams(dp(8), 1)) }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
    }

    private fun chip(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 13f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setPadding(dp(16), dp(9), dp(16), dp(9))
        setOnClickListener { onClick() }
    }

    private fun styleChip(v: TextView, selected: Boolean) {
        v.setTextColor(if (selected) ACCENT else SUB)
        v.background = if (selected) rounded(withAlpha(ACCENT, 0x26), dp(10), ACCENT, dp(2))
        else rounded(FIELD, dp(10), STROKE)
    }

    private fun numberField(value: Int) = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setSingleLine()
        setText(value.toString())
        gravity = Gravity.CENTER
        textSize = 16f
        typeface = Typeface.MONOSPACE
        setTextColor(TEXT)
        setPadding(dp(10), 0, dp(10), 0)
        background = rounded(FIELD, dp(10), STROKE)
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null, strokeWidth: Int = dp(1)) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = radius.toFloat()
            if (stroke != null) setStroke(strokeWidth, stroke)
        }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val COLUMNS = 4
        private val RATIOS = listOf("4:3", "16:10", "16:9", "CUSTOM")
        private val QUALITIES = listOf(540, 720, 900, 1080, 0)

        private val BG = 0xFF070B14.toInt()
        private val CARD = 0xFF0F1626.toInt()
        private val FIELD = 0xFF0B1120.toInt()
        private val STROKE = 0xFF1E2A42.toInt()
        private val TEXT = 0xFFE6EDF7.toInt()
        private val SUB = 0xFF7B8BA6.toInt()
        private val ACCENT = 0xFF00E5FF.toInt()
        private val ACCENT_DARK = 0xFF0091EA.toInt()
        private val ACCENT2 = 0xFFFF2E88.toInt()
        private val OK = 0xFF39FF88.toInt()
        private val WARN = 0xFFFFC93C.toInt()
        private val DANGER = 0xFFFF4D6A.toInt()
    }
}
