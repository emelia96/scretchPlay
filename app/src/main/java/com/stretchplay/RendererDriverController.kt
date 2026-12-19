package com.stretchplay

import android.content.Context
import rikka.shizuku.Shizuku

/**
 * Controls Android's per-package ANGLE driver override.
 *
 * ANGLE is selected by Android before the app creates its EGL context; it cannot
 * be switched safely inside an already-running process. The user must restart
 * StretchPlay after changing this setting.
 */
object RendererDriverController {
    private const val PKGS_KEY = "angle_gl_driver_selection_pkgs"
    private const val VALUES_KEY = "angle_gl_driver_selection_values"

    fun setDriver(context: Context, engine: String, driver: String) {
        require(driver in setOf("angle", "native", "default")) { "Unsupported graphics driver" }

        val anglePackages = runShell(context, engine, "pm list packages | grep -i angle || true")
        if (driver == "angle" && anglePackages.isBlank()) {
            throw IllegalStateException("No ANGLE driver package is installed or exposed by Android.")
        }

        val oldPackages = setting(context, engine, PKGS_KEY)
        val oldValues = setting(context, engine, VALUES_KEY)
        val packages = splitSetting(oldPackages)
        val values = splitSetting(oldValues)
        if (packages.size != values.size) {
            throw IllegalStateException("Android returned mismatched ANGLE driver settings; no changes were made.")
        }

        val entries = LinkedHashMap<String, String>()
        packages.indices.forEach { index -> entries[packages[index]] = values[index] }
        entries[context.packageName] = driver

        val newPackages = entries.keys.joinToString(",")
        val newValues = entries.values.joinToString(",")
        val command = "settings put global $PKGS_KEY ${quote(newPackages)} && " +
            "settings put global $VALUES_KEY ${quote(newValues)}"
        runShell(context, engine, command)

        val verifiedPackages = splitSetting(setting(context, engine, PKGS_KEY))
        val verifiedValues = splitSetting(setting(context, engine, VALUES_KEY))
        if (verifiedPackages.size != verifiedValues.size ||
            verifiedPackages.zip(verifiedValues).none { it.first == context.packageName && it.second == driver }) {
            throw IllegalStateException("Android did not confirm the requested graphics driver setting.")
        }
    }

    private fun setting(context: Context, engine: String, key: String): String =
        runShell(context, engine, "settings get global $key").trim()

    private fun splitSetting(value: String): List<String> =
        if (value.isBlank() || value == "null") emptyList()
        else value.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun runShell(context: Context, engine: String, command: String): String {
        return when (engine) {
            "root" -> {
                val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().use { it.readText() }
                val exit = process.waitFor()
                if (exit != 0) throw IllegalStateException(output.ifBlank { "Root command failed ($exit)." })
                output
            }
            "shizuku" -> {
                if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    throw IllegalStateException("Shizuku permission is not available.")
                }
                // Shizuku API 13.1.5 keeps newProcess private; access the pinned
                // compatibility method reflectively. The API plans to remove it in v14.
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                ).apply { isAccessible = true }
                val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
                val output = process.inputStream.bufferedReader().use { it.readText() }
                val exit = process.waitFor()
                if (exit != 0) throw IllegalStateException(output.ifBlank { "Shizuku shell command failed ($exit)." })
                output
            }
            "adb" -> {
                if (!AdbEngine.connect(context)) throw IllegalStateException("Wireless debugging is not connected.")
                val stream = StretchAdbManager.get(context).openStream("shell:$command")
                try {
                    stream.openInputStream().bufferedReader().use { it.readText() }
                } finally {
                    runCatching { stream.close() }
                }
            }
            else -> throw IllegalStateException("Select Root, ADB, or Shizuku first.")
        }
    }
}
