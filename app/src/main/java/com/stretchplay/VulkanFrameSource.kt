package com.stretchplay

import android.graphics.ImageFormat
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * GPU-oriented frame source for the future Vulkan path.
 *
 * The VirtualDisplay can render into [surface]. Images are PRIVATE and requested with
 * GPU_SAMPLED_IMAGE usage so Android can provide HardwareBuffers suitable for GPU import.
 *
 * The callback is synchronous with respect to the Image lifetime: the supplied HardwareBuffer
 * is valid only until the callback returns and the Image is closed. Native code that needs to
 * retain it must call AHardwareBuffer_acquire before returning.
 *
 * This class deliberately does not perform CPU pixel copies.
 */
internal class VulkanFrameSource(
    width: Int,
    height: Int,
    maxImages: Int = 3,
    private val onFrame: (HardwareBuffer, Int, Int, Long) -> Unit,
    private val onError: (Throwable) -> Unit = {},
) : Closeable {

    private val closed = AtomicBoolean(false)
    private val thread = HandlerThread("StretchPlay-VulkanFrames").apply { start() }
    private val handler = Handler(thread.looper)
    private val reader: ImageReader

    val surface: Surface
        get() = reader.surface

    init {
        require(width > 0 && height > 0) { "Frame dimensions must be positive" }
        require(maxImages in 2..8) { "maxImages must be between 2 and 8" }

        reader = ImageReader.newInstance(
            width,
            height,
            ImageFormat.PRIVATE,
            maxImages,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE,
        )
        reader.setOnImageAvailableListener({ source ->
            if (closed.get()) return@setOnImageAvailableListener
            var image: Image? = null
            try {
                image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                val buffer = image.hardwareBuffer
                    ?: throw IllegalStateException("ImageReader did not provide a HardwareBuffer")
                onFrame(buffer, image.width, image.height, image.timestamp)
            } catch (t: Throwable) {
                if (!closed.get()) onError(t)
            } finally {
                image?.close()
            }
        }, handler)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { reader.setOnImageAvailableListener(null, null) }
        runCatching { reader.close() }
        thread.quitSafely()
    }
}
