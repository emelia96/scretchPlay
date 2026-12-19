package com.stretchplay

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.animation.ObjectAnimator
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import rikka.shizuku.Shizuku
import kotlin.math.min
import kotlin.math.roundToInt

/** Home screen: 01 display, 02 game, 03 engine, 04 overlay, then DEPLOY. */
class MainActivity : Activity() {

    private class AppEntry(val label: String, val component: String, val icon: Drawable, val game: Boolean)

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var overlay: OverlayPrefs
    private var shortSide = 1080
    private var baseDpi = 440
    private var rates = listOf(60)

    private var ratio = "4:3"
    private var quality = 1080 // 0 = native
    private var rate = 60
    private var dpiChoice = "AUTO"
    private var dpiCustom = 400
    private var selected: String? = null
    private var gamesOnly = true
    private var appOrientation = "LANDSCAPE"
    private var displayMode = "STRETCH" // STRETCH or FIT
    private lateinit var orientationBox: LinearLayout
    private var engine = "" // "", root, adb, shizuku
    private var renderBackend = "AUTO" // AUTO selects the highest supported OpenGL ES major version
    private lateinit var renderHint: TextView
    private lateinit var vulkanStatus: TextView
    private var vulkanAvailable = false
    private var rootOk: Boolean? = null

    private val allApps = ArrayList<AppEntry>()
    private lateinit var statusPill: TextView
    private lateinit var licenseStatus: TextView
    private lateinit var backgroundStatus: TextView
    private val licenseStatusHandler = Handler(Looper.getMainLooper())
    private val licenseStatusUpdater = object : Runnable { override fun run() { updateLicenseCountdown(); licenseStatusHandler.postDelayed(this, 60_000L) } }
    private lateinit var resultText: TextView
    private lateinit var customRatioBox: LinearLayout
    private lateinit var customRatioRow: LinearLayout
    private lateinit var customRatioW: EditText
    private lateinit var customRatioH: EditText
    private lateinit var customResolutionBox: LinearLayout
    private lateinit var customResolutionValue: EditText
    private lateinit var dpiCustomBox: LinearLayout
    private lateinit var appGrid: LinearLayout
    private lateinit var gridNote: TextView
    private lateinit var deployBtn: TextView
    private lateinit var engineHint: TextView
    private lateinit var adbRow: LinearLayout
    private lateinit var preview: CrosshairView
    private var pulse: ObjectAnimator? = null
    private val ratioChips = ArrayList<Pair<String, TextView>>()
    private val qualityChips = ArrayList<Pair<Int, TextView>>()
    private val rateChips = ArrayList<Pair<Int, TextView>>()
    private val dpiChips = ArrayList<Pair<String, TextView>>()
    private val filterChips = ArrayList<Pair<Boolean, TextView>>()
    private val engineChips = ArrayList<Pair<String, TextView>>()
    private val renderChips = ArrayList<Pair<String, TextView>>()
    private val displayModeChips = ArrayList<Pair<String, TextView>>()

    private val binderReceived = Shizuku.OnBinderReceivedListener { runOnUiThread { updateStatus() } }
    private val binderDead = Shizuku.OnBinderDeadListener { runOnUiThread { updateStatus() } }
    private val permResult = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { updateStatus() } }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        overlay = OverlayPrefs(this)

        val disp = windowManager.defaultDisplay
        val m = DisplayMetrics()
        disp.getRealMetrics(m)
        shortSide = min(m.widthPixels, m.heightPixels)
        baseDpi = m.densityDpi
        rates = disp.supportedModes.map { it.refreshRate.roundToInt() }.distinct().sorted().ifEmpty { listOf(60) }

        ratio = prefs.getString("ratio", "4:3") ?: "4:3"
        if (!prefs.contains("customRatioW") && prefs.contains("customW") && prefs.contains("customH")) {
            val oldW = prefs.getInt("customW", 1440).coerceAtLeast(1)
            val oldH = prefs.getInt("customH", 1080).coerceAtLeast(1)
            val divisor = greatestCommonDivisor(oldW, oldH)
            prefs.edit()
                .putInt("customRatioW", oldW / divisor)
                .putInt("customRatioH", oldH / divisor)
                .apply()
        }
        quality = prefs.getInt("quality", 1080)
        rate = prefs.getInt("rate", rates.last()).let { if (it in rates) it else rates.last() }
        dpiChoice = prefs.getString("dpiChoice", "AUTO") ?: "AUTO"
        dpiCustom = prefs.getInt("dpiCustom", 400)
        selected = prefs.getString("app", null)
        gamesOnly = prefs.getBoolean("gamesOnly", true)
        appOrientation = prefs.getString("appOrientation", "LANDSCAPE") ?: "LANDSCAPE"
        displayMode = prefs.getString("displayMode", "STRETCH") ?: "STRETCH"
        engine = prefs.getString("engine", "") ?: ""
        renderBackend = prefs.getString("renderBackend", "AUTO") ?: "AUTO"
        if (renderBackend !in ACTIVE_RENDER_BACKENDS || (renderBackend == "GLES3" && supportedGlesVersion().first < 3)) renderBackend = "AUTO"

        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }
        buildHeader(content)
        buildDisplaySection(content)
        buildEngineSection(content)
        buildRendererSection(content)
        buildGameSection(content)
        buildOverlaySection(content)
        buildBackgroundSection(content)
        buildFooter(content)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        deployBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 17f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.15f
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                deploy()
            }
        }
        val bottom = LinearLayout(this).apply {
            setPadding(dp(18), dp(10), dp(18), dp(16))
            setBackgroundColor(withAlpha(C.BG, 0xEE))
            addView(deployBtn, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GridDrawable(dp(28).toFloat())
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bottom)
        }
        setContentView(root)

        refreshChips()
        updateResult()
        updateDeploy()
        animateIn(content)

        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permResult)
        loadApps()
        if (engine == "root") checkRoot()
        validateSavedLicenseSilently()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
        updateBackgroundStatus()
        updateLicenseCountdown()
        licenseStatusHandler.removeCallbacks(licenseStatusUpdater)
        licenseStatusHandler.post(licenseStatusUpdater)
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permResult)
        pulse?.cancel()
        licenseStatusHandler.removeCallbacks(licenseStatusUpdater)
        super.onDestroy()
    }

    // ---- sections ----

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
            setTextColor(C.ACCENT)
            setShadowLayer(dp(10).toFloat(), 0f, 0f, C.ACCENT)
        })
        titles.addView(TextView(this).apply {
            text = L.t("app_sub")
            textSize = 11f
            letterSpacing = 0.25f
            typeface = Typeface.MONOSPACE
            setTextColor(C.SUB)
        })
        row.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        statusPill = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { onStatusTap() }
        }
        row.addView(statusPill)
        parent.addView(row)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(20))
        }
        row2.addView(W.group(this, listOf("EN", "ID"), if (L.lang == "id") 1 else 0) { i ->
            L.save(this, if (i == 1) "id" else "en")
            recreate()
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row2.addView(W.chip(this, "?  " + L.t("help_title")) { showHelp() })
        parent.addView(row2)
        licenseStatus = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(C.ACCENT2)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = shape(withAlpha(C.ACCENT2, 0x16), 8)
            visibility = View.GONE
        }
        parent.addView(licenseStatus, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        updateLicenseCountdown()
    }

    private fun updateLicenseCountdown() {
        if (!::licenseStatus.isInitialized) return
        if (prefs.getString("license_key", "").isNullOrBlank() || !prefs.getBoolean("license_activated", false)) {
            licenseStatus.visibility = View.GONE
            return
        }
        val expiry = prefs.getString("license_expires_at", null)
        if (expiry.isNullOrBlank()) {
            licenseStatus.text = if (L.lang == "id") "LICENSE KEY  •  PERMANEN" else "LICENSE KEY  •  PERMANENT"
            licenseStatus.setTextColor(C.ACCENT2)
        } else {
            val end = runCatching { java.time.Instant.parse(expiry).toEpochMilli() }.getOrNull()
            if (end == null) {
                licenseStatus.text = if (L.lang == "id") "STATUS KEY  •  PERLU VERIFIKASI" else "KEY STATUS  •  CHECK REQUIRED"
                licenseStatus.setTextColor(C.SUB)
            } else {
                val remaining = end - System.currentTimeMillis()
                if (remaining <= 0L) {
                    licenseStatus.text = if (L.lang == "id") "LICENSE KEY  •  KEDALUWARSA" else "LICENSE KEY  •  EXPIRED"
                    licenseStatus.setTextColor(C.DANGER)
                } else {
                    val seconds = remaining / 1000L
                    val days = seconds / 86400L
                    val hours = (seconds % 86400L) / 3600L
                    val minutes = (seconds % 3600L) / 60L
                    licenseStatus.text = if (L.lang == "id") "SISA MASA KEY  •  ${days}h ${hours}j ${minutes}m" else "KEY TIME LEFT  •  ${days}d ${hours}h ${minutes}m"
                    licenseStatus.setTextColor(C.ACCENT2)
                }
            }
        }
        licenseStatus.visibility = View.VISIBLE
    }

    private fun buildDisplaySection(parent: LinearLayout) {
        val card = sectionCard(parent, "01", L.t("sec_display"))

        card.addView(W.label(this, L.t("aspect")))
        card.addView(chipRow(RATIOS.map { r ->
            val name = if (r == "CUSTOM") L.t("custom") else r
            W.chip(this, name) { ratio = r; refreshChips(); updateResult() }.also { ratioChips.add(r to it) }
        }))

        card.addView(W.label(this, L.t("display_mode")))
        card.addView(chipRow(listOf("STRETCH", "FIT").map { mode ->
            val label = if (mode == "FIT") L.t("mode_fit") else L.t("mode_stretch")
            W.chip(this, label) {
                displayMode = mode
                prefs.edit().putString("displayMode", displayMode).apply()
                refreshChips()
            }.also { displayModeChips.add(mode to it) }
        }))

        card.addView(W.label(this, L.t("resolution")))
        card.addView(chipRow(QUALITIES.map { q ->
            W.chip(this, when (q) { 0 -> L.t("native"); -1 -> L.t("custom"); else -> "${q}P" }) {
                quality = q; refreshChips(); updateResult()
            }.also { qualityChips.add(q to it) }
        }))

        customRatioW = numberField(prefs.getInt("customRatioW", 20))
        customRatioH = numberField(prefs.getInt("customRatioH", 9))
        val legacyCustomResolution = if (prefs.contains("customResolutionW") || prefs.contains("customResolutionH")) {
            min(prefs.getInt("customResolutionW", 1440), prefs.getInt("customResolutionH", 1080))
        } else 1440
        customResolutionValue = numberField(prefs.getInt("customResolutionValue", legacyCustomResolution))
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = updateResult()
        }
        listOf(customRatioW, customRatioH, customResolutionValue).forEach { it.addTextChangedListener(watcher) }
        customRatioRow = dimensionInputRow(customRatioW, customRatioH)
        customRatioBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(W.label(this@MainActivity, L.t("custom_ratio")))
            addView(customRatioRow)
        }
        customResolutionBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(W.label(this@MainActivity, L.t("custom_resolution")))
            addView(customResolutionValue, LinearLayout.LayoutParams(MATCH_PARENT, dp(46)))
        }
        card.addView(customRatioBox)
        card.addView(customResolutionBox)

        card.addView(W.label(this, L.t("refresh")))
        card.addView(chipRow(rates.map { r ->
            W.chip(this, "${r}HZ") { rate = r; refreshChips(); updateResult() }.also { rateChips.add(r to it) }
        }))

        card.addView(W.label(this, L.t("dpi")))
        card.addView(chipRow(DPIS.map { d ->
            val name = when (d) { "AUTO" -> L.t("auto"); "CUSTOM" -> L.t("custom"); else -> d }
            W.chip(this, name) { dpiChoice = d; refreshChips(); updateResult() }.also { dpiChips.add(d to it) }
        }))
        dpiCustomBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dpiCustomBox.addView(W.slider(this, L.t("dpi"), 72, 800, dpiCustom, "") { dpiCustom = it; updateResult() })
        card.addView(dpiCustomBox)

        resultText = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(C.TEXT)
            setPadding(dp(8), dp(14), dp(8), dp(14))
            background = CutDrawable(withAlpha(C.ACCENT, 0x14), withAlpha(C.ACCENT, 0x88), dp(10).toFloat(), dp(1).toFloat())
        }
        card.addView(resultText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(16) })
    }

    private fun supportedGlesVersion(): Pair<Int, Int> {
        val info = (getSystemService(ACTIVITY_SERVICE) as ActivityManager).deviceConfigurationInfo
        val version = info.reqGlEsVersion
        val major = (version shr 16) and 0xffff
        val minor = version and 0xffff
        return if (major >= 2) major to minor else 2 to 0
    }

    private fun buildRendererSection(parent: LinearLayout) {
        val card = sectionCard(parent, "03", L.t("sec_renderer"))
        card.addView(W.label(this, L.t("renderer_backend")))
        card.addView(chipRow(RENDER_OPTIONS.map { option ->
            val active = option.first in ACTIVE_RENDER_BACKENDS &&
                (option.first != "GLES3" || supportedGlesVersion().first >= 3) &&
                (option.first != "VULKAN" || vulkanAvailable)
            W.chip(this, L.t(option.second)) {
                if (active) selectRenderer(option.first)
            }.also { chip ->
                if (!active) {
                    chip.isEnabled = false
                    chip.alpha = 0.38f
                }
                renderChips.add(option.first to chip)
            }
        }))
        renderHint = TextView(this).apply {
            textSize = 12f
            setTextColor(C.SUB)
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(renderHint)
        vulkanStatus = TextView(this).apply {
            textSize = 11f
            setTextColor(C.SUB)
            setPadding(0, dp(8), 0, 0)
            text = L.t("renderer_vulkan_checking")
        }
        card.addView(vulkanStatus)
        updateRendererHint()
        Thread {
            val report = VulkanNative.probe()
            runOnUiThread { updateVulkanStatus(report) }
        }.start()
    }

    private fun updateVulkanStatus(report: String) {
        if (!::vulkanStatus.isInitialized) return
        val fields = report.split('|')
        vulkanAvailable = fields.firstOrNull() == "OK"
        vulkanStatus.text = when (fields.firstOrNull()) {
            "OK" -> {
                val deviceCount = fields.getOrNull(1)?.toIntOrNull() ?: 0
                val deviceName = fields.getOrNull(2) ?: "Unknown Vulkan device"
                val apiVersion = fields.getOrNull(3) ?: "?"
                L.f("renderer_vulkan_available", deviceName, apiVersion, deviceCount)
            }
            "UNAVAILABLE" -> L.f("renderer_vulkan_unavailable", fields.drop(1).joinToString("|"))
            "ERROR" -> L.f("renderer_vulkan_error", fields.drop(1).joinToString("|"))
            else -> L.f("renderer_vulkan_unavailable", report)
        }
        renderChips.firstOrNull { it.first == "VULKAN" }?.second?.let { chip ->
            chip.isEnabled = vulkanAvailable
            chip.alpha = if (vulkanAvailable) 1f else 0.38f
        }
        if (!vulkanAvailable && renderBackend == "VULKAN") {
            renderBackend = "AUTO"
            prefs.edit().putString("renderBackend", renderBackend).apply()
        }
        refreshChips()
        updateRendererHint()
    }

    private fun selectRenderer(option: String) {
        val changingSystemDriver = option == "ANGLE" || renderBackend == "ANGLE"
        if (!changingSystemDriver) {
            renderBackend = option
            prefs.edit().putString("renderBackend", renderBackend).apply()
            refreshChips()
            updateRendererHint()
            return
        }
        if (!engineReady()) {
            toast(L.t("renderer_engine_required"))
            return
        }
        val driver = when (option) {
            "ANGLE" -> "angle"
            "AUTO" -> "default"
            else -> "native"
        }
        toast(L.t("renderer_driver_applying"))
        Thread {
            val result = runCatching { RendererDriverController.setDriver(this, engine, driver) }
            runOnUiThread {
                result.onSuccess {
                    renderBackend = option
                    prefs.edit().putString("renderBackend", renderBackend).apply()
                    refreshChips()
                    updateRendererHint()
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(L.t("renderer_restart_title"))
                        .setMessage(L.t("renderer_restart_message"))
                        .setPositiveButton(L.t("close"), null)
                        .show()
                }.onFailure {
                    toast(L.f("renderer_driver_failed", it.message ?: it.toString()))
                }
            }
        }.start()
    }

    private fun updateRendererHint() {
        if (!::renderHint.isInitialized) return
        val supported = supportedGlesVersion()
        val maxVersion = supported.first.toString() + "." + supported.second.toString()
        val active = when (renderBackend) {
            "GLES2" -> "OpenGL ES 2.0"
            "GLES3" -> "OpenGL ES 3.x"
            "ANGLE" -> "ANGLE (Android system driver)"
            "VULKAN" -> "Vulkan native blit renderer"
            else -> "Auto → OpenGL ES " + if (supported.first >= 3) "3.x" else "2.0"
        }
        renderHint.text = when (renderBackend) {
            "ANGLE" -> L.t("renderer_angle_restart")
            "VULKAN" -> L.t("renderer_vulkan_hint")
            else -> L.f("renderer_hint", active, maxVersion)
        }
    }

    private fun buildGameSection(parent: LinearLayout) {
        val card = sectionCard(parent, "04", L.t("sec_game"))
        card.addView(chipRow(listOf(true, false).map { g ->
            W.chip(this, if (g) L.t("games") else L.t("all_apps")) {
                gamesOnly = g
                refreshChips()
                rebuildGrid()
            }.also { filterChips.add(g to it) }
        }))
        gridNote = TextView(this).apply {
            textSize = 12f
            setTextColor(C.SUB)
            setPadding(0, dp(10), 0, 0)
            text = L.t("loading_apps")
        }
        card.addView(gridNote)
        appGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(appGrid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        orientationBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        orientationBox.addView(W.label(this, L.t("app_orientation")))
        orientationBox.addView(W.group(this, listOf(L.t("landscape"), L.t("portrait")), if (appOrientation == "PORTRAIT") 1 else 0) { i ->
            appOrientation = if (i == 1) "PORTRAIT" else "LANDSCAPE"
            prefs.edit().putString("appOrientation", appOrientation).apply()
            updateResult()
        })
        card.addView(orientationBox, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun buildEngineSection(parent: LinearLayout) {
        val card = sectionCard(parent, "02", L.t("sec_engine"))
        card.addView(chipRow(ENGINES.map { e ->
            W.chip(this, e.uppercase()) {
                engine = e
                prefs.edit().putString("engine", e).apply()
                refreshChips()
                if (e == "root") checkRoot()
                updateStatus()
            }.also { engineChips.add(e to it) }
        }))
        engineHint = TextView(this).apply {
            textSize = 12f
            setTextColor(C.SUB)
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(engineHint)
        adbRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
            addView(W.cutButton(this@MainActivity, L.t("pair"), withAlpha(C.ACCENT, 0x22), C.ACCENT, C.ACCENT) { pairAdb() },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            addView(W.cutButton(this@MainActivity, L.t("connect"), withAlpha(C.ACCENT2, 0x22), C.ACCENT2, C.ACCENT2) { connectAdb() },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        card.addView(adbRow)
    }

    private fun buildOverlaySection(parent: LinearLayout) {
        val card = sectionCard(parent, "05", L.t("sec_overlay"))
        card.addView(W.label(this, L.t("preview")))
        preview = CrosshairView(this)
        preview.apply(overlay)
        val box = LinearLayout(this).apply {
            background = shape(C.FIELD, 12, C.STROKE)
            addView(preview, LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        card.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, dp(130)))
        card.addView(OverlayUi.controls(this, overlay) { preview.apply(overlay) })
    }

    private fun contactTile(mark: String, label: String, brandColor: Int, active: Boolean, onClick: () -> Unit): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(8), dp(4), dp(8))
            background = CutDrawable(withAlpha(brandColor, if (active) 0x28 else 0x18),
                withAlpha(brandColor, if (active) 0xAA else 0x66), dp(10).toFloat(), dp(1).toFloat())
            alpha = if (active) 1f else 0.72f
            isEnabled = active
            contentDescription = if (active) label else label + " - " + (if (L.lang == "id") "Segera hadir" else "Coming soon")
            if (active) setOnClickListener { onClick() }
        }
        tile.addView(TextView(this).apply {
            text = mark; textSize = if (mark == "f") 27f else 23f
            typeface = Typeface.create("sans-serif", Typeface.BOLD); gravity = Gravity.CENTER; setTextColor(brandColor)
        })
        tile.addView(TextView(this).apply {
            text = label; textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.04f; gravity = Gravity.CENTER; setTextColor(if (active) C.TEXT else brandColor)
        })
        return tile
    }

    private fun openSupportLink(url: String) {
        try { startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(url)), L.t("footer_contact"))) }
        catch (_: Exception) { toast(if (L.lang == "id") "Tidak dapat membuka tautan. Periksa browser atau koneksi internet." else "Could not open the link. Check your browser or internet connection.") }
    }

    private fun buildBackgroundSection(parent: LinearLayout) {
        val card = sectionCard(parent, "06", L.t("sec_background"))
        backgroundStatus = TextView(this).apply {
            textSize = 13f
            setTextColor(C.SUB)
            setPadding(0, 0, 0, dp(10))
        }
        card.addView(backgroundStatus)
        card.addView(W.cutButton(
            this,
            L.t("battery_settings"),
            withAlpha(C.ACCENT, 0x22),
            C.ACCENT,
            C.ACCENT
        ) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    toast(L.t("battery_settings_fail"))
                }
            }
        })
        card.addView(TextView(this).apply {
            text = L.t("background_note")
            textSize = 11f
            setTextColor(C.SUB)
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(10), 0, 0)
        })
        updateBackgroundStatus()
    }

    private fun updateBackgroundStatus() {
        if (!::backgroundStatus.isInitialized) return
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val unrestricted = pm.isIgnoringBatteryOptimizations(packageName)
        backgroundStatus.text = if (unrestricted) L.t("battery_unrestricted") else L.t("battery_optimized")
        backgroundStatus.setTextColor(if (unrestricted) C.ACCENT2 else C.SUB)
    }

    private fun buildFooter(parent: LinearLayout) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = CutDrawable(C.CARD, withAlpha(C.ACCENT2, 0x88), dp(14).toFloat(), dp(1).toFloat())
        }
        card.addView(TextView(this).apply {
            text = L.t("footer_dev")
            textSize = 20f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.2f
            setTextColor(C.ACCENT2)
            setShadowLayer(dp(8).toFloat(), 0f, 0f, C.ACCENT2)
        })
        card.addView(TextView(this).apply {
            text = L.t("footer_about")
            textSize = 13f
            setTextColor(C.TEXT)
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(8), 0, dp(12))
        })
        card.addView(W.label(this, L.t("footer_contact")))
        val contactRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        contactRow.addView(contactTile("f", "FACEBOOK", Color.rgb(24, 119, 242), true) {
            openSupportLink("https://www.facebook.com/share/1E1RreNF4L/")
        }, LinearLayout.LayoutParams(0, dp(76), 1f).apply { rightMargin = dp(6) })
        contactRow.addView(contactTile("☎", "WHATSAPP", Color.rgb(37, 211, 102), false) {},
            LinearLayout.LayoutParams(0, dp(76), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        contactRow.addView(contactTile("♪", "TIKTOK", Color.rgb(210, 210, 210), false) {},
            LinearLayout.LayoutParams(0, dp(76), 1f).apply { leftMargin = dp(6) })
        card.addView(contactRow)
        card.addView(TextView(this).apply {
            text = L.t("footer_risk")
            textSize = 11f
            setTextColor(C.SUB)
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(12), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = "StretchPlay v${BuildConfig.VERSION_NAME}"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(C.SUB)
            setPadding(0, dp(8), 0, 0)
        })
        parent.addView(card)
    }

    // ---- apps ----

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
                allApps.clear()
                allApps.addAll(result)
                rebuildGrid()
                updateDeploy()
            }
        }.start()
    }

    private fun rebuildGrid() {
        appGrid.removeAllViews()
        updateOrientationUi()
        var list = if (gamesOnly) allApps.filter { it.game } else allApps
        gridNote.text = if (gamesOnly && list.isEmpty() && allApps.isNotEmpty()) {
            list = allApps
            L.t("no_games")
        } else {
            L.f("apps_count", list.size)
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
            background = if (isSel) shape(withAlpha(C.ACCENT, 0x22), 14, C.ACCENT, 2) else shape(Color.TRANSPARENT, 14)
            addView(ImageView(this@MainActivity).apply { setImageDrawable(app.icon) }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(TextView(this@MainActivity).apply {
                text = app.label
                textSize = 11f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(if (isSel) C.ACCENT else C.TEXT)
                setPadding(0, dp(6), 0, 0)
            })
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                selected = app.component
                rebuildGrid()
                updateResult()
                updateDeploy()
            }
        }
    }

    private fun updateOrientationUi() {
        val app = allApps.firstOrNull { it.component == selected }
        orientationBox.visibility = if (app != null && !app.game) View.VISIBLE else View.GONE
    }

    // ---- state ----

    private fun currentSize(): Pair<Int, Int>? {
        val (rw, rh) = if (ratio == "CUSTOM") {
            val w = customRatioW.text.toString().toIntOrNull() ?: return null
            val h = customRatioH.text.toString().toIntOrNull() ?: return null
            if (w !in 1..8192 || h !in 1..8192) return null
            w to h
        } else {
            ratio.split(":").map { it.toInt() }.let { it[0] to it[1] }
        }
        val shortEdge = when (quality) {
            0 -> shortSide
            -1 -> {
                val value = customResolutionValue.text.toString().toIntOrNull() ?: return null
                if (value !in 200..8192) return null
                value
            }
            else -> quality.coerceAtLeast(2)
        }
        val width: Int
        val height: Int
        if (rw >= rh) {
            height = (shortEdge / 2 * 2).coerceAtLeast(2)
            width = ((height.toLong() * rw / rh).toInt() / 2 * 2).coerceAtLeast(2)
        } else {
            width = (shortEdge / 2 * 2).coerceAtLeast(2)
            height = ((width.toLong() * rh / rw).toInt() / 2 * 2).coerceAtLeast(2)
        }
        if (width !in 2..8192 || height !in 2..8192 || width.toLong() * height > 24_000_000L) return null
        val size = width to height
        val app = allApps.firstOrNull { it.component == selected }
        return if (app?.game == false && appOrientation == "PORTRAIT") size.second to size.first else size
    }

    private fun currentDpi(h: Int): Int = when (dpiChoice) {
        "AUTO" -> (baseDpi.toFloat() * h / shortSide).roundToInt().coerceIn(72, 1000)
        "CUSTOM" -> dpiCustom.coerceIn(72, 1000)
        else -> dpiChoice.toInt()
    }

    private fun refreshChips() {
        ratioChips.forEach { (k, v) -> W.style(this, v, k == ratio) }
        qualityChips.forEach { (k, v) -> W.style(this, v, k == quality) }
        rateChips.forEach { (k, v) -> W.style(this, v, k == rate) }
        dpiChips.forEach { (k, v) -> W.style(this, v, k == dpiChoice) }
        filterChips.forEach { (k, v) -> W.style(this, v, k == gamesOnly) }
        engineChips.forEach { (k, v) -> W.style(this, v, k == engine) }
        renderChips.forEach { (k, v) -> W.style(this, v, k == renderBackend) }
        updateRendererHint()
        displayModeChips.forEach { (k, v) -> W.style(this, v, k == displayMode) }
        customRatioBox.visibility = if (ratio == "CUSTOM") View.VISIBLE else View.GONE
        customResolutionBox.visibility = if (quality == -1) View.VISIBLE else View.GONE
        dpiCustomBox.visibility = if (dpiChoice == "CUSTOM") View.VISIBLE else View.GONE
        adbRow.visibility = if (engine == "adb") View.VISIBLE else View.GONE
        engineHint.text = when (engine) {
            "root" -> L.t("engine_hint_root")
            "adb" -> L.t("engine_hint_adb")
            "shizuku" -> L.t("engine_hint_shizuku")
            else -> L.t("engine_hint_none")
        }
    }

    private fun updateResult() {
        val size = currentSize()
        if (size == null) {
            resultText.text = L.t("invalid_size")
            resultText.setTextColor(C.DANGER)
        } else {
            resultText.text = "${size.first} × ${size.second} · ${rate}HZ · ${currentDpi(min(size.first, size.second))} DPI"
            resultText.setTextColor(C.TEXT)
        }
    }

    private fun updateDeploy() {
        val app = allApps.firstOrNull { it.component == selected }
        deployBtn.text = if (app == null) L.t("deploy_pick") else L.f("deploy_go", app.label.uppercase())
        deployBtn.background = if (app == null) CutDrawable(C.CARD, C.STROKE, dp(14).toFloat(), dp(1).toFloat())
        else CutDrawable(C.ACCENT_DARK, C.ACCENT, dp(14).toFloat(), dp(1).toFloat(), C.ACCENT2)
        deployBtn.setTextColor(if (app == null) C.SUB else Color.WHITE)
        pulse?.cancel()
        deployBtn.alpha = 1f
        if (app != null) {
            pulse = ObjectAnimator.ofFloat(deployBtn, "alpha", 1f, 0.8f).apply {
                duration = 900
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                start()
            }
        }
    }

    private fun animateIn(content: LinearLayout) {
        for (i in 0 until content.childCount) {
            val v = content.getChildAt(i)
            v.alpha = 0f
            v.translationY = dp(24).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(i * 60L).setDuration(320).start()
        }
    }

    // ---- engines ----

    private fun shizukuReady(): Boolean = try {
        Shizuku.pingBinder() && !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    private fun engineReady(): Boolean = when (engine) {
        "root" -> rootOk == true
        "adb" -> Build.VERSION.SDK_INT >= 30 && AdbEngine.isPaired(this)
        "shizuku" -> shizukuReady()
        else -> false
    }

    private fun checkRoot() {
        rootOk = null
        updateStatus()
        Thread {
            val ok = try {
                val p = ProcessBuilder("su", "-c", "id -u").redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText().trim()
                p.waitFor() == 0 && out.endsWith("0")
            } catch (t: Throwable) {
                false
            }
            rootOk = ok
            runOnUiThread { updateStatus() }
        }.start()
    }

    private fun updateStatus() {
        val (txt, color) = when (engine) {
            "root" -> when (rootOk) {
                null -> L.t("st_checking") to C.WARN
                true -> L.t("st_root_ready") to C.OK
                false -> L.t("st_no_root") to C.DANGER
            }
            "adb" -> when {
                Build.VERSION.SDK_INT < 30 -> L.t("st_adb_old") to C.DANGER
                !AdbEngine.isPaired(this) -> L.t("st_adb_pair") to C.WARN
                StretchAdbManager.connectedNow() -> L.t("st_adb_ok") to C.OK
                else -> L.t("st_adb_tap") to C.WARN
            }
            "shizuku" -> shizukuState()
            else -> L.t("st_choose") to C.WARN
        }
        statusPill.text = txt
        statusPill.setTextColor(color)
        statusPill.background = shape(withAlpha(color, 0x1F), 50, withAlpha(color, 0x88))
    }

    private fun shizukuState(): Pair<String, Int> = try {
        when {
            !Shizuku.pingBinder() -> L.t("st_shiz_off") to C.DANGER
            Shizuku.isPreV11() -> L.t("st_shiz_old") to C.DANGER
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> L.t("st_shiz_grant") to C.WARN
            else -> L.t("st_shiz_ok") to C.OK
        }
    } catch (t: Throwable) {
        L.t("st_error") to C.DANGER
    }

    private fun onStatusTap() {
        when (engine) {
            "root" -> {
                checkRoot()
                toast(L.t("t_root_hint"))
            }
            "adb" -> connectAdb()
            "shizuku" -> requestShizuku()
            else -> toast(L.t("t_choose_engine"))
        }
    }

    private fun requestShizuku() {
        try {
            if (!Shizuku.pingBinder()) {
                toast(L.t("t_start_shizuku"))
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                updateStatus()
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                toast(L.t("t_shiz_denied"))
            } else {
                Shizuku.requestPermission(1)
            }
        } catch (t: Throwable) {
            toast(t.toString())
        }
    }

    private fun connectAdb() {
        if (Build.VERSION.SDK_INT < 30) {
            toast(L.t("t_need11"))
            return
        }
        toast(L.t("t_connecting"))
        Thread {
            val ok = try { AdbEngine.connect(this) } catch (t: Throwable) { false }
            runOnUiThread {
                toast(if (ok) L.t("t_adb_connected") else L.t("t_adb_fail"))
                updateStatus()
            }
        }.start()
    }

    private fun pairAdb() {
        if (Build.VERSION.SDK_INT < 30) {
            toast(L.t("t_need11"))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            return
        }
        startPairing()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7) startPairing()
    }

    private fun startPairing() {
        AdbPairing.onResult = { ok, msg ->
            runOnUiThread {
                toast(if (ok) L.t("t_pair_ok") else L.f("t_pair_fail", msg))
                updateStatus()
            }
        }
        AdbPairing.start(this)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("pair_title"))
            .setMessage(L.t("pair_steps"))
            .setPositiveButton(L.t("open_dev")) { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            }
            .setNegativeButton(L.t("close"), null)
            .show()
    }

    private fun showHelp() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L.t("help_title"))
            .setMessage(L.t("help_text"))
            .setPositiveButton(L.t("close"), null)
            .show()
    }

    private fun deploy() {
        val comp = selected
        if (comp == null || allApps.none { it.component == comp }) {
            toast(L.t("t_pick_game"))
            return
        }
        if (engine.isEmpty()) {
            toast(L.t("t_choose_engine"))
            return
        }
        if (engine == "adb" && Build.VERSION.SDK_INT < 30) {
            toast(L.t("t_need11"))
            return
        }
        if (!engineReady()) {
            toast(L.t("t_not_ready"))
            updateStatus()
            return
        }
        val size = currentSize() ?: run {
            toast(L.t("t_custom_invalid"))
            return
        }
        prefs.edit()
            .putString("ratio", ratio).putInt("quality", quality).putInt("rate", rate)
            .putString("dpiChoice", dpiChoice).putInt("dpiCustom", dpiCustom)
            .putString("app", comp).putBoolean("gamesOnly", gamesOnly)
            .putString("appOrientation", appOrientation)
            .putString("displayMode", displayMode)
            .putInt("customRatioW", customRatioW.text.toString().toIntOrNull() ?: 20)
            .putInt("customRatioH", customRatioH.text.toString().toIntOrNull() ?: 9)
            .putInt("customResolutionValue", customResolutionValue.text.toString().toIntOrNull() ?: 1440)
            .apply()
        showLicenseDialog(comp, size)
    }

    private fun showLicenseDialog(comp: String, size: Pair<Int, Int>) {
        val savedKey = prefs.getString("license_key", "") ?: ""
        val deviceId = licenseDeviceId()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = shape(C.CARD, 20, C.STROKE)
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brandRow.addView(TextView(this).apply {
            text = "STRETCHPLAY"
            textSize = 12f
            letterSpacing = 0.18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(C.ACCENT)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        brandRow.addView(TextView(this).apply {
            text = if (L.lang == "id") "LISENSI PERANGKAT" else "DEVICE LICENSE"
            textSize = 9f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(C.ACCENT2)
            setPadding(dp(9), dp(6), dp(9), dp(6))
            background = shape(withAlpha(C.ACCENT2, 0x20), 8)
        })
        panel.addView(brandRow)

        panel.addView(TextView(this).apply {
            text = if (L.lang == "id") "Aktifkan perangkat Anda" else "Activate this device"
            textSize = 23f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(C.TEXT)
            setPadding(0, dp(13), 0, dp(4))
        })
        panel.addView(TextView(this).apply {
            text = if (L.lang == "id")
                "Gunakan License Key yang terikat khusus untuk perangkat ini. Belum punya key? Kirim permintaan ke admin."
            else
                "Use a License Key bound specifically to this device. Don't have one yet? Send a request to the admin."
            textSize = 12f
            setTextColor(C.SUB)
            setLineSpacing(0f, 1.12f)
            setPadding(0, 0, 0, dp(14))
        })

        val deviceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = shape(C.FIELD, 12, C.STROKE)
        }
        deviceCard.addView(TextView(this).apply {
            text = "DEVICE ID"
            textSize = 9f
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(C.SUB)
        })
        val deviceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        deviceRow.addView(TextView(this).apply {
            text = deviceId
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(C.TEXT)
            maxLines = 2
            setPadding(0, dp(5), dp(8), 0)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        deviceRow.addView(W.cutButton(this, if (L.lang == "id") "SALIN ID" else "COPY ID",
            withAlpha(C.ACCENT2, 0x22), C.ACCENT2, C.ACCENT2) {
            copyDeviceId(deviceId)
        })
        deviceCard.addView(deviceRow)
        panel.addView(deviceCard, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })

        val inputLabel = TextView(this).apply {
            text = if (L.lang == "id") "LICENSE KEY" else "LICENSE KEY"
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(C.SUB)
            setPadding(0, 0, 0, dp(7))
        }
        panel.addView(inputLabel)
        val input = EditText(this).apply {
            hint = "DS-XXXX-XXXX-XXXX"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
            setText(savedKey)
            setSelection(text.length)
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setTextColor(C.TEXT)
            setHintTextColor(C.SUB)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = shape(C.FIELD, 12, C.STROKE)
        }
        panel.addView(input, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        panel.addView(W.cutButton(this,
            if (L.lang == "id") "COPY KEY" else "COPY KEY",
            withAlpha(C.ACCENT2, 0x22), C.ACCENT2, C.ACCENT2) {
            val value = input.text.toString().trim().ifBlank { savedKey }
            if (value.isBlank()) toast(if (L.lang == "id") "Belum ada key untuk disalin" else "No key to copy")
            else copyLicenseKey(value)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(10)
        })

        panel.addView(W.cutButton(this,
            if (L.lang == "id") "＋  REQUEST LICENSE KEY" else "＋  REQUEST LICENSE KEY",
            withAlpha(C.ACCENT, 0x24), C.ACCENT, C.ACCENT) {
            submitLicenseRequest()
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(8)
        })

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (L.lang == "id") "Lisensi StretchPlay" else "StretchPlay License")
            .setView(panel)
            .setNegativeButton(L.t("close"), null)
            .setPositiveButton(if (L.lang == "id") "VERIFIKASI" else "VERIFY", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val key = input.text.toString().trim()
                if (key.isEmpty()) {
                    input.error = if (L.lang == "id") "License Key wajib diisi" else "License Key is required"
                    return@setOnClickListener
                }
                val onVerified: (Boolean, String) -> Unit = { ok, message ->
                    if (ok) {
                        prefs.edit().putString("license_key", key).apply()
                        dialog.dismiss()
                        launchStretch(comp, size)
                    } else {
                        toast(message)
                    }
                }
                if (key == savedKey.trim() && savedKey.isNotBlank()) {
                    validateLicense(key, onVerified)
                } else {
                    activateLicense(key, onVerified)
                }
            }
        }
        dialog.show()
    }

    private fun copyLicenseKey(value: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("StretchPlay License Key", value))
        toast(if (L.lang == "id") "License Key disalin" else "License Key copied")
    }

    private fun copyDeviceId(value: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("StretchPlay Device ID", value))
        toast(if (L.lang == "id") "Device ID disalin" else "Device ID copied")
    }

    private fun deviceName(): String = (Build.MANUFACTURER + " " + Build.MODEL).trim()

    private fun licenseDeviceId(): String {
        val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        if (!androidId.isNullOrBlank()) return androidId
        val saved = prefs.getString("license_device_id", null)
        if (!saved.isNullOrBlank()) return saved
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString("license_device_id", generated).apply()
        return generated
    }

    private fun submitLicenseRequest() {
        val progress = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (L.lang == "id") "Mengirim Permintaan" else "Sending Request")
            .setMessage(if (L.lang == "id") "Mengirim Device ID ke server..." else "Sending Device ID to server...")
            .setCancelable(false)
            .create()
        progress.show()

        Thread {
            var message = if (L.lang == "id") "Permintaan gagal dikirim." else "Unable to submit request."
            var success = false
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$LICENSE_API/request-key").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"
                val payload = JSONObject()
                    .put("device_id", licenseDeviceId())
                    .put("device_info", deviceInfo)
                    .toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val json = JSONObject(response.ifBlank { "{}" })
                success = code in 200..299 && json.optBoolean("success", false)
                message = if (success) {
                    if (L.lang == "id") {
                        "Permintaan berhasil dikirim. Device ID: ${licenseDeviceId()}\nSilakan tunggu persetujuan admin."
                    } else {
                        "Request submitted. Please wait for admin approval."
                    }
                } else {
                    json.optString("error", "Request rejected (HTTP $code)")
                }
            } catch (_: Exception) {
                // Keep the user-facing error generic.
            } finally {
                connection?.disconnect()
            }
            runOnUiThread {
                progress.dismiss()
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(if (success) {
                        if (L.lang == "id") "Permintaan Terkirim" else "Request Submitted"
                    } else {
                        if (L.lang == "id") "Permintaan Gagal" else "Request Failed"
                    })
                    .setMessage(message)
                    .setPositiveButton(L.t("close"), null)
                    .show()
            }
        }.start()
    }

    // Silent best-effort check on app launch. The result is deliberately not shown;
    // Deploy always performs a fresh server validation before starting StretchActivity.
    private fun validateSavedLicenseSilently() {
        val key = prefs.getString("license_key", "")?.trim().orEmpty()
        if (key.isBlank()) return
        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$LICENSE_API/validate").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                val payload = JSONObject()
                    .put("license_key", key)
                    .put("device_id", licenseDeviceId())
                    .put("device_name", deviceName())
                    .put("device_manufacturer", Build.MANUFACTURER)
                    .put("device_model", Build.MODEL)
                    .put("android_version", Build.VERSION.RELEASE)
                    .put("app_version", BuildConfig.VERSION_NAME)
                    .toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                stream?.use { it.readBytes() }
            } catch (_: Exception) {
                // No UI or local validity cache: Deploy must verify with the server.
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun activateLicense(key: String, done: (Boolean, String) -> Unit) {
        checkLicense(key, "activate", done)
    }

    private fun validateLicense(key: String, done: (Boolean, String) -> Unit) {
        checkLicense(key, "validate", done)
    }

    private fun checkLicense(key: String, endpoint: String, done: (Boolean, String) -> Unit) {
        val progress = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (L.lang == "id") "Memeriksa Lisensi" else "Checking License")
            .setMessage(if (L.lang == "id") "Menghubungi server lisensi..." else "Contacting license server...")
            .setCancelable(false)
            .create()
        progress.show()

        Thread {
            var success = false
            var message = if (L.lang == "id") "Tidak dapat menghubungi server lisensi" else "Unable to contact license server"
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$LICENSE_API/$endpoint").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                val payload = JSONObject()
                    .put("license_key", key)
                    .put("device_id", licenseDeviceId())
                    .put("device_name", deviceName())
                    .put("device_manufacturer", Build.MANUFACTURER)
                    .put("device_model", Build.MODEL)
                    .put("android_version", Build.VERSION.RELEASE)
                    .put("app_version", BuildConfig.VERSION_NAME)
                    .toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val json = JSONObject(response.ifBlank { "{}" })
                success = code in 200..299 && if (endpoint == "validate") {
                    json.optBoolean("valid", false)
                } else {
                    json.optBoolean("success", false)
                }
                message = if (success) {
                    val expiryValue = json.optString("expires_at", "").takeIf { it.isNotBlank() && it != "null" }
                    prefs.edit()
                        .putBoolean("license_activated", true)
                        .putLong("license_last_check", System.currentTimeMillis())
                        .putString("license_expires_at", expiryValue)
                        .putString("license_type", json.optString("license_type", "regular"))
                        .putString("license_activated_at", json.optString("activated_at", ""))
                        .apply()
                    json.optString("message", if (L.lang == "id") "Lisensi valid" else "License valid")
                } else if (endpoint == "validate" && L.lang == "id") {
                    "License Key sudah tidak aktif, kedaluwarsa, atau tidak cocok dengan perangkat. Silakan hubungi admin."
                } else if (endpoint == "validate") {
                    "This License Key is inactive, expired, or bound to another device. Please contact the admin."
                } else {
                    json.optString(
                        "message",
                        if (L.lang == "id") "Lisensi ditolak (HTTP $code)" else "License rejected (HTTP $code)"
                    )
                }
            } catch (_: Exception) {
                // Keep the user-facing error generic; do not expose network internals.
            } finally {
                connection?.disconnect()
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    progress.dismiss()
                    updateLicenseCountdown()
                    done(success, message)
                }
            }
        }.start()
    }

    private fun launchStretch(comp: String, size: Pair<Int, Int>) {
        startActivity(
            Intent(this, StretchActivity::class.java)
                .putExtra(StretchActivity.EXTRA_COMPONENT, comp)
                .putExtra(StretchActivity.EXTRA_WIDTH, size.first)
                .putExtra(StretchActivity.EXTRA_HEIGHT, size.second)
                .putExtra(StretchActivity.EXTRA_DPI, currentDpi(min(size.first, size.second)))
                .putExtra(StretchActivity.EXTRA_RATE, rate)
                .putExtra(StretchActivity.EXTRA_ENGINE, engine)
                .putExtra(StretchActivity.EXTRA_IS_GAME, allApps.firstOrNull { it.component == comp }?.game ?: true)
                .putExtra(StretchActivity.EXTRA_ORIENTATION, appOrientation)
                .putExtra(StretchActivity.EXTRA_DISPLAY_MODE, displayMode)
                .putExtra(StretchActivity.EXTRA_RENDER_BACKEND, renderBackend)
        )
    }

    // ---- UI helpers ----

    private fun sectionCard(parent: LinearLayout, num: String, title: String): LinearLayout {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        head.addView(TextView(this).apply {
            text = num
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(C.BG)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = shape(C.ACCENT, 6)
        })
        head.addView(TextView(this).apply {
            text = title
            textSize = 16f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.15f
            setTextColor(C.TEXT)
            setPadding(dp(10), 0, 0, 0)
        })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
            background = CutDrawable(C.CARD, C.STROKE, dp(14).toFloat(), dp(1).toFloat())
        }
        // Wrap header + card so they animate as one block.
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(head)
            addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        parent.addView(block, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(22) })
        return card
    }

    private fun chipRow(chips: List<View>): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chips.forEach {
            row.addView(it)
            row.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
    }

    private fun dimensionInputRow(widthField: EditText, heightField: EditText): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(10))
            addView(widthField, LinearLayout.LayoutParams(0, dp(46), 1f))
            addView(TextView(this@MainActivity).apply {
                text = "×"
                textSize = 18f
                setTextColor(C.SUB)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(32), WRAP_CONTENT))
            addView(heightField, LinearLayout.LayoutParams(0, dp(46), 1f))
        }

    private fun numberField(value: Int) = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setSingleLine()
        setText(value.toString())
        gravity = Gravity.CENTER
        textSize = 16f
        typeface = Typeface.MONOSPACE
        setTextColor(C.TEXT)
        setPadding(dp(10), 0, dp(10), 0)
        background = shape(C.FIELD, 10, C.STROKE)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        private fun greatestCommonDivisor(a: Int, b: Int): Int {
            var x = a
            var y = b
            while (y != 0) {
                val remainder = x % y
                x = y
                y = remainder
            }
            return x.coerceAtLeast(1)
        }

        private const val LICENSE_API = "https://displaystretch-license-api.emelias297.workers.dev"
        private const val COLUMNS = 4
        private val RATIOS = listOf("4:3", "16:10", "16:9", "CUSTOM")
        private val QUALITIES = listOf(540, 720, 900, 940, 1080, 1440, 1920, 2560, 0, -1)
        private val DPIS = listOf("AUTO", "240", "320", "400", "480", "CUSTOM")
        private val ENGINES = listOf("root", "adb", "shizuku")
        private val ACTIVE_RENDER_BACKENDS = setOf("AUTO", "GLES2", "GLES3", "ANGLE", "VULKAN")
        private val RENDER_OPTIONS = listOf(
            "AUTO" to "renderer_auto",
            "GLES2" to "renderer_gles2",
            "GLES3" to "renderer_gles3",
            "VULKAN" to "renderer_vulkan",
            "ANGLE" to "renderer_angle"
        )
    }
}
