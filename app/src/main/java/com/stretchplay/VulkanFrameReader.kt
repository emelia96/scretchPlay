package com.stretchplay

import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CPU-readable frame source for the Vulkan backend.
 *
 * The virtual display renders into this ImageReader surface. Frames are copied into tightly
 * packed RGBA bytes before the Image is closed, so no Image/HardwareBuffer lifetime leaks into
 * the native renderer. This is an intentionally conservative first transport path; a later
 * AHardwareBuffer import path can replace the copy without changing the display service protocol.
 */
internal class VulkanFrameReader(
    width: Int,
    height: Int,
    private val onFrame: (width: Int, height: Int, rgba: ByteArray) -> Unit,
    private val onError: (Throwable) -> Unit = {},
) : AutoCloseable {

    private val frameWidth = width.coerceAtLeast(1)
    private val frameHeight = height.coerceAtLeast(1)
    private val closed = AtomicBoolean(false)
    private val rgbaBuffer = ByteArray(frameWidth * frameHeight * 4)
    private val thread = HandlerThread("StretchPlay-VulkanFrames").apply { start() }
    private val handler = Handler(thread.looper)
    private val reader = ImageReader.newInstance(
        frameWidth,
        frameHeight,
        PixelFormat.RGBA_8888,
        MAX_IMAGES
    )

    val surface: Surface
        get() = reader.surface

    init {
        reader.setOnImageAvailableListener({ source ->
            if (closed.get()) return@setOnImageAvailableListener
            var image: Image? = null
            try {
                image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                val plane = image.planes.firstOrNull()
                    ?: throw IllegalStateException("ImageReader returned no pixel plane")
                val rgba = copyRgbaPlane(
                    plane.buffer,
                    image.width,
                    image.height,
                    plane.rowStride,
                    plane.pixelStride,
                    rgbaBuffer
                )
                if (!closed.get()) onFrame(image.width, image.height, rgba)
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
        runCatching { thread.quitSafely() }
    }

    private fun copyRgbaPlane(
        source: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        output: ByteArray,
    ): ByteArray {
        require(pixelStride >= 4) { "Unsupported RGBA pixel stride: $pixelStride" }
        require(output.size >= width * height * 4) { "RGBA frame exceeds the allocated buffer" }
        val input = source.duplicate()
        val base = input.position()
        for (y in 0 until height) {
            val sourceRow = base + y * rowStride
            val targetRow = y * width * 4
            for (x in 0 until width) {
                val sourcePixel = sourceRow + x * pixelStride
                val targetPixel = targetRow + x * 4
                if (sourcePixel + 3 >= input.limit()) {
                    throw IllegalStateException("Image plane ended before the last pixel")
                }
                output[targetPixel] = input.get(sourcePixel)
                output[targetPixel + 1] = input.get(sourcePixel + 1)
                output[targetPixel + 2] = input.get(sourcePixel + 2)
                output[targetPixel + 3] = input.get(sourcePixel + 3)
            }
        }
        return output
    }

    companion object {
        private const val MAX_IMAGES = 3
    }
}
