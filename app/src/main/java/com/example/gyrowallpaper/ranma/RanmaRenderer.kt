package com.example.gyrowallpaper.ranma

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import com.example.gyrowallpaper.TiltTracker
import com.example.gyrowallpaper.koi.GlUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

/**
 * 欄間の描画。CI の前処理（ci/preprocess_relief.py）が作った 3 枚のテクスチャ
 * （relief_color.jpg / relief_depth.png / relief_mask.png）を読み込み、
 * 全画面の四角形 1 枚に視差遮蔽マッピングのシェーダーをかける。
 */
internal class RanmaRenderer(
    private val assets: AssetManager,
    private val tilt: TiltTracker,
) : GLSurfaceView.Renderer {

    @Volatile var lastMotionNanos = 0L

    private var program = 0
    private val tex = IntArray(3)
    private var imageAspect = 2f
    private var texW = 1
    private var texH = 1
    private var width = 1
    private var height = 1
    private var lastNanos = 0L
    private var drawnTx = Float.NaN
    private var drawnTy = Float.NaN
    private val quad = GlUtil.floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val locations = HashMap<String, Int>()
    @Volatile private var clockReset = true

    /** 表示再開時：経過時間をリセットし、しばらく 60fps で描く */
    fun resetClock() {
        clockReset = true
        lastMotionNanos = System.nanoTime()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = GlUtil.program("ranma", RanmaShaders.VS, RanmaShaders.FS)
        locations.clear()
        GLES20.glGenTextures(3, tex, 0)
        load(tex[0], "relief_color.jpg", isColor = true)
        load(tex[1], "relief_depth.png", isColor = false)
        load(tex[2], "relief_mask.png", isColor = false)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = maxOf(1, w)
        height = maxOf(1, h)
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        if (clockReset) { lastNanos = 0L; clockReset = false }
        val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = now
        tilt.update(dt)
        val tx = tilt.offsetX
        val ty = tilt.offsetY
        if (abs(tx - drawnTx) + abs(ty - drawnTy) > 0.0015f || drawnTx.isNaN()) lastMotionNanos = now
        drawnTx = tx
        drawnTy = ty

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(program)
        for ((unit, name) in listOf("uColorTex", "uDepthTex", "uMaskTex").withIndex()) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[unit])
            GLES20.glUniform1i(loc(name), unit)
        }
        val uniforms = RanmaScene.uniforms(tx, ty, height.toFloat() / width, imageAspect, texW, texH)
        for ((name, v) in uniforms) {
            val l = loc(name)
            if (l < 0) continue
            when (v.size) {
                1 -> GLES20.glUniform1f(l, v[0])
                2 -> GLES20.glUniform2f(l, v[0], v[1])
                3 -> GLES20.glUniform3f(l, v[0], v[1], v[2])
                4 -> GLES20.glUniform4f(l, v[0], v[1], v[2], v[3])
            }
        }
        quad.position(0)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(0)
    }

    private fun loc(name: String): Int = locations.getOrPut(name) { GLES20.glGetUniformLocation(program, name) }

    /**
     * assets の画像をテクスチャにする。画素はそのままの値で送る（深度の上位・下位バイトを壊さないため）。
     * 画像の 1 行目（上端）がテクスチャ座標 t = 0。
     */
    private fun load(id: Int, name: String, isColor: Boolean) {
        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = try {
            assets.open(name).use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            Log.e(TAG, "cannot load $name", e)
            null
        }
        val w: Int
        val h: Int
        val buf: ByteBuffer
        if (bmp != null) {
            w = bmp.width
            h = bmp.height
            buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            bmp.copyPixelsToBuffer(buf)
            bmp.recycle()
        } else {
            // 読めないときは 1 画素（色はくすんだ木色、深度とマスクは 0 = 奥の格子だけ見える）
            w = 1
            h = 1
            buf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
            buf.put(if (isColor) byteArrayOf(120, 90, 60, -1) else byteArrayOf(0, 0, 0, -1))
        }
        buf.position(0)
        if (isColor) {
            imageAspect = h.toFloat() / w
            texW = w
            texH = h
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private companion object {
        const val TAG = "Ranma"
    }
}
