package com.stretchplay

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.InputType
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import kotlin.math.min
import kotlin.math.roundToInt

/** Home screen: Shizuku status, virtual display size, and the list of apps to launch. */
class MainActivity : Activity() {

    private class AppEntry(val label: String, val component: ComponentName, val icon: Drawable)

    private lateinit var status: TextView
    private lateinit var grantBtn: Button
    private lateinit var widthIn: EditText
    private lateinit var heightIn: EditText
    private lateinit var dpiIn: EditText
    private val apps = ArrayList<AppEntry>()
    private val adapter = AppAdapter()

    private val binderReceived = Shizuku.OnBinderReceivedListener { runOnUiThread { updateStatus() } }
    private val binderDead = Shizuku.OnBinderDeadListener { runOnUiThread { updateStatus() } }
    private val permResult = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { updateStatus() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(m)
        val shortSide = min(m.widthPixels, m.heightPixels)
        val h0 = min(1080, shortSide)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), 0)
        }
        root.addView(TextView(this).apply {
            text = "StretchPlay"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Runs an app on a virtual display with the size below and stretches it to fill the screen. Requires Shizuku."
            textSize = 13f
        })
        status = TextView(this).apply { setPadding(0, dp(10), 0, dp(4)) }
        root.addView(status)
        grantBtn = Button(this).apply {
            text = "Grant Shizuku permission"
            setOnClickListener { requestShizuku() }
        }
        root.addView(grantBtn)

        widthIn = numberField(h0 * 4 / 3)
        heightIn = numberField(h0)
        dpiIn = numberField((m.densityDpi.toFloat() * h0 / shortSide).roundToInt())
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(labeled("Width (px)", widthIn), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(labeled("Height (px)", heightIn), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(labeled("DPI", dpiIn), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        root.addView(row)

        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(Triple("4:3", 4, 3), Triple("16:10", 16, 10), Triple("16:9", 16, 9)).forEach { (name, rw, rh) ->
            presets.addView(Button(this).apply {
                text = name
                setOnClickListener {
                    val h = heightIn.text.toString().toIntOrNull() ?: return@setOnClickListener
                    widthIn.setText((h * rw / rh).toString())
                }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        root.addView(presets)

        root.addView(TextView(this).apply {
            text = "Tap an app to launch it stretched (it will be restarted):"
            setPadding(0, dp(10), 0, dp(4))
        })
        val list = ListView(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> launch(apps[pos]) }
        root.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)

        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permResult)
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permResult)
        super.onDestroy()
    }

    private fun shizukuReady(): Boolean = try {
        Shizuku.pingBinder() && !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    private fun updateStatus() {
        var needGrant = false
        status.text = try {
            when {
                !Shizuku.pingBinder() -> "Shizuku is not running. Start it in the Shizuku app."
                Shizuku.isPreV11() -> "Shizuku is too old. Please update it."
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> {
                    needGrant = true
                    "Shizuku permission not granted."
                }
                else -> "Shizuku ready (" + (if (Shizuku.getUid() == 0) "root" else "adb") + " mode)."
            }
        } catch (t: Throwable) {
            "Shizuku error: $t"
        }
        grantBtn.visibility = if (needGrant) View.VISIBLE else View.GONE
    }

    private fun requestShizuku() {
        try {
            if (!Shizuku.pingBinder()) {
                toast("Start Shizuku first.")
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                toast("Permission was denied. Allow StretchPlay in the Shizuku app.")
            } else {
                Shizuku.requestPermission(1)
            }
        } catch (t: Throwable) {
            toast("Shizuku error: $t")
        }
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val result = pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map {
                    AppEntry(
                        it.loadLabel(pm).toString(),
                        ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                        it.loadIcon(pm),
                    )
                }
                .sortedBy { it.label.lowercase() }
            runOnUiThread {
                apps.clear()
                apps.addAll(result)
                adapter.notifyDataSetChanged()
            }
        }.start()
    }

    private fun launch(app: AppEntry) {
        if (!shizukuReady()) {
            toast("Shizuku is not ready.")
            updateStatus()
            return
        }
        val w = widthIn.text.toString().toIntOrNull()
        val h = heightIn.text.toString().toIntOrNull()
        val d = dpiIn.text.toString().toIntOrNull()
        if (w == null || h == null || d == null || w !in 200..4000 || h !in 200..4000 || d !in 72..1000) {
            toast("Check width, height (200-4000) and DPI (72-1000).")
            return
        }
        startActivity(
            Intent(this, StretchActivity::class.java)
                .putExtra(StretchActivity.EXTRA_COMPONENT, app.component.flattenToShortString())
                .putExtra(StretchActivity.EXTRA_WIDTH, w)
                .putExtra(StretchActivity.EXTRA_HEIGHT, h)
                .putExtra(StretchActivity.EXTRA_DPI, d)
        )
    }

    private inner class AppAdapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(position: Int): Any = apps[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? LinearLayout ?: LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                addView(ImageView(this@MainActivity), LinearLayout.LayoutParams(dp(40), dp(40)))
                addView(TextView(this@MainActivity).apply {
                    textSize = 16f
                    setPadding(dp(12), 0, 0, 0)
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            val app = apps[position]
            (row.getChildAt(0) as ImageView).setImageDrawable(app.icon)
            (row.getChildAt(1) as TextView).text = app.label
            return row
        }
    }

    private fun numberField(value: Int) = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setSingleLine()
        setText(value.toString())
    }

    private fun labeled(label: String, field: EditText) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, dp(8), 0)
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 12f
        })
        addView(field, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
}
