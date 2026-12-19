package com.stretchplay

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.roundToInt

/**
 * The virtual display renders into a SurfaceTexture owned by this renderer.
 * Frames are drawn either stretched edge-to-edge or aspect-fitted with black bars.
 */
class GameRenderer(
    private val vw: Int,
    private val vh: Int,
    private val fitMode: Boolean,
    private val onSurface: (Surface) -> Unit,
    private val onFirstFrame: () -> Unit,
) : GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    lateinit var glView: GLSurfaceView

    /** Frames per second delivered by the game's virtual display. */
    @Volatile var fps = 0

    private var tex = 0
    private var prog = 0
    private var aPos = 0
    private var aTex = 0
    private var uMtx = 0
    private var uSampler = 0
    private var uTexelStepX = 0
    private var uTexelStepY = 0
    private var uSharpness = 0
    private var st: SurfaceTexture? = null
    private var surface: Surface? = null
    private val lock = Any()
    private var pending = false
    private var sawFrame = false
    private val mtx = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private var frames = 0
    private var lastT = 0L

    private val quad = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))
        position(0)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        release()
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        prog = buildProgram()
        aPos = GLES20.glGetAttribLocation(prog, "aPos")
        aTex = GLES20.glGetAttribLocation(prog, "aTex")
        uMtx = GLES20.glGetUniformLocation(prog, "uMtx")
        uSampler = GLES20.glGetUniformLocation(prog, "sTex")
        uTexelStepX = GLES20.glGetUniformLocation(prog, "uTexelStepX")
        uTexelStepY = GLES20.glGetUniformLocation(prog, "uTexelStepY")
        uSharpness = GLES20.glGetUniformLocation(prog, "uSharpness")
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        tex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val s = SurfaceTexture(tex)
        s.setDefaultBufferSize(vw, vh)
        s.setOnFrameAvailableListener(this)
        st = s
        val sf = Surface(s)
        surface = sf
        sawFrame = false
        synchronized(lock) { pending = false }
        onSurface(sf)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val viewAspect = width.toFloat() / height.coerceAtLeast(1)
        val contentAspect = vw.toFloat() / vh.coerceAtLeast(1)
        val sx = if (!fitMode || viewAspect <= contentAspect) 1f else contentAspect / viewAspect
        val sy = if (!fitMode || viewAspect >= contentAspect) 1f else viewAspect / contentAspect
        quad.clear()
        quad.put(floatArrayOf(
            -sx, -sy, 0f, 0f,
             sx, -sy, 1f, 0f,
            -sx,  sy, 0f, 1f,
             sx,  sy, 1f, 1f
        ))
        quad.position(0)
    }

    override fun onDrawFrame(gl: GL10?) {
        var updated = false
        synchronized(lock) {
            if (pending) {
                st?.updateTexImage()
                st?.getTransformMatrix(mtx)
                pending = false
                frames++
                updated = true
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (lastT == 0L) lastT = now
        if (now - lastT >= 1000) {
            fps = (frames * 1000f / (now - lastT)).roundToInt()
            frames = 0
            lastT = now
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (!sawFrame && !updated) return

        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glUniform1i(uSampler, 0)
        GLES20.glUniformMatrix4fv(uMtx, 1, false, mtx, 0)
        // SurfaceTexture may crop, rotate or scale its coordinates. Transform the
        // one-source-texel offsets with the same matrix before sampling neighbors.
        val texelX = 1f / vw.coerceAtLeast(1)
        val texelY = 1f / vh.coerceAtLeast(1)
        GLES20.glUniform2f(uTexelStepX, mtx[0] * texelX, mtx[1] * texelX)
        GLES20.glUniform2f(uTexelStepY, mtx[4] * texelY, mtx[5] * texelY)
        // A restrained unsharp mask restores some edge contrast after non-integer upscaling.
        GLES20.glUniform1f(uSharpness, 0.16f)
        quad.position(0)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(aPos)
        quad.position(2)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        if (updated && !sawFrame) {
            sawFrame = true
            onFirstFrame()
        }
    }

    override fun onFrameAvailable(s: SurfaceTexture?) {
        synchronized(lock) { pending = true }
        glView.requestRender()
    }

    fun release() {
        runCatching { surface?.release() }
        runCatching { st?.release() }
        surface = null
        st = null
    }

    private fun buildProgram(): Int {
        // Prefer high precision for texture coordinates when the GLES 2.0 driver supports it.
        // Keep mediump as a compatibility fallback for older GPUs.
        val range = IntArray(2)
        val precision = IntArray(1)
        val supportsFragmentHighp = runCatching {
            GLES20.glGetShaderPrecisionFormat(
                GLES20.GL_FRAGMENT_SHADER,
                GLES20.GL_HIGH_FLOAT,
                range, 0,
                precision, 0
            )
            precision[0] > 0
        }.getOrDefault(false)
        val shaderPrecision = if (supportsFragmentHighp) "highp" else "mediump"
        val vs = compile(GLES20.GL_VERTEX_SHADER, VS.replace("PRECISION", shaderPrecision))
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, FS.replace("PRECISION", shaderPrecision))
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    companion object {
        private const val VS = """
            precision PRECISION float;
            attribute vec4 aPos;
            attribute vec2 aTex;
            uniform mat4 uMtx;
            varying PRECISION vec2 vTex;
            void main() {
                gl_Position = aPos;
                vTex = (uMtx * vec4(aTex, 0.0, 1.0)).xy;
            }
        """
        private const val FS = """
            #extension GL_OES_EGL_image_external : require
            precision PRECISION float;
            varying PRECISION vec2 vTex;
            uniform samplerExternalOES sTex;
            uniform vec2 uTexelStepX;
            uniform vec2 uTexelStepY;
            uniform float uSharpness;
            void main() {
                vec4 center = texture2D(sTex, vTex);
                vec3 neighbors = texture2D(sTex, vTex + uTexelStepX).rgb
                    + texture2D(sTex, vTex - uTexelStepX).rgb
                    + texture2D(sTex, vTex + uTexelStepY).rgb
                    + texture2D(sTex, vTex - uTexelStepY).rgb;
                vec3 localAverage = neighbors * 0.25;
                vec3 sharpened = center.rgb + (center.rgb - localAverage) * uSharpness;
                gl_FragColor = vec4(clamp(sharpened, 0.0, 1.0), center.a);
            }
        """
    }
}
