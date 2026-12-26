package com.handytools.app.tools.studio

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** "Neon edges": the outlines in the picture glow, drifting between pink and blue (the iPhone's light of the same name). */
@androidx.annotation.OptIn(UnstableApi::class)
class NeonEdges(private val amount: Float) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(amount, useHdr)

    private class Program(private val amount: Float, useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val program: GlProgram = try {
            GlProgram(VERTEX, FRAGMENT).apply { setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE) }
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        private var w = 1; private var h = 1
        override fun configure(inputWidth: Int, inputHeight: Int): Size { w = inputWidth; h = inputHeight; return Size(w, h) }
        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.use()
                program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                program.setFloatsUniform("uSize", floatArrayOf(w.toFloat(), h.toFloat()))
                program.setFloatUniform("uTime", (presentationTimeUs / 1e6).toFloat())
                program.setFloatUniform("uAmount", amount)
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
        }
        override fun release() { super.release(); try { program.delete() } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) } }
    }

    private companion object {
        const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""
        const val FRAGMENT = """
precision highp float;
uniform sampler2D uTexSampler;
uniform vec2 uSize;
uniform float uTime;
uniform float uAmount;
varying vec2 vTexSamplingCoord;
float lum(vec2 p) { return dot(texture2D(uTexSampler, clamp(p, 0.0, 1.0)).rgb, vec3(0.2126, 0.7152, 0.0722)); }
float edge(vec2 p, vec2 s) {
  float gx = lum(p + vec2(s.x, 0.0)) - lum(p - vec2(s.x, 0.0));
  float gy = lum(p + vec2(0.0, s.y)) - lum(p - vec2(0.0, s.y));
  return sqrt(gx * gx + gy * gy);
}
void main() {
  vec2 p = vTexSamplingCoord;
  vec2 s = vec2(min(uSize.x, uSize.y) * 0.0022) / uSize;
  float e = edge(p, s) * 0.5;
  for (int i = 0; i < 8; i++) {
    float a = float(i) * 0.7854;
    e += edge(p + vec2(cos(a), sin(a)) * s * 2.0, s) * 0.0625;
  }
  float hue = 0.5 + 0.5 * sin(uTime * 1.6);
  vec3 neon = vec3(mix(0.95, 0.1, hue), mix(0.15, 0.95, hue), 1.0);
  vec4 c = texture2D(uTexSampler, p);
  gl_FragColor = vec4(min(c.rgb + neon * min(e * 4.0, 1.0) * 1.6 * uAmount, 1.0), c.a);
}
"""
    }
}
