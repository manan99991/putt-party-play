package com.handytools.app.tools.animate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The person's words on their photos (the iPhone's Animate.wordsImage): white, bold, a dark edge, low but above the apps' own
 * buttons, up to three lines. Drawn over each frame, after the style, inside the same GL context; they come and go with their photo.
 */
class WordsLayer(private val s: AnimatePlan.Settings, private val w: Int, private val h: Int, private val photos: Int) {
    private val tex = HashMap<Int, Int>()
    private var prog = 0
    private val quad = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(floatArrayOf(-1f, -1f, 0f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, 0f, 0f, 1f, 1f, 1f, 0f)); position(0) }

    fun draw(frame: Int, tl: AnimatePlan.Timeline) {
        val (p, a) = AnimatePlan.wordsAt(frame, tl, s, photos) ?: return
        if (a <= 0.0) return
        val t = tex.getOrPut(p) { upload(picture(s.words[p], w, h)) }
        if (prog == 0) prog = program()
        glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h)
        glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE)
        glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glUseProgram(prog)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, t)
        glUniform1i(glGetUniformLocation(prog, "uTex"), 0)
        glUniform1f(glGetUniformLocation(prog, "uAlpha"), a.toFloat())
        glBindBuffer(GL_ARRAY_BUFFER, 0); glBindVertexArray(0)
        quad.position(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 16, quad); glEnableVertexAttribArray(0)
        quad.position(2); glVertexAttribPointer(1, 2, GL_FLOAT, false, 16, quad); glEnableVertexAttribArray(1)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glDisableVertexAttribArray(0); glDisableVertexAttribArray(1)
        glDisable(GL_BLEND)
    }

    fun release() {
        if (tex.isNotEmpty()) glDeleteTextures(tex.size, tex.values.toIntArray(), 0)
        tex.clear(); if (prog != 0) glDeleteProgram(prog); prog = 0
    }

    private fun upload(b: Bitmap): Int {
        val id = IntArray(1); glGenTextures(1, id, 0); glBindTexture(GL_TEXTURE_2D, id[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, b, 0); b.recycle()
        return id[0]
    }

    private fun program(): Int {
        fun sh(type: Int, src: String) = glCreateShader(type).also { glShaderSource(it, src); glCompileShader(it) }
        val vs = sh(GL_VERTEX_SHADER, "#version 300 es\nlayout(location=0) in vec2 aPos; layout(location=1) in vec2 aUv; out vec2 vUv;\nvoid main(){ vUv=aUv; gl_Position=vec4(aPos,0.0,1.0); }")
        val fs = sh(GL_FRAGMENT_SHADER, "#version 300 es\nprecision mediump float; in vec2 vUv; uniform sampler2D uTex; uniform float uAlpha; out vec4 o;\nvoid main(){ o=texture(uTex,vUv)*uAlpha; }")
        return glCreateProgram().also { glAttachShader(it, vs); glAttachShader(it, fs); glLinkProgram(it); glDeleteShader(vs); glDeleteShader(fs) }
    }

    companion object {
        /** The words as a picture the size of the frame, see-through round them (premultiplied, as Android keeps them). */
        fun picture(text: String, w: Int, h: Int): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val roomW = (w * 0.84f).toInt(); val roomH = h * 0.22f
            var pt = minOf(w, h) * 0.075f
            fun paint(p: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = p; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            fun layout(tp: TextPaint) = StaticLayout.Builder.obtain(text, 0, text.length, tp, roomW).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3).build()
            while (pt > 8f && layout(paint(pt)).height > roomH) pt *= 0.92f
            val edge = paint(pt).apply { style = Paint.Style.STROKE; strokeWidth = pt * 0.12f; strokeJoin = Paint.Join.ROUND; color = Color.argb(217, 0, 0, 0) }
            val fill = paint(pt).apply { color = Color.WHITE }
            val lo = layout(fill)
            c.save(); c.translate((w - roomW) / 2f, h * 0.8f - lo.height)
            layout(edge).draw(c); lo.draw(c)
            c.restore()
            return b
        }
    }
}
