package com.handytools.app.tools.animate

import android.graphics.Bitmap
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*

/**
 * A small real-time 3D renderer on OpenGL ES 3 (the Android side of Animate's 3D styles; the iPhone uses SceneKit).
 * A frame is: a gradient backdrop, the scene mirrored in a glossy floor, the floor, the scene itself — lit by a warm
 * key spot that casts soft shadows (a 2048² shadow map, 25-tap filtered), a cool rim light and a sky/ground ambient —
 * then filmic tone mapping and a vignette, all into a 4× multisampled buffer. Must be used on the thread whose EGL
 * context is current.
 */
class GlStage(val width: Int, val height: Int) {

    class Mesh(val data: FloatBuffer, val count: Int)   // interleaved position(3) normal(3) uv(2), triangles

    class Mat(
        var tex: Int = 0,
        var color: FloatArray = floatArrayOf(1f, 1f, 1f, 1f),
        var rough: Float = 0.5f,
        var uv: FloatArray = floatArrayOf(1f, 1f, 0f, 0f),   // scale x, y, offset x, y
        var castsShadow: Boolean = true,
        /** Shown as it is, unlit (a photo layer, a light streak). */
        var unlit: Boolean = false,
        /** Seen from its front only (a page: its photo mustn't show through the paper from behind). */
        var oneSided: Boolean = false,
    )

    class Item(val mesh: Mesh, val mat: Mat, val model: FloatArray)

    // Scene description, set per frame by the stage.
    val items = ArrayList<Item>()
    val view = FloatArray(16); val proj = FloatArray(16)
    val camPos = floatArrayOf(0f, 1f, 4f)
    var fovDeg = 34f
    var keyPos = floatArrayOf(-2.5f, 4.5f, 3.2f); var keyAt = floatArrayOf(0f, 0.6f, 0f)
    var keyColor = floatArrayOf(1f, 0.96f, 0.9f); var keyPower = 3.2f
    var rimPos = floatArrayOf(3f, 2f, -2.5f); var rimColor = floatArrayOf(0.55f, 0.7f, 1f); var rimPower = 0.9f
    var skyTop = floatArrayOf(0.55f, 0.56f, 0.6f); var skyBottom = floatArrayOf(0.08f, 0.08f, 0.09f)
    var bgTop = floatArrayOf(0.10f, 0.11f, 0.16f); var bgBottom = floatArrayOf(0.02f, 0.02f, 0.02f)
    var floorMat: Mat? = null          // a glossy floor at y = 0 with reflections
    var floorReflect = 0.22f
    var exposure = 1f
    var vignette = 0.35f

    private val lit = Program(LIT_VS, LIT_FS)
    private val depth = Program(DEPTH_VS, DEPTH_FS)
    private val screen = Program(SCREEN_VS, SCREEN_FS)
    private val shadowSize = 2048
    private var shadowTex = 0; private var shadowFbo = 0
    private var msFbo = 0; private var msColor = 0; private var msDepth = 0; var samples = 4
    private val lightVP = FloatArray(16)
    private val floorMesh = plane(80f, 80f)
    private val quad: FloatBuffer = floats(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))

    init {
        // Shadow map: a depth texture compared in the shader (hardware PCF where available).
        val t = IntArray(1); glGenTextures(1, t, 0); shadowTex = t[0]
        glBindTexture(GL_TEXTURE_2D, shadowTex)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, shadowSize, shadowSize, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, null)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL)
        val f = IntArray(1); glGenFramebuffers(1, f, 0); shadowFbo = f[0]
        glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, shadowTex, 0)
        glDrawBuffers(1, intArrayOf(GL_NONE), 0)
        // The multisampled frame; falls back to no multisampling if the GPU refuses it.
        for (s in intArrayOf(4, 0)) {
            samples = s
            if (makeMsaa(s)) break
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
    }

    private fun makeMsaa(s: Int): Boolean {
        val f = IntArray(1); glGenFramebuffers(1, f, 0); msFbo = f[0]
        val r = IntArray(2); glGenRenderbuffers(2, r, 0); msColor = r[0]; msDepth = r[1]
        glBindRenderbuffer(GL_RENDERBUFFER, msColor)
        glRenderbufferStorageMultisample(GL_RENDERBUFFER, s, GL_RGBA8, width, height)
        glBindRenderbuffer(GL_RENDERBUFFER, msDepth)
        glRenderbufferStorageMultisample(GL_RENDERBUFFER, s, GL_DEPTH_COMPONENT24, width, height)
        glBindFramebuffer(GL_FRAMEBUFFER, msFbo)
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, msColor)
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, msDepth)
        val ok = glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE && glGetError() == GL_NO_ERROR
        if (!ok) { glDeleteFramebuffers(1, intArrayOf(msFbo), 0); glDeleteRenderbuffers(2, r, 0) }
        return ok
    }

    // MARK: camera

    fun lookAt(eye: FloatArray, at: FloatArray) {
        eye.copyInto(camPos)
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], at[0], at[1], at[2], 0f, 1f, 0f)
        Matrix.perspectiveM(proj, 0, fovDeg, width.toFloat() / height, 0.05f, 60f)
    }

    // MARK: drawing

    /** Draws the frame into the bound default framebuffer (the encoder's surface or a pbuffer). */
    fun render() {
        val vp = FloatArray(16); Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        // 1. Shadow map from the key light.
        val lv = FloatArray(16); val lp = FloatArray(16)
        Matrix.setLookAtM(lv, 0, keyPos[0], keyPos[1], keyPos[2], keyAt[0], keyAt[1], keyAt[2], 0f, 1f, 0f)
        Matrix.perspectiveM(lp, 0, 62f, 1f, 0.3f, 25f)
        Matrix.multiplyMM(lightVP, 0, lp, 0, lv, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo)
        glViewport(0, 0, shadowSize, shadowSize)
        glEnable(GL_DEPTH_TEST); glDepthMask(true); glClear(GL_DEPTH_BUFFER_BIT)
        glDisable(GL_CULL_FACE); glEnable(GL_POLYGON_OFFSET_FILL); glPolygonOffset(2f, 4f)
        depth.use()
        for (it in items) if (it.mat.castsShadow) {
            val m = FloatArray(16); Matrix.multiplyMM(m, 0, lightVP, 0, it.model, 0)
            glUniformMatrix4fv(depth.u("uMVP"), 1, false, m, 0)
            bindMesh(depth, it.mesh); glDrawArrays(GL_TRIANGLES, 0, it.mesh.count)
        }
        glDisable(GL_POLYGON_OFFSET_FILL)

        // 2. The frame.
        glBindFramebuffer(GL_FRAMEBUFFER, if (samples > 0) msFbo else 0)
        glViewport(0, 0, width, height)
        glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        drawScreen(0, bgTop, bgBottom, 0f)                                     // backdrop
        lit.use()
        glUniformMatrix4fv(lit.u("uVP"), 1, false, vp, 0)
        glUniformMatrix4fv(lit.u("uLightVP"), 1, false, lightVP, 0)
        glUniform3fv(lit.u("uCam"), 1, camPos, 0)
        glUniform3fv(lit.u("uKeyCol"), 1, floatArrayOf(keyColor[0] * keyPower, keyColor[1] * keyPower, keyColor[2] * keyPower), 0)
        glUniform3fv(lit.u("uRimCol"), 1, floatArrayOf(rimColor[0] * rimPower, rimColor[1] * rimPower, rimColor[2] * rimPower), 0)
        glUniform3fv(lit.u("uSkyTop"), 1, skyTop, 0); glUniform3fv(lit.u("uSkyBot"), 1, skyBottom, 0)
        glUniform1f(lit.u("uExposure"), exposure)
        glUniform1f(lit.u("uTexel"), 1f / shadowSize)
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, shadowTex); glUniform1i(lit.u("uShadow"), 1)
        glUniform1i(lit.u("uTex"), 0)
        glEnable(GL_DEPTH_TEST)
        floorMat?.let { fm ->
            // Reflections: the scene mirrored under the floor (its lights mirrored too, no shadows), then the floor
            // drawn over it, mostly opaque, so the mirror image shows through faintly and fades with distance.
            setLights(mirror = true)
            val flip = FloatArray(16); Matrix.setIdentityM(flip, 0); Matrix.scaleM(flip, 0, 1f, -1f, 1f)
            glUniform1f(lit.u("uUseShadow"), 0f)
            glFrontFace(GL_CW)
            for (it in items) { val m = FloatArray(16); Matrix.multiplyMM(m, 0, flip, 0, it.model, 0); drawItem(it.mesh, it.mat, m, 1f, 0f) }
            glFrontFace(GL_CCW)
            setLights(mirror = false)
            glUniform1f(lit.u("uUseShadow"), 1f)
            glClear(GL_DEPTH_BUFFER_BIT)
            glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            val id = FloatArray(16); Matrix.setIdentityM(id, 0)
            drawItem(floorMesh, fm, id, 1f - floorReflect, 1f)
            glDisable(GL_BLEND)
        } ?: run { setLights(mirror = false); glUniform1f(lit.u("uUseShadow"), 1f) }
        glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        for (it in items) drawItem(it.mesh, it.mat, it.model, 1f, 0f)
        glDisable(GL_BLEND)
        // 3. Vignette (multiplies the frame darker toward the corners).
        glDisable(GL_DEPTH_TEST)
        glEnable(GL_BLEND); glBlendFunc(GL_ZERO, GL_SRC_COLOR)
        drawScreen(1, bgTop, bgBottom, vignette)
        glDisable(GL_BLEND)
        if (samples > 0) {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, msFbo); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0)
            glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST)
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
        }
    }

    private fun setLights(mirror: Boolean) {
        val s = if (mirror) -1f else 1f
        glUniform3fv(lit.u("uKeyPos"), 1, floatArrayOf(keyPos[0], s * keyPos[1], keyPos[2]), 0)
        val d = floatArrayOf(keyAt[0] - keyPos[0], s * (keyAt[1] - keyPos[1]), keyAt[2] - keyPos[2])
        glUniform3fv(lit.u("uKeyDir"), 1, d, 0)
        glUniform3fv(lit.u("uRimPos"), 1, floatArrayOf(rimPos[0], s * rimPos[1], rimPos[2]), 0)
    }

    private fun drawItem(mesh: Mesh, mat: Mat, model: FloatArray, alpha: Float, floor: Float) {
        glUniformMatrix4fv(lit.u("uModel"), 1, false, model, 0)
        glUniform4fv(lit.u("uColor"), 1, mat.color, 0)
        glUniform4fv(lit.u("uUVT"), 1, mat.uv, 0)
        glUniform1f(lit.u("uRough"), mat.rough)
        glUniform1f(lit.u("uAlpha"), alpha)
        glUniform1f(lit.u("uFloor"), floor)
        glUniform1f(lit.u("uUseTex"), if (mat.tex != 0) 1f else 0f)
        glUniform1f(lit.u("uUnlit"), if (mat.unlit) 1f else 0f)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, mat.tex)
        bindMesh(lit, mesh)
        val photoLayer = mat.unlit && mat.tex != 0
        if (photoLayer) glDisable(GL_DEPTH_TEST)          // photo layers stack in the order they're given
        if (mat.oneSided) { glEnable(GL_CULL_FACE); glCullFace(GL_BACK) }
        glDrawArrays(GL_TRIANGLES, 0, mesh.count)
        if (mat.oneSided) glDisable(GL_CULL_FACE)
        if (photoLayer) glEnable(GL_DEPTH_TEST)
    }

    private fun drawScreen(mode: Int, top: FloatArray, bottom: FloatArray, amount: Float) {
        screen.use()
        glUniform1i(screen.u("uMode"), mode)
        glUniform3fv(screen.u("uTop"), 1, top, 0); glUniform3fv(screen.u("uBot"), 1, bottom, 0)
        glUniform1f(screen.u("uAmount"), amount)
        glUniform1f(screen.u("uAspect"), width.toFloat() / height)
        quad.position(0)
        glDisableVertexAttribArray(1); glDisableVertexAttribArray(2)
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, quad)
        glDisable(GL_DEPTH_TEST)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glEnable(GL_DEPTH_TEST)
    }

    private fun bindMesh(p: Program, m: Mesh) {
        val b = m.data
        b.position(0); glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 32, b)
        if (p === lit) {
            b.position(3); glEnableVertexAttribArray(1); glVertexAttribPointer(1, 3, GL_FLOAT, false, 32, b)
            b.position(6); glEnableVertexAttribArray(2); glVertexAttribPointer(2, 2, GL_FLOAT, false, 32, b)
        } else { glDisableVertexAttribArray(1); glDisableVertexAttribArray(2) }
        b.position(0)
    }

    // MARK: textures

    private val textures = HashMap<String, Int>()
    fun texture(key: String, repeat: Boolean = false, make: () -> Bitmap): Int {
        textures[key]?.let { return it }
        val bmp = make()
        val t = IntArray(1); glGenTextures(1, t, 0)
        glBindTexture(GL_TEXTURE_2D, t[0])
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
        glGenerateMipmap(GL_TEXTURE_2D)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        val wrap = if (repeat) GL_REPEAT else GL_CLAMP_TO_EDGE
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap)
        bmp.recycle()
        if (textures.size > 40) { glDeleteTextures(textures.size, textures.values.toIntArray(), 0); textures.clear() }
        textures[key] = t[0]
        return t[0]
    }

    fun release() {
        if (textures.isNotEmpty()) glDeleteTextures(textures.size, textures.values.toIntArray(), 0)
        textures.clear()
        glDeleteTextures(1, intArrayOf(shadowTex), 0)
        glDeleteFramebuffers(2, intArrayOf(shadowFbo, msFbo), 0)
        glDeleteRenderbuffers(2, intArrayOf(msColor, msDepth), 0)
        lit.release(); depth.release(); screen.release()
    }

    // MARK: meshes

    companion object {
        fun floats(a: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

        fun mesh(v: FloatArray) = Mesh(floats(v), v.size / 8)

        /** Reads the finished frame (from the default framebuffer) as a bitmap, top row first. */
        fun read(width: Int, height: Int): Bitmap {
            val buf = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, buf)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buf)
            val m = android.graphics.Matrix().apply { preScale(1f, -1f) }
            return Bitmap.createBitmap(bmp, 0, 0, width, height, m, false).also { if (it !== bmp) bmp.recycle() }
        }

        /** A flat rectangle on the floor plane (y = 0, facing up), centred. */
        fun plane(w: Float, d: Float): Mesh {
            val x = w / 2; val z = d / 2
            return mesh(floatArrayOf(
                -x, 0f, z, 0f, 1f, 0f, 0f, 1f,   x, 0f, z, 0f, 1f, 0f, 1f, 1f,   x, 0f, -z, 0f, 1f, 0f, 1f, 0f,
                -x, 0f, z, 0f, 1f, 0f, 0f, 1f,   x, 0f, -z, 0f, 1f, 0f, 1f, 0f, -x, 0f, -z, 0f, 1f, 0f, 0f, 0f))
        }

        /** One face of a w×h×d box centred on the origin: 0 front(+z) 1 right(+x) 2 back(−z) 3 left(−x) 4 top 5 bottom,
         *  with each face's picture upright as seen from outside (SceneKit's order and orientation). */
        fun boxFace(face: Int, w: Float, h: Float, d: Float): Mesh {
            val x = w / 2; val y = h / 2; val z = d / 2
            // corners: bottom-left, bottom-right, top-right, top-left (as seen from outside), and the normal
            val c: Array<FloatArray>; val n: FloatArray
            when (face) {
                0 -> { c = arrayOf(f(-x, -y, z), f(x, -y, z), f(x, y, z), f(-x, y, z)); n = f(0f, 0f, 1f) }
                1 -> { c = arrayOf(f(x, -y, z), f(x, -y, -z), f(x, y, -z), f(x, y, z)); n = f(1f, 0f, 0f) }
                2 -> { c = arrayOf(f(x, -y, -z), f(-x, -y, -z), f(-x, y, -z), f(x, y, -z)); n = f(0f, 0f, -1f) }
                3 -> { c = arrayOf(f(-x, -y, -z), f(-x, -y, z), f(-x, y, z), f(-x, y, -z)); n = f(-1f, 0f, 0f) }
                4 -> { c = arrayOf(f(-x, y, z), f(x, y, z), f(x, y, -z), f(-x, y, -z)); n = f(0f, 1f, 0f) }
                else -> { c = arrayOf(f(-x, -y, -z), f(x, -y, -z), f(x, -y, z), f(-x, -y, z)); n = f(0f, -1f, 0f) }
            }
            val uv = arrayOf(f(0f, 1f), f(1f, 1f), f(1f, 0f), f(0f, 0f))
            val out = FloatArray(48); var o = 0
            for (i in intArrayOf(0, 1, 2, 0, 2, 3)) { c[i].copyInto(out, o); n.copyInto(out, o + 3); uv[i].copyInto(out, o + 6); o += 8 }
            return mesh(out)
        }

        private fun f(vararg v: Float) = v

        // Shaders

        private const val LIT_VS = """#version 300 es
layout(location=0) in vec3 aPos; layout(location=1) in vec3 aNrm; layout(location=2) in vec2 aUV;
uniform mat4 uModel; uniform mat4 uVP; uniform mat4 uLightVP; uniform vec4 uUVT;
out vec3 vW; out vec3 vN; out vec2 vUV; out vec4 vL;
void main(){ vec4 w = uModel * vec4(aPos, 1.0); vW = w.xyz; vN = mat3(uModel) * aNrm;
  vUV = aUV * uUVT.xy + uUVT.zw; vL = uLightVP * w; gl_Position = uVP * w; }"""

        private const val LIT_FS = """#version 300 es
precision highp float; precision highp sampler2DShadow;
in vec3 vW; in vec3 vN; in vec2 vUV; in vec4 vL;
uniform sampler2D uTex; uniform float uUseTex; uniform vec4 uColor; uniform float uRough; uniform float uAlpha;
uniform sampler2DShadow uShadow; uniform float uTexel; uniform float uUseShadow; uniform float uFloor;
uniform vec3 uKeyPos; uniform vec3 uKeyDir; uniform vec3 uKeyCol; uniform vec3 uRimPos; uniform vec3 uRimCol;
uniform vec3 uSkyTop; uniform vec3 uSkyBot; uniform vec3 uCam; uniform float uExposure; uniform float uUnlit;
out vec4 o;
vec3 lin(vec3 c){ return pow(c, vec3(2.2)); }
vec3 aces(vec3 x){ return clamp((x*(2.51*x+0.03))/(x*(2.43*x+0.59)+0.14), 0.0, 1.0); }
void main(){
  vec4 tex = uUseTex > 0.5 ? texture(uTex, vUV) : vec4(1.0);
  if (uUnlit > 0.5) { if (tex.a < 0.02) discard; o = vec4(min(vec3(1.0), tex.rgb * uColor.rgb * uExposure), tex.a * uColor.a * uAlpha); return; }
  vec3 base = lin(tex.rgb) * lin(uColor.rgb);
  vec3 N = normalize(vN); if (!gl_FrontFacing) N = -N;
  vec3 V = normalize(uCam - vW);
  vec3 Lv = uKeyPos - vW; vec3 L = normalize(Lv);
  float cone = smoothstep(0.80, 0.97, dot(-L, normalize(uKeyDir)));
  float sh = 1.0;
  if (uUseShadow > 0.5) {
    vec3 p = vL.xyz / vL.w * 0.5 + 0.5;
    if (p.x > 0.0 && p.x < 1.0 && p.y > 0.0 && p.y < 1.0 && p.z < 1.0) {
      sh = 0.0;
      for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++)
        sh += texture(uShadow, vec3(p.xy + vec2(float(x), float(y)) * uTexel * 1.6, p.z - 0.0008));
      sh = mix(0.32, 1.0, sh / 25.0);
    }
  }
  float ndl = max(dot(N, L), 0.0);
  vec3 H = normalize(L + V);
  float gloss = mix(180.0, 6.0, uRough);
  float spec = pow(max(dot(N, H), 0.0), gloss) * (gloss + 8.0) / 25.0 * (1.0 - uRough) * 0.6;
  float fres = pow(1.0 - max(dot(N, V), 0.0), 5.0);
  vec3 key = uKeyCol * cone * sh * ndl * (base + vec3(spec) * (0.04 + 0.96 * fres) * 6.0);
  vec3 R = normalize(uRimPos - vW);
  vec3 rim = uRimCol * max(dot(N, R), 0.0) * (base * 0.6 + vec3(0.25 * pow(1.0 - max(dot(N, V), 0.0), 2.0)));
  float hemi = N.y * 0.5 + 0.5;
  vec3 amb = mix(uSkyBot, uSkyTop, hemi) * base * mix(0.55, 1.0, sh);
  vec3 env = mix(uSkyBot, uSkyTop, reflect(-V, N).y * 0.5 + 0.5) * fres * (1.0 - uRough) * 0.5;
  vec3 c = (key + rim + amb + env) * uExposure;
  float a = uAlpha * tex.a;
  if (uFloor > 0.5) { float r = length(vW.xz - uCam.xz * 0.0); a = mix(uAlpha, 1.0, smoothstep(0.6, 3.5, r)); }
  o = vec4(pow(aces(c), vec3(1.0 / 2.2)), a);
}"""

        private const val DEPTH_VS = """#version 300 es
layout(location=0) in vec3 aPos; uniform mat4 uMVP;
void main(){ gl_Position = uMVP * vec4(aPos, 1.0); }"""

        private const val DEPTH_FS = """#version 300 es
precision mediump float; void main(){}"""

        private const val SCREEN_VS = """#version 300 es
layout(location=0) in vec2 aPos; out vec2 vP;
void main(){ vP = aPos * 0.5 + 0.5; gl_Position = vec4(aPos, 0.999, 1.0); }"""

        private const val SCREEN_FS = """#version 300 es
precision highp float; in vec2 vP; uniform int uMode; uniform vec3 uTop; uniform vec3 uBot; uniform float uAmount; uniform float uAspect;
out vec4 o;
void main(){
  if (uMode == 0) { o = vec4(mix(uBot, uTop, smoothstep(0.0, 1.0, vP.y)), 1.0); return; }
  vec2 d = (vP - 0.5) * vec2(uAspect, 1.0);
  float v = 1.0 - uAmount * smoothstep(0.35, 1.05, length(d) * 1.25);
  o = vec4(vec3(v), 1.0);
}"""
    }

    class Program(vs: String, fs: String) {
        val id: Int = glCreateProgram()
        private val cache = HashMap<String, Int>()
        init {
            fun sh(type: Int, src: String): Int {
                val s = glCreateShader(type); glShaderSource(s, src); glCompileShader(s)
                val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
                if (ok[0] == 0) throw IllegalStateException("shader: " + glGetShaderInfoLog(s))
                return s
            }
            val a = sh(GL_VERTEX_SHADER, vs); val b = sh(GL_FRAGMENT_SHADER, fs)
            glAttachShader(id, a); glAttachShader(id, b); glLinkProgram(id)
            val ok = IntArray(1); glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) throw IllegalStateException("link: " + glGetProgramInfoLog(id))
            glDeleteShader(a); glDeleteShader(b)
        }
        fun use() = glUseProgram(id)
        fun u(name: String) = cache.getOrPut(name) { glGetUniformLocation(id, name) }
        fun release() = glDeleteProgram(id)
    }
}

/** Small matrix helpers for building models: translate · rotateY · rotateX · rotateZ · scale. */
object M {
    fun model(tx: Float, ty: Float, tz: Float, rx: Float = 0f, ry: Float = 0f, rz: Float = 0f, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f): FloatArray {
        val m = FloatArray(16); Matrix.setIdentityM(m, 0)
        Matrix.translateM(m, 0, tx, ty, tz)
        if (ry != 0f) Matrix.rotateM(m, 0, Math.toDegrees(ry.toDouble()).toFloat(), 0f, 1f, 0f)
        if (rx != 0f) Matrix.rotateM(m, 0, Math.toDegrees(rx.toDouble()).toFloat(), 1f, 0f, 0f)
        if (rz != 0f) Matrix.rotateM(m, 0, Math.toDegrees(rz.toDouble()).toFloat(), 0f, 0f, 1f)
        if (sx != 1f || sy != 1f || sz != 1f) Matrix.scaleM(m, 0, sx, sy, sz)
        return m
    }
    fun mul(a: FloatArray, b: FloatArray) = FloatArray(16).also { Matrix.multiplyMM(it, 0, a, 0, b, 0) }
}
