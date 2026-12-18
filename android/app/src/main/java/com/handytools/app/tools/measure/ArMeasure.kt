package com.handytools.app.tools.measure

import android.app.Activity
import android.content.Context
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * The AR tape measure on ARCore (the iPhone's ARMeasure on ARKit). ARCore is optional: on a phone without it the page
 * offers the on-screen ruler and measuring from a photo instead. The camera picture is drawn with GL; the points,
 * lines and sizes are drawn over it by the page, from [screen] each frame.
 */
class ArMeasure(private val ctx: Context) : GLSurfaceView.Renderer {
    enum class Support { CHECKING, READY, NEEDS_INSTALL, UNSUPPORTED }

    var support by mutableStateOf(Support.CHECKING)
        private set
    var hasSurface by mutableStateOf(false)
        private set
    var tracking by mutableStateOf(false)
        private set
    /** Every placed point, in the world (metres). */
    var points by mutableStateOf<List<V3>>(emptyList())
        private set
    /** Where each placed point is on screen now (pixels; null when behind the camera), and the aim circle's hit. */
    var screen by mutableStateOf<List<Pair<Float, Float>?>>(emptyList())
        private set
    var aim by mutableStateOf<V3?>(null)
        private set
    var problem by mutableStateOf<String?>(null)

    private var session: Session? = null
    private val anchors = ArrayList<Anchor>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var pendingPlace = false
    @Volatile private var pendingUndo = false
    @Volatile private var pendingReset = false
    private var tex = -1
    private var program = 0
    private var w = 1; private var h = 1
    @Volatile private var rot = Surface.ROTATION_0
    @Volatile private var geometryDirty = true
    private val quad: FloatBuffer = floats(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val uv: FloatBuffer = floats(FloatArray(8))
    private var texSet = false

    fun check() {
        val a = runCatching { ArCoreApk.getInstance().checkAvailability(ctx) }.getOrNull()
        support = when {
            a == null -> Support.UNSUPPORTED
            a.isTransient -> { main.postDelayed({ check() }, 300); Support.CHECKING }
            a == ArCoreApk.Availability.SUPPORTED_INSTALLED -> Support.READY
            a.isSupported -> Support.NEEDS_INSTALL
            else -> Support.UNSUPPORTED
        }
    }

    /** Asks Google Play Services for AR to install (only when the person taps it). True once it's there. */
    fun install(activity: Activity): Boolean = runCatching {
        ArCoreApk.getInstance().requestInstall(activity, true) == ArCoreApk.InstallStatus.INSTALLED
    }.getOrDefault(false).also { if (it) support = Support.READY }

    fun resume(): Boolean {
        if (support != Support.READY) return false
        return runCatching {
            val s = session ?: Session(ctx).also { s ->
                val c = Config(s).apply {
                    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    focusMode = Config.FocusMode.AUTO
                    updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) depthMode = Config.DepthMode.AUTOMATIC
                }
                s.configure(c); session = s
            }
            s.resume(); geometryDirty = true; true
        }.getOrElse { problem = "The camera couldn't start for AR. Close other camera apps and try again."; false }
    }
    fun pause() { runCatching { session?.pause() } }
    fun close() { runCatching { session?.close() }; session = null; texSet = false }

    fun place() { pendingPlace = true }
    fun undo() { pendingUndo = true }
    fun reset() { pendingReset = true }

    // ---------------------------------------------------------------- GL

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        val t = IntArray(1); GLES20.glGenTextures(1, t, 0); tex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        program = link(VERTEX, FRAGMENT)
        texSet = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        w = width; h = height
        GLES20.glViewport(0, 0, width, height)
        @Suppress("DEPRECATION")
        rot = runCatching { (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation }.getOrDefault(Surface.ROTATION_0)
        geometryDirty = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val s = session ?: return
        if (!texSet) { s.setCameraTextureName(tex); texSet = true; geometryDirty = true }
        if (geometryDirty) { s.setDisplayGeometry(rot, w, h); geometryDirty = false }
        val frame = runCatching { s.update() }.getOrNull() ?: return
        if (frame.hasDisplayGeometryChanged()) {
            quad.position(0); uv.position(0)
            frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, uv)
        }
        if (frame.timestamp != 0L) drawBackground()
        step(frame)
    }

    private fun step(frame: Frame) {
        val cam = frame.camera
        val isTracking = cam.trackingState == TrackingState.TRACKING
        if (pendingReset) { anchors.forEach { it.detach() }; anchors.clear(); pendingReset = false }
        if (pendingUndo) { anchors.removeLastOrNull()?.detach(); pendingUndo = false }
        var aimAt: V3? = null
        var anchorHit: com.google.ar.core.HitResult? = null
        if (isTracking) {
            // The aim circle in the middle: a found surface first, then a depth point, then a feature point on a surface.
            val hits = frame.hitTest(w / 2f, h / 2f)
            anchorHit = hits.firstOrNull { val t = it.trackable; t is Plane && t.isPoseInPolygon(it.hitPose) && t.trackingState == TrackingState.TRACKING }
                ?: hits.firstOrNull { it.trackable is DepthPoint }
                ?: hits.firstOrNull { val t = it.trackable; t is Point && t.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL }
            anchorHit?.hitPose?.let { aimAt = V3(it.tx(), it.ty(), it.tz()) }
        }
        if (pendingPlace) {
            pendingPlace = false
            anchorHit?.let { runCatching { anchors.add(it.createAnchor()) } }
        }
        val pts = anchors.map { val p = it.pose; V3(p.tx(), p.ty(), p.tz()) }
        val view = FloatArray(16); val proj = FloatArray(16); val vp = FloatArray(16)
        cam.getViewMatrix(view, 0); cam.getProjectionMatrix(proj, 0, 0.05f, 100f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        val scr = pts.map { project(vp, it) }
        val surface = aimAt != null
        main.post { points = pts; screen = scr; aim = aimAt; hasSurface = surface; tracking = isTracking }
    }

    private fun project(vp: FloatArray, p: V3): Pair<Float, Float>? {
        val v = floatArrayOf(p.x, p.y, p.z, 1f); val o = FloatArray(4)
        Matrix.multiplyMV(o, 0, vp, 0, v, 0)
        if (o[3] <= 0f) return null
        return ((o[0] / o[3] + 1f) / 2f * w) to ((1f - o[1] / o[3]) / 2f * h)
    }

    private fun drawBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        val pos = GLES20.glGetAttribLocation(program, "a_Position"); val tc = GLES20.glGetAttribLocation(program, "a_TexCoord")
        quad.position(0); uv.position(0)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glVertexAttribPointer(tc, 2, GLES20.GL_FLOAT, false, 0, uv)
        GLES20.glEnableVertexAttribArray(pos); GLES20.glEnableVertexAttribArray(tc)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(pos); GLES20.glDisableVertexAttribArray(tc)
        GLES20.glDepthMask(true)
    }

    private fun link(vs: String, fs: String): Int {
        fun shader(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
        return GLES20.glCreateProgram().also { p ->
            GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs)); GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs)); GLES20.glLinkProgram(p)
        }
    }

    companion object {
        private fun floats(a: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
        private const val VERTEX = "attribute vec4 a_Position; attribute vec2 a_TexCoord; varying vec2 v_TexCoord; void main() { gl_Position = a_Position; v_TexCoord = a_TexCoord; }"
        private const val FRAGMENT = "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 v_TexCoord; uniform samplerExternalOES u_Texture; void main() { gl_FragColor = texture2D(u_Texture, v_TexCoord); }"
    }
}
