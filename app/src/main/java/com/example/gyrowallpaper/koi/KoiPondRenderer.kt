package com.example.gyrowallpaper.koi

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import com.example.gyrowallpaper.TiltTracker
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

/**
 * PondScene が組み立てた描画命令（DrawCall）をそのまま実行する。
 * 1. 池の底の模様を一度だけ焼き込み  2. 影を小さなテクスチャへ  3. 本描画
 */
internal class KoiPondRenderer(private val tilt: TiltTracker) : GLSurfaceView.Renderer {

    private class Program(val id: Int) {
        private val cache = HashMap<String, Int>()
        fun loc(name: String): Int = cache.getOrPut(name) { GLES20.glGetUniformLocation(id, name) }
    }

    private class GpuMesh(val vbo: Int, val ibo: Int, val count: Int)

    private val scene = PondScene()
    private val programs = HashMap<String, Program>()
    private val meshes = HashMap<String, GpuMesh>()
    private var shadowFbo: Fbo? = null
    private var floorFbo: Fbo? = null
    private var bakedVersion = -1
    private var ready = false

    private var width = 1
    private var height = 1
    private var lastNanos = 0L
    @Volatile private var clockReset = true

    /** 最後に傾きが動いた時刻（フレームレート調整用） */
    @Volatile var lastMotionNanos = 0L
        private set
    private var prevTx = 0f
    private var prevTy = 0f

    fun resetClock() { clockReset = true }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // 新しいコンテキスト：GL オブジェクトを作り直す
        ready = false
        programs.clear()
        meshes.clear()
        shadowFbo = null
        floorFbo = null
        bakedVersion = -1
        try {
            for ((name, src) in PondShaders.programs) programs[name] = Program(GlUtil.program(name, src.vs, src.fs))
            for (m in PondMeshes.all()) meshes[m.name] = upload(m)
            ready = true
        } catch (e: Exception) {
            Log.e("KoiPond", "setup failed", e)
        }
    }

    private fun upload(m: MeshData): GpuMesh {
        val ids = IntArray(2)
        GLES20.glGenBuffers(2, ids, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, m.vertices.size * 4, GlUtil.floatBuffer(m.vertices), GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ids[1])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.indices.size * 2, GlUtil.shortBuffer(m.indices), GLES20.GL_STATIC_DRAW)
        return GpuMesh(ids[0], ids[1], m.indices.size)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        bakedVersion = -1
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!ready) {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L || clockReset) 0f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        clockReset = false
        lastNanos = now

        tilt.update(dt)
        val tx = tilt.offsetX
        val ty = tilt.offsetY
        if (abs(tx - prevTx) + abs(ty - prevTy) > 0.002f) lastMotionNanos = now
        prevTx = tx
        prevTy = ty

        scene.update(dt)
        val frame = scene.frame(tx, ty, height.toFloat() / width)
        val rect = frame.globals.getValue("uShadowRect")

        // 1. 底の焼き込み（画面サイズが決まった時だけ）
        if (bakedVersion != scene.layoutVersion || floorFbo == null) {
            shadowFbo?.release()
            floorFbo?.release()
            val aspect = rect[3] / rect[2]
            shadowFbo = Fbo(128, (128 * aspect).toInt().coerceIn(64, 512))
            val fw = 1024
            floorFbo = Fbo(fw, (fw * aspect).toInt().coerceIn(256, 4096))
            val f = floorFbo!!
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f.framebuffer)
            GLES20.glViewport(0, 0, f.width, f.height)
            run(frame, frame.bakeCalls)
            bakedVersion = scene.layoutVersion
        }

        // 2. 影
        val sf = shadowFbo!!
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sf.framebuffer)
        GLES20.glViewport(0, 0, sf.width, sf.height)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        for (c in frame.shadowCalls) { c.blend = true; c.depthTest = false; c.depthWrite = false }
        run(frame, frame.shadowCalls)

        // 3. 本描画
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(frame.clearColor[0], frame.clearColor[1], frame.clearColor[2], 1f)
        GLES20.glDepthMask(true)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        run(frame, frame.mainCalls)
    }

    private fun run(frame: Frame, calls: List<DrawCall>) {
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        for (c in calls) {
            val p = programs[c.program] ?: continue
            val m = meshes[c.mesh] ?: continue
            GLES20.glUseProgram(p.id)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, m.vbo)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.ibo)
            val stride = MeshData.STRIDE * 4
            for (i in 0 until 4) GLES20.glEnableVertexAttribArray(i)
            GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, stride, 0)
            GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, stride, 12)
            GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, stride, 24)
            GLES20.glVertexAttribPointer(3, 2, GLES20.GL_FLOAT, false, stride, 32)

            for ((k, v) in frame.globals) setUniform(p.loc(k), v)
            for ((k, v) in c.uniforms) setUniform(p.loc(k), v)
            val shadowLoc = p.loc("uShadowMap")
            if (shadowLoc >= 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowFbo?.texture ?: 0)
                GLES20.glUniform1i(shadowLoc, 0)
            }
            val floorLoc = p.loc("uFloorTex")
            if (floorLoc >= 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, floorFbo?.texture ?: 0)
                GLES20.glUniform1i(floorLoc, 1)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            }

            if (c.blend) GLES20.glEnable(GLES20.GL_BLEND) else GLES20.glDisable(GLES20.GL_BLEND)
            if (c.depthTest) GLES20.glEnable(GLES20.GL_DEPTH_TEST) else GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthMask(c.depthWrite)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, m.count, GLES20.GL_UNSIGNED_SHORT, 0)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun setUniform(loc: Int, v: FloatArray) {
        if (loc < 0) return
        when (v.size) {
            1 -> GLES20.glUniform1f(loc, v[0])
            2 -> GLES20.glUniform2f(loc, v[0], v[1])
            3 -> GLES20.glUniform3f(loc, v[0], v[1], v[2])
            4 -> GLES20.glUniform4f(loc, v[0], v[1], v[2], v[3])
            16 -> GLES20.glUniformMatrix4fv(loc, 1, false, v, 0)
        }
    }
}
