package com.handytools.app.tools.animate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.opengl.GLES30.*
import android.opengl.GLUtils
import com.handytools.app.tools.animate.AnimatePlan.Framing
import com.handytools.app.tools.animate.AnimatePlan.Phase
import com.handytools.app.tools.animate.AnimatePlan.Style
import kotlin.math.*

/**
 * Animate's moving-picture styles on Android, drawn on the GPU: each photo is a texture with its own slow camera move,
 * and every transition (ripple, swirl, shatter, page curl, scanner bar…) is a shader between the photo leaving and
 * the one arriving. The 3D styles are drawn by [Stage3D] instead.
 */
class Fx2D(private val style: Style, private val photos: List<Bitmap>, private val w: Int, private val h: Int, private val framing: Framing) {
    private val prog = GlStage.Program(VS, FS)
    private val quad = GlStage.floats(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val tex = HashMap<Int, Int>()

    private fun texture(j: Int): Int = tex.getOrPut(j) {
        if (tex.size > 6) { glDeleteTextures(tex.size, tex.values.toIntArray(), 0); tex.clear() }
        val bmp = frameBitmap(photos[j])
        val t = IntArray(1); glGenTextures(1, t, 0)
        glBindTexture(GL_TEXTURE_2D, t[0]); GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0); glGenerateMipmap(GL_TEXTURE_2D)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_MIRRORED_REPEAT); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_MIRRORED_REPEAT)
        bmp.recycle()
        t[0]
    }

    /** The photo at the video's shape (a little larger, so the camera move never shows an edge). "Show whole photo"
     *  puts it whole over a blurred, darker copy of itself. */
    private fun frameBitmap(src: Bitmap): Bitmap {
        val s = min(1f, 1400f / max(w, h))
        val bw = max(2, (w * s).toInt()); val bh = max(2, (h * s).toInt())
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun cover(r: RectF) { val k = max(r.width() / src.width, r.height() / src.height); val dw = src.width * k; val dh = src.height * k
            c.drawBitmap(src, null, RectF(r.centerX() - dw / 2, r.centerY() - dh / 2, r.centerX() + dw / 2, r.centerY() + dh / 2), p) }
        if (framing == Framing.FILL) cover(RectF(0f, 0f, bw.toFloat(), bh.toFloat()))
        else {
            val small = Bitmap.createScaledBitmap(src, max(2, src.width / 24), max(2, src.height / 24), true)
            val k = max(bw.toFloat() / small.width, bh.toFloat() / small.height)
            c.drawBitmap(small, null, RectF(bw / 2f - small.width * k / 2, bh / 2f - small.height * k / 2, bw / 2f + small.width * k / 2, bh / 2f + small.height * k / 2), p)
            c.drawColor(0x66000000)
            val f = min(bw.toFloat() / src.width, bh.toFloat() / src.height) * 0.94f
            c.drawBitmap(src, null, RectF(bw / 2f - src.width * f / 2, bh / 2f - src.height * f / 2, bw / 2f + src.width * f / 2, bh / 2f + src.height * f / 2), p)
            small.recycle()
        }
        return out
    }

    /** The slow camera move on photo j at `life` (0 → 1 over its time on screen): zoom and drift. */
    private fun move(j: Int, life: Double): FloatArray {
        val amount = if (style == Style.KEN_BURNS) 0.14 else 0.045
        val zoomIn = j % 2 == 0
        val z = 1.04 + amount * (if (zoomIn) life else 1 - life)
        val ang = j * 2.399
        val pan = (if (style == Style.KEN_BURNS) 0.035 else 0.01) * (life - 0.5)
        return floatArrayOf(z.toFloat(), (cos(ang) * pan).toFloat(), (sin(ang) * pan).toFloat(), 0f)
    }

    fun draw(frame: Int, tl: AnimatePlan.Timeline, fadeIn: Boolean) {
        val t = frame.toDouble() / tl.fps
        val seg = tl.hold + tl.trans
        var a: Int; var b: Int; var p: Double
        if (style == Style.BOOMERANG) {
            a = AnimatePlan.boomerangIndex(frame, photos.size, tl); b = a; p = 0.0
        } else when (val ph = AnimatePlan.phase(frame, tl)) {
            is Phase.Hold -> { a = ph.k; b = ph.k; p = 0.0 }
            is Phase.Move -> { a = ph.k; b = min(photos.size - 1, ph.k + 1); p = ph.v }
        }
        val lifeA = ((t - a * seg) / (seg + tl.trans)).coerceIn(0.0, 1.0)
        val lifeB = ((t - b * seg + tl.trans) / (seg + tl.trans)).coerceIn(0.0, 1.0)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, w, h); glDisable(GL_DEPTH_TEST); glDisable(GL_BLEND)
        prog.use()
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, texture(a)); glUniform1i(prog.u("uA"), 0)
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, texture(b)); glUniform1i(prog.u("uB"), 1)
        glUniform4fv(prog.u("uKA"), 1, move(a, lifeA), 0)
        glUniform4fv(prog.u("uKB"), 1, move(b, lifeB), 0)
        val eased = if (style in setOf(Style.SLIDE, Style.CROSSFADE, Style.KEN_BURNS, Style.PAGE_TURN, Style.FOLD, Style.IRIS, Style.HEART, Style.FILM_STRIP)) AnimatePlan.ease(p) else p
        glUniform1f(prog.u("uP"), eased.toFloat())
        glUniform1f(prog.u("uT"), t.toFloat())
        glUniform1f(prog.u("uAspect"), w.toFloat() / h)
        glUniform1i(prog.u("uStyle"), code(style))
        glUniform1f(prog.u("uFade"), if (fadeIn) min(1.0, t / 0.5).toFloat() else 1f)
        quad.position(0); glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, quad)
        glDisableVertexAttribArray(1); glDisableVertexAttribArray(2)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    fun release() {
        if (tex.isNotEmpty()) glDeleteTextures(tex.size, tex.values.toIntArray(), 0)
        tex.clear(); prog.release()
    }

    companion object {
        fun code(s: Style) = when (s) {
            Style.CROSSFADE, Style.KEN_BURNS -> 0; Style.SLIDE -> 1; Style.ZOOM_PULSE -> 2; Style.WHOOSH -> 3
            Style.LIGHT_LEAK -> 4; Style.RIPPLE -> 5; Style.SWIRL -> 6; Style.PIXELATE -> 7; Style.GLITCH -> 8
            Style.IRIS -> 9; Style.HEART -> 10; Style.BLINDS -> 11; Style.SHATTER -> 12; Style.DUST -> 13
            Style.COPY_MACHINE -> 14; Style.FOLD -> 15; Style.PAGE_TURN -> 16; Style.FILM_STRIP -> 17
            else -> 0
        }

        private const val VS = """#version 300 es
layout(location=0) in vec2 aPos; out vec2 vP;
void main(){ vP = aPos * 0.5 + 0.5; gl_Position = vec4(aPos, 0.0, 1.0); }"""

        private const val FS = """#version 300 es
precision highp float;
in vec2 vP; out vec4 o;
uniform sampler2D uA; uniform sampler2D uB; uniform vec4 uKA; uniform vec4 uKB;
uniform float uP; uniform float uT; uniform float uAspect; uniform int uStyle; uniform float uFade;
const float PI = 3.14159265;
vec2 cam(vec2 uv, vec4 k){ vec2 q = (uv - 0.5) / k.x + 0.5 + k.yz; return vec2(q.x, 1.0 - q.y); }
vec4 A(vec2 uv){ return texture(uA, cam(uv, uKA)); }
vec4 B(vec2 uv){ return texture(uB, cam(uv, uKB)); }
float hash(vec2 p){ return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p){ vec2 i = floor(p), f = fract(p); f = f*f*(3.0-2.0*f);
  return mix(mix(hash(i), hash(i+vec2(1,0)), f.x), mix(hash(i+vec2(0,1)), hash(i+vec2(1,1)), f.x), f.y); }
vec2 rot(vec2 v, float a){ float c = cos(a), s = sin(a); return vec2(c*v.x - s*v.y, s*v.x + c*v.y); }
void main(){
  vec2 uv = vP; float p = uP; vec4 c;
  vec2 asp = vec2(uAspect, 1.0);
  if (uStyle == 0) { c = mix(A(uv), B(uv), p); }
  else if (uStyle == 1) {                       // slide: the next photo pushes this one off, a shadow on the seam
    float e = p; if (uv.x < 1.0 - e) { c = A(uv + vec2(e, 0.0)); c.rgb *= 1.0 - 0.35 * smoothstep(0.92, 1.0, (uv.x + e)) * step(0.001, e); }
    else c = B(uv - vec2(1.0 - e, 0.0));
  }
  else if (uStyle == 2) {                       // beat zoom: punch in, white flash, the next lands zoomed and settles
    if (p < 0.5) c = A((uv - 0.5) / (1.0 + p * 0.8) + 0.5); else c = B((uv - 0.5) / (1.0 + (1.0 - p) * 0.6) + 0.5);
    c.rgb += vec3(pow(1.0 - abs(p - 0.5) * 2.0, 3.0)) * 0.9;
  }
  else if (uStyle == 3) {                       // whoosh: zoom blur through the middle
    float s = sin(PI * p) * 0.22; vec2 d = uv - 0.5; vec4 acc = vec4(0.0);
    for (int i = 0; i < 14; i++) { float f = 1.0 - s * float(i) / 13.0; vec2 q = d * f + 0.5;
      acc += p < 0.5 ? A((q - 0.5) / (1.0 + p * 1.2) + 0.5) : B((q - 0.5) * (1.0 + (1.0 - p) * 1.2) + 0.5); }
    c = acc / 14.0;
  }
  else if (uStyle == 4) {                       // light leak: warm film light burns across, the photos swap under it
    c = mix(A(uv), B(uv), smoothstep(0.38, 0.62, p));
    float i = sin(PI * p);
    vec2 c1 = vec2(-0.2 + 1.4 * p, 0.7), c2 = vec2(1.2 - 1.2 * p, 0.25);
    vec3 leak = vec3(1.0, 0.55, 0.18) * exp(-dot((uv-c1)*asp, (uv-c1)*asp) * 3.0) + vec3(1.0, 0.25, 0.35) * exp(-dot((uv-c2)*asp, (uv-c2)*asp) * 4.0);
    c.rgb = 1.0 - (1.0 - c.rgb) * (1.0 - leak * i * 1.3);
  }
  else if (uStyle == 5) {                       // ripple: a ring spreads from the middle, the next photo inside it
    float d = length((uv - 0.5) * asp); float r = p * 1.25;
    float wave = sin((d - r) * 60.0) * 0.018 * exp(-abs(d - r) * 10.0) * (1.0 - p * 0.6);
    vec2 q = uv + normalize(uv - 0.5 + 1e-5) * wave;
    c = mix(B(q), A(q), smoothstep(r - 0.04, r + 0.04, d));
    c.rgb += vec3(0.25) * exp(-abs(d - r) * 40.0) * (1.0 - p);
  }
  else if (uStyle == 6) {                       // swirl
    vec2 d = (uv - 0.5) * asp; float r = length(d);
    float a = sin(PI * p) * 7.0 * pow(max(0.0, 1.0 - r / 0.9), 2.0);
    vec2 q = rot(d, a) / asp + 0.5;
    c = mix(A(q), B(q), smoothstep(0.35, 0.65, p));
  }
  else if (uStyle == 7) {                       // pixelate
    float s = max(1.0 / 600.0, 0.075 * sin(PI * p)); vec2 g = vec2(s / uAspect, s);
    vec2 q = (floor(uv / g) + 0.5) * g; c = p < 0.5 ? A(q) : B(q);
  }
  else if (uStyle == 8) {                       // glitch: torn slices, colour split, blocks of the next photo
    float k = sin(PI * p); float row = floor(uv.y * 24.0 + floor(uT * 30.0));
    float off = (hash(vec2(row, floor(uT * 20.0))) - 0.5) * 0.18 * k * step(0.55, hash(vec2(row, 3.0)));
    vec2 q = uv + vec2(off, 0.0);
    bool useB = p > 0.5 ^^ (hash(floor(uv * vec2(8.0, 14.0)) + floor(uT * 15.0)) < k * 0.35);
    vec2 sp = vec2(0.012 * k, 0.0);
    if (useB) c = vec4(B(q + sp).r, B(q).g, B(q - sp).b, 1.0); else c = vec4(A(q + sp).r, A(q).g, A(q - sp).b, 1.0);
  }
  else if (uStyle == 9) {                       // iris
    float d = length((uv - 0.5) * asp); float r = p * 1.2;
    c = mix(B(uv), A(uv), smoothstep(r - 0.006, r + 0.006, d));
    c.rgb *= 1.0 - 0.6 * exp(-abs(d - r - 0.01) * 120.0) * step(0.001, p) * step(p, 0.999);
  }
  else if (uStyle == 10) {                      // heart
    vec2 q = (uv - vec2(0.5, 0.45)) * asp / max(0.001, p * 1.9); q.y = -q.y;
    q.y -= sqrt(abs(q.x)) * 0.45;
    float inside = step(dot(q, q), 0.18);
    c = mix(A(uv), B(uv), inside);
  }
  else if (uStyle == 11) {                      // blinds: slats turn one after another
    float n = 9.0; float i = floor(uv.x * n); float f = fract(uv.x * n);
    float q = clamp(p * 1.6 - i / n * 0.6, 0.0, 1.0);
    float shade = 1.0 - 0.45 * sin(PI * q) * abs(f - 0.5) * 2.0;
    c = (f < q ? B(uv) : A(uv)); c.rgb *= shade;
  }
  else if (uStyle == 12) {                      // shatter: the photo breaks into pieces that spin and fall away
    vec2 grid = vec2(7.0, 11.0); c = B(uv); c.rgb *= 0.75 + 0.25 * p;
    for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 4; dy++) {
      vec2 cell = floor(uv * grid) + vec2(float(dx), float(dy));
      if (cell.x < 0.0 || cell.y < 0.0 || cell.x >= grid.x || cell.y >= grid.y) continue;
      float r = hash(cell); float q = clamp(p * 1.7 - r * 0.7, 0.0, 1.0);
      vec2 ctr = (cell + 0.5) / grid;
      vec2 pos = ctr + vec2((r - 0.5) * 0.25 * q, -1.3 * q * q);
      float sc = 1.0 - 0.35 * q; float ang = (r - 0.5) * 5.0 * q;
      vec2 local = rot((uv - pos) * asp, -ang) / asp / sc + ctr;
      if (floor(local * grid) == cell) { vec4 a = A(local); float edge = min(min(fract(local.x * grid.x), 1.0 - fract(local.x * grid.x)), min(fract(local.y * grid.y), 1.0 - fract(local.y * grid.y)));
        a.rgb *= (1.0 - 0.4 * q) * (0.7 + 0.3 * smoothstep(0.0, 0.08, edge)); c = a; }
    }
  }
  else if (uStyle == 13) {                      // dust: crumbles away from the left, specks drifting up and off
    float n = noise(uv * vec2(60.0 * uAspect, 60.0)) * 0.5 + noise(uv * 9.0) * 0.5;
    float edge = p * 1.6 - 0.3 + (1.0 - uv.x) * 0.0;
    float m = uv.x * 0.6 + n * 0.4;
    float front = p * 1.4 - 0.2;
    vec4 b = B(uv);
    if (m > front) c = A(uv);
    else {
      vec2 drift = vec2(0.18, 0.10) * (front - m) * 2.0;
      vec4 a = A(uv - drift); float speck = step(0.78, noise((uv - drift) * 220.0)) * smoothstep(0.35, 0.0, front - m);
      c = mix(b, a, speck);
    }
  }
  else if (uStyle == 14) {                      // scanner: a bright bar sweeps down, the next photo behind it
    float y = 1.0 - p * 1.1 + 0.05;
    c = uv.y > y ? B(uv) : A(uv);
    float g = exp(-pow((uv.y - y) * 40.0, 2.0)); float halo = exp(-abs(uv.y - y) * 9.0);
    c.rgb += vec3(0.75, 1.0, 0.85) * g * 1.4 * step(0.001, p) + vec3(0.25, 0.4, 0.3) * halo * sin(PI * p);
  }
  else if (uStyle == 15) {                      // fold: the photo folds away like a paper fan to the left
    float wdt = max(0.001, 1.0 - p); vec4 b = B(uv); b.rgb *= 0.55 + 0.45 * p;
    if (uv.x < wdt) { float x = uv.x / wdt; float i = floor(x * 4.0); float f = fract(x * 4.0);
      float tilt = p * (mod(i, 2.0) < 1.0 ? f : 1.0 - f);
      vec2 q = vec2(x, (uv.y - 0.5) / (1.0 - 0.18 * tilt) + 0.5);
      if (q.y < 0.0 || q.y > 1.0) c = b; else { c = A(q); c.rgb *= mod(i, 2.0) < 1.0 ? 1.0 - 0.45 * p * f : 0.75 + 0.25 * (1.0 - p) + 0.2 * p * f; }
    } else c = b;
  }
  else if (uStyle == 16) {                      // page turn: the page lifts from the right and folds over to the left
    float L = 1.0 - p * 1.15; float bend = 0.06 * sin(PI * p);
    float xl = L + bend * (uv.y - 0.5) * 2.0 * (uv.y - 0.5);
    if (uv.x > xl) { c = B(uv); c.rgb *= 1.0 - 0.5 * exp(-(uv.x - xl) * 18.0) * step(0.001, p); }
    else {
      float mx = 2.0 * xl - uv.x;               // the folded-back flap, mirrored over the fold line
      if (mx <= 1.0 && p > 0.0) { vec4 back = A(vec2(mx, uv.y)); c = vec4(mix(back.rgb, vec3(0.97, 0.96, 0.93), 0.82), 1.0);
        c.rgb *= 0.78 + 0.22 * smoothstep(0.0, 0.25, xl - uv.x); }
      else { c = A(uv); c.rgb *= 1.0 - 0.35 * exp(-(uv.x - (2.0 * xl - 1.0)) * 25.0) * step(0.001, p) * step(2.0 * xl - 1.0, uv.x); }
    }
  }
  else if (uStyle == 17) {                      // film strip: the strip rolls up a frame, sprocket holes and all
    float y = uv.y - p; float fi = floor(y); float fy = fract(y);
    c = vec4(0.06, 0.055, 0.05, 1.0);
    bool hole = (uv.x < 0.075 || uv.x > 0.925) && fract(y * 6.0) > 0.25 && fract(y * 6.0) < 0.65 && fract(uv.x / 0.075) > 0.3;
    if (hole) c = vec4(0.88, 0.86, 0.8, 1.0);
    if (uv.x > 0.1 && uv.x < 0.9 && fy > 0.05 && fy < 0.95) { vec2 q = vec2((uv.x - 0.1) / 0.8, (fy - 0.05) / 0.9);
      c = fi >= 0.0 ? A(q) : B(q); c.rgb = c.rgb * vec3(1.0, 0.96, 0.9); }
  }
  else c = A(uv);
  c.rgb *= uFade;
  o = vec4(c.rgb, 1.0);
}"""
    }
}
