package com.stretchplay

/**
 * Native Vulkan capability probe.
 *
 * This only enumerates Vulkan devices and required external-memory support. It does not
 * render frames; the Vulkan renderer remains unavailable until the ImageReader/AHardwareBuffer
 * input and native swapchain pipeline are implemented and validated.
 */
internal object VulkanNative {
    private val libraryLoaded: Boolean = runCatching {
        System.loadLibrary("stretchplay_vulkan")
        true
    }.getOrDefault(false)

    fun probe(): String {
        if (!libraryLoaded) return "UNAVAILABLE|Native Vulkan probe is not installed"
        return runCatching { nativeProbe() }
            .getOrElse { "ERROR|Vulkan probe failed: ${it.message ?: it.javaClass.simpleName}" }
    }

    private external fun nativeProbe(): String
}
