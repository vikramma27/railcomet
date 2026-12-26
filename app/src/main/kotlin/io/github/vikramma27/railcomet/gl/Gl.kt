package io.github.vikramma27.railcomet.gl

import android.graphics.Bitmap
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

/** Counts drawing contexts. Everything on the graphics chip is uploaded again when this changes. */
object Ctx { var gen = 0 }

fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
fun cl(v: Float, a: Float = 0f, b: Float = 1f) = v.coerceIn(a, b)
fun ss(a: Float, b: Float, v: Float): Float { val x = cl((v - a) / (b - a)); return x * x * (3 - 2 * x) }
fun ease(dt: Float, speed: Float) = 1 - exp(-dt * speed)
fun rgb(c: Long) = floatArrayOf((c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)
/** Screen colour to light, for the scenes that work in linear light. */
fun lin(c: Long) = rgb(c).also { for (i in 0..2) it[i] = if (it[i] <= .04045f) it[i] / 12.92f else Math.pow((it[i] + .055) / 1.055, 2.4).toFloat() }
fun mix(a: FloatArray, b: FloatArray, k: Float) = FloatArray(3) { mix(a[it], b[it], k) }
fun FloatArray.times(k: Float) = FloatArray(size) { this[it] * k }

class Program(private val vs: String, private val fs: String) {
    private var id = 0; private var gen = -1; private val at = HashMap<String, Int>()
    private fun part(type: Int, src: String): Int {
        val s = glCreateShader(type); glShaderSource(s, src); glCompileShader(s); val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) { val log = glGetShaderInfoLog(s); Log.e("Railcomet", "shader: $log"); error("shader: $log") }
        return s
    }
    fun use(): Program {
        if (gen != Ctx.gen) {
            at.clear(); id = glCreateProgram(); val head = "#version 300 es\nprecision highp float;precision highp int;precision highp sampler2DShadow;\n"
            glAttachShader(id, part(GL_VERTEX_SHADER, head + "#define varying out\n" + vs)); glAttachShader(id, part(GL_FRAGMENT_SHADER, head + "#define varying in\n#define texture2D texture\n#define gl_FragColor frag\nout vec4 frag;\n" + fs))
            glLinkProgram(id); val ok = IntArray(1); glGetProgramiv(id, GL_LINK_STATUS, ok, 0); if (ok[0] == 0) error("link: " + glGetProgramInfoLog(id)); gen = Ctx.gen
        }
        glUseProgram(id); return this
    }
    private fun loc(n: String) = at.getOrPut(n) { glGetUniformLocation(id, n) }
    fun f(n: String, a: Float) = apply { glUniform1f(loc(n), a) }
    fun i(n: String, a: Int) = apply { glUniform1i(loc(n), a) }
    fun f2(n: String, a: Float, b: Float) = apply { glUniform2f(loc(n), a, b) }
    fun f3(n: String, a: FloatArray) = apply { glUniform3f(loc(n), a[0], a[1], a[2]) }
    fun fv3(n: String, a: FloatArray) = apply { glUniform3fv(loc(n), a.size / 3, a, 0) }
    fun m(n: String, a: FloatArray) = apply { glUniformMatrix4fv(loc(n), 1, false, a, 0) }
}

/** Points or triangles with interleaved numbers; [sizes] says how many belong to each attribute. */
class Mesh(private var data: FloatArray, private val sizes: IntArray, private val index: IntArray? = null, private val mode: Int = GL_TRIANGLES, private val live: Boolean = false) {
    private var gen = -1; private var vao = 0; private var vbo = 0; private var ibo = 0; private val stride = sizes.sum(); private var dirty = false
    private fun buf(a: FloatArray) = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(a).also { it.position(0) }
    fun update(d: FloatArray) { data = d; dirty = true }
    private fun bind() {
        if (gen == Ctx.gen) { glBindVertexArray(vao); if (dirty) { glBindBuffer(GL_ARRAY_BUFFER, vbo); glBufferData(GL_ARRAY_BUFFER, data.size * 4, buf(data), GL_DYNAMIC_DRAW); dirty = false }; return }
        val n = IntArray(2); glGenVertexArrays(1, n, 0); vao = n[0]; glBindVertexArray(vao); glGenBuffers(2, n, 0); vbo = n[0]; ibo = n[1]
        glBindBuffer(GL_ARRAY_BUFFER, vbo); glBufferData(GL_ARRAY_BUFFER, data.size * 4, buf(data), if (live) GL_DYNAMIC_DRAW else GL_STATIC_DRAW)
        var o = 0; sizes.forEachIndexed { i, s -> glEnableVertexAttribArray(i); glVertexAttribPointer(i, s, GL_FLOAT, false, stride * 4, o * 4); o += s }
        if (index != null) { glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo); glBufferData(GL_ELEMENT_ARRAY_BUFFER, index.size * 4, ByteBuffer.allocateDirect(index.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(index).also { it.position(0) }, GL_STATIC_DRAW) }
        gen = Ctx.gen; dirty = false
    }
    fun draw() { if (data.isEmpty()) return; bind(); if (index != null) glDrawElements(mode, index.size, GL_UNSIGNED_INT, 0) else glDrawArrays(mode, 0, data.size / stride) }
    fun free() { if (gen == Ctx.gen) { glDeleteVertexArrays(1, intArrayOf(vao), 0); glDeleteBuffers(2, intArrayOf(vbo, ibo), 0) }; gen = -1 }
}

class Texture(private val repeat: Boolean = false, private val load: () -> Bitmap) {
    private var gen = -1; private var id = 0; private var again = false
    fun refresh() { again = true }
    fun bind(unit: Int) {
        glActiveTexture(GL_TEXTURE0 + unit)
        if (gen != Ctx.gen || again) {
            if (gen != Ctx.gen) { val n = IntArray(1); glGenTextures(1, n, 0); id = n[0] }
            glBindTexture(GL_TEXTURE_2D, id); val b = load(); GLUtils.texImage2D(GL_TEXTURE_2D, 0, b, 0); glGenerateMipmap(GL_TEXTURE_2D); b.recycle()
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            val w = if (repeat) GL_REPEAT else GL_CLAMP_TO_EDGE; glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, w); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, w)
            glTexParameterf(GL_TEXTURE_2D, 0x84FE, 4f); glGetError() // sharper at a slant, where the phone supports it
            gen = Ctx.gen; again = false
        } else glBindTexture(GL_TEXTURE_2D, id)
    }
}

/** A camera like the one in the design: a lens, a place, and a sideways shift that keeps the subject above the panel. */
class Camera(private val fov: Float, private val near: Float, private val far: Float) {
    val proj = FloatArray(16); val view = FloatArray(16); val vp = FloatArray(16); val pos = FloatArray(3)
    private val a = FloatArray(16); private val b = FloatArray(16)
    fun set(p: FloatArray, to: FloatArray, w: Float, h: Float, ox: Float, oy: Float, roll: Float = 0f) {
        p.copyInto(pos); val top = near * Math.tan(Math.toRadians(fov / 2.0)).toFloat(); val ht = 2 * top; val wd = ht * w / h; val l = -wd / 2 + ox * wd / w; val t = top - oy * ht / h
        Matrix.frustumM(proj, 0, l, l + wd, t - ht, t, near, far); Matrix.setLookAtM(a, 0, p[0], p[1], p[2], to[0], to[1], to[2], 0f, 1f, 0f)
        Matrix.setRotateM(b, 0, Math.toDegrees(-roll.toDouble()).toFloat(), 0f, 0f, 1f); Matrix.multiplyMM(view, 0, b, 0, a, 0); Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
    }
    /** Screen place from -1 to 1, and the depth (w); null when behind the camera. */
    fun project(x: Float, y: Float, z: Float): FloatArray? { val w = vp[3] * x + vp[7] * y + vp[11] * z + vp[15]; if (w <= near) return null; return floatArrayOf((vp[0] * x + vp[4] * y + vp[8] * z + vp[12]) / w, (vp[1] * x + vp[5] * y + vp[9] * z + vp[13]) / w, w) }
}

object Blend {
    fun premul() { glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA) }
    fun add() { glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE) }
    fun normal() { glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA) }
    fun off() = glDisable(GL_BLEND)
}
