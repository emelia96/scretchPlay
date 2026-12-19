package com.stretchplay

import android.view.Surface

/**
 * JNI bridge for the native Vulkan blitter.
 *
 * The current transport copies RGBA frames from ImageReader to a host-visible Vulkan staging
 * buffer. This is a compatibility-first implementation; direct AHardwareBuffer import remains
 * a future optimization and is not claimed to be active.
 */
internal object VulkanNative {
    private val libraryLoaded: Boolean = runCatching {
        System.loadLibrary("stretchplay_vulkan")
        true
    }.getOrDefault(false)

    fun probe(): String {
        if (!libraryLoaded) return "UNAVAILABLE|Native Vulkan library is not installed"
        return runCatching { nativeProbe() }
            .getOrElse { "ERROR|Vulkan probe failed: ${it.message ?: it.javaClass.simpleName}" }
    }

    fun create(surface: Surface, width: Int, height: Int, fit: Boolean): String {
        if (!libraryLoaded) return "ERROR|Native Vulkan library is not installed"
        return runCatching { nativeCreate(surface, width, height, fit) }
            .getOrElse { "ERROR|${it.message ?: it.javaClass.simpleName}" }
    }

    fun render(width: Int, height: Int, rgba: ByteArray): Boolean {
        if (!libraryLoaded) return false
        return runCatching { nativeRender(width, height, rgba) }.getOrDefault(false)
    }

    fun destroy() {
        if (libraryLoaded) runCatching { nativeDestroy() }
    }

    private external fun nativeProbe(): String
    private external fun nativeCreate(surface: Surface, width: Int, height: Int, fit: Boolean): String
    private external fun nativeRender(width: Int, height: Int, rgba: ByteArray): Boolean
    private external fun nativeDestroy()
}
