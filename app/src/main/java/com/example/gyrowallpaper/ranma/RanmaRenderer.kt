package com.example.gyrowallpaper.ranma

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import com.example.gyrowallpaper.TiltTracker
import com.example.gyrowallpaper.koi.GlUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.min

/**
 * 欄間の描画。彫刻の高さマップは起動時に一度だけ CPU で彫り、テクスチャにする。
 * 毎フレームは全画面の四角形 1 枚に視差遮蔽マッピングのシェーダーをかけるだけ。
 */
internal class RanmaRenderer(private val tilt: TiltTracker) : GLSurfaceView.Renderer {

    @Volatile var lastMotionNanos = 0L

    private var program = 0
    private var heightTex = 0
    private var normalTex = 0
    private var texAspect = 0f
    private var width = 1
    private var height = 1
    private var lastNanos = 0L
    private var drawnTx = Float.NaN
    private var drawnTy = Float.NaN
    private val quad = GlUtil.floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    @Volatile private var clockReset = true

    /** 表示再開時：経過時間をリセットし、しばらく 60fps で描く */
    fun resetClock() {
        clockReset = true
        lastMotionNanos = System.nanoTime()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = GlUtil.program("ranma", RanmaShaders.VS, RanmaShaders.FS)
        val ids = IntArray(2)
        GLES20.glGenTextures(2, ids, 0)
        heightTex = ids[0]
        normalTex = ids[1]
        texAspect = 0f
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = maxOf(1, w)
        height = maxOf(1, h)
        GLES20.glViewport(0, 0, width, height)
        val aspect = height.toFloat() / width
        if (abs(aspect - texAspect) > 1e-3f) {
            val tex = cached(min(width, 1080), aspect)
            upload(heightTex, tex.width, tex.height, tex.heightRgba)
            upload(normalTex, tex.width, tex.height, tex.normalRgba)
            texAspect = aspect
        }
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
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, heightTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uHeightTex"), 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, normalTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uNormalTex"), 1)
        for ((name, v) in RanmaScene.uniforms(tx, ty, height.toFloat() / width)) {
            val loc = GLES20.glGetUniformLocation(program, name)
            if (loc < 0) continue
            when (v.size) {
                1 -> GLES20.glUniform1f(loc, v[0])
                2 -> GLES20.glUniform2f(loc, v[0], v[1])
                3 -> GLES20.glUniform3f(loc, v[0], v[1], v[2])
                4 -> GLES20.glUniform4f(loc, v[0], v[1], v[2], v[3])
            }
        }
        quad.position(0)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(0)
    }

    private fun upload(id: Int, w: Int, h: Int, rgba: ByteArray) {
        val buf = ByteBuffer.allocateDirect(rgba.size).order(ByteOrder.nativeOrder())
        buf.put(rgba).position(0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private companion object {
        private var cacheKey = ""
        private var cache: RanmaCarving.Textures? = null

        /** 彫刻はプレビュー画面とホーム画面で共有する（同じ縦横比なら作り直さない） */
        @Synchronized
        fun cached(nx: Int, aspect: Float): RanmaCarving.Textures {
            val key = "$nx:${"%.4f".format(aspect)}"
            cache?.let { if (key == cacheKey) return it }
            val t = RanmaDesign.build(nx, aspect)
            cache = t
            cacheKey = key
            return t
        }
    }
}
