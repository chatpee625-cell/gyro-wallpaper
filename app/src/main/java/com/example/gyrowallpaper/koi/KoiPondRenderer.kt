package com.example.gyrowallpaper.koi

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import com.example.gyrowallpaper.TiltTracker
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 描画の流れ
 *  1. シーン（池の底 → 影 → 鯉）を縮小オフスクリーンに描く。深いものほど傾きで大きくずれる。
 *  2. 水面シェーダーでシーンを屈折させ、映り込み・きらめきを重ねて画面へ。
 *  3. 水面に浮かぶ葉・花・花びらを上に描く（傾けても動かない＝ガラス面の位置）。
 */
internal class KoiPondRenderer(private val tilt: TiltTracker) : GLSurfaceView.Renderer {

    private class Prog(val id: Int) {
        private val cache = HashMap<String, Int>()
        fun u(name: String): Int = cache.getOrPut(name) { GLES20.glGetUniformLocation(id, name) }
        fun a(name: String): Int = cache.getOrPut("a:$name") { GLES20.glGetAttribLocation(id, name) }
    }

    private val taps = ConcurrentLinkedQueue<FloatArray>()
    @Volatile private var clockReset = true

    private var spriteProg: Prog? = null
    private var koiProg: Prog? = null
    private var floorProg: Prog? = null
    private var waterProg: Prog? = null

    private val quad: FloatBuffer = GlUtil.floatBuffer(floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f))
    private val koiMesh: FloatBuffer
    private val koiMeshVerts: Int

    // CPU 側に残す素材（GL コンテキストが作り直されても再生成しないため）
    private val koiBitmaps = ArrayList<Bitmap>()
    private var koiShadowBmp: Bitmap? = null
    private val padBitmaps = ArrayList<Bitmap>()
    private var padShadowBmp: Bitmap? = null
    private var lotusBmp: Bitmap? = null
    private var petalBmp: Bitmap? = null
    private var floorBmp: Bitmap? = null
    private var floorKey = ""

    // GL テクスチャ
    private var koiTex = IntArray(0)
    private var koiShadowTex = 0
    private var padTex = IntArray(0)
    private var padShadowTex = 0
    private var lotusTex = 0
    private var petalTex = 0
    private var floorTex = 0
    private var fbo: Fbo? = null

    private var sim: PondSim? = null
    private var width = 0
    private var height = 0
    private var maxShift = 0f
    private var floorW = 0f
    private var floorH = 0f

    private var lastNanos = 0L
    private var prevTiltX = 0f
    private var prevTiltY = 0f
    private var slosh = 0f
    private val rippleData = FloatArray(PondSim.MAX_RIPPLES * 4)

    init {
        val segs = 24
        val data = FloatArray((segs + 1) * 4)
        for (i in 0..segs) {
            val t = i / segs.toFloat()
            data[i * 4] = t; data[i * 4 + 1] = -0.5f
            data[i * 4 + 2] = t; data[i * 4 + 3] = 0.5f
        }
        koiMesh = GlUtil.floatBuffer(data)
        koiMeshVerts = (segs + 1) * 2
    }

    fun queueTap(x: Float, y: Float) { taps.add(floatArrayOf(x, y)) }
    fun resetClock() { clockReset = true }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // 新しいコンテキスト：以前の GL オブジェクトは無効
        koiTex = IntArray(0); padTex = IntArray(0)
        koiShadowTex = 0; padShadowTex = 0; lotusTex = 0; petalTex = 0; floorTex = 0
        fbo = null
        spriteProg = Prog(GlUtil.program(KoiShaders.SPRITE_VS, KoiShaders.TINT_FS))
        koiProg = Prog(GlUtil.program(KoiShaders.KOI_VS, KoiShaders.TINT_FS))
        floorProg = Prog(GlUtil.program(KoiShaders.SPRITE_VS, KoiShaders.FLOOR_FS))
        waterProg = Prog(GlUtil.program(KoiShaders.FULLSCREEN_VS, KoiShaders.WATER_FS))
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        val sizeChanged = w != width || h != height
        width = w
        height = h
        maxShift = minOf(w, h) * SHIFT_RATIO
        floorW = w + maxShift * 2.2f
        floorH = h + maxShift * 2.2f
        if (sim == null || sizeChanged) sim = PondSim(w.toFloat(), h.toFloat())

        try {
            ensureBitmaps()
            ensureTextures()
            fbo?.release()
            fbo = Fbo((w * SCENE_SCALE).toInt().coerceAtLeast(1), (h * SCENE_SCALE).toInt().coerceAtLeast(1))
        } catch (e: Exception) {
            Log.e("KoiPond", "setup failed", e)
        }
    }

    private fun ensureBitmaps() {
        if (koiBitmaps.isEmpty()) {
            KoiArt.Variety.entries.forEachIndexed { i, v -> koiBitmaps += KoiArt.koi(v, 100 + i * 17) }
            koiShadowBmp = KoiArt.koiShadow()
            repeat(3) { padBitmaps += KoiArt.lilyPad(7 + it * 5) }
            padShadowBmp = KoiArt.lilyPadShadow()
            lotusBmp = KoiArt.lotus()
            petalBmp = KoiArt.petal()
        }
        val key = "${floorW.toInt()}x${floorH.toInt()}"
        if (floorKey != key) {
            floorBmp?.recycle()
            floorBmp = KoiArt.floor(floorW.toInt(), floorH.toInt(), FLOOR_SCALE)
            floorKey = key
            if (floorTex != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(floorTex), 0)
                floorTex = 0
            }
        }
    }

    private fun ensureTextures() {
        if (koiTex.isEmpty()) {
            koiTex = IntArray(koiBitmaps.size) { GlUtil.texture(koiBitmaps[it]) }
            koiShadowTex = GlUtil.texture(koiShadowBmp!!)
            padTex = IntArray(padBitmaps.size) { GlUtil.texture(padBitmaps[it]) }
            padShadowTex = GlUtil.texture(padShadowBmp!!)
            lotusTex = GlUtil.texture(lotusBmp!!)
            petalTex = GlUtil.texture(petalBmp!!)
        }
        if (floorTex == 0) floorTex = GlUtil.texture(floorBmp!!)
    }

    override fun onDrawFrame(gl: GL10?) {
        val sim = sim ?: return
        val fbo = fbo ?: return
        if (floorTex == 0) return

        val now = System.nanoTime()
        var dt = if (lastNanos == 0L || clockReset) 0f else (now - lastNanos) / 1e9f
        clockReset = false
        lastNanos = now
        dt = dt.coerceIn(0f, 0.05f)

        // 傾き
        tilt.update(dt)
        val tx = tilt.offsetX
        val ty = tilt.offsetY
        if (dt > 0f) {
            val vel = hypot(tx - prevTiltX, ty - prevTiltY) / dt
            slosh = maxOf(slosh * exp(-dt * 1.2f), (vel * 0.5f).coerceAtMost(2.5f))
            sim.startle(vel)
        }
        prevTiltX = tx
        prevTiltY = ty

        while (true) {
            val t = taps.poll() ?: break
            sim.tap(t[0], t[1])
        }
        sim.update(dt)

        fun shiftX(depth: Float) = -tx * maxShift * depth
        fun shiftY(depth: Float) = -ty * maxShift * depth
        val lightX = width * 0.045f
        val lightY = width * 0.075f

        // ---- 1. シーン ----
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo.framebuffer)
        GLES20.glViewport(0, 0, fbo.width, fbo.height)
        GLES20.glClearColor(FOG[0], FOG[1], FOG[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_BLEND)

        // 池の底
        floorProg?.let { p ->
            GLES20.glUseProgram(p.id)
            bindQuad(p)
            GLES20.glUniform2f(p.u("uScreen"), width.toFloat(), height.toFloat())
            GLES20.glUniform2f(p.u("uCenter"), width / 2f + shiftX(1f), height / 2f + shiftY(1f))
            GLES20.glUniform2f(p.u("uSize"), floorW, floorH)
            GLES20.glUniform1f(p.u("uRot"), 0f)
            GLES20.glUniform3f(p.u("uFogColor"), FOG[0], FOG[1], FOG[2])
            GLES20.glUniform1f(p.u("uFog"), 0.5f)
            GLES20.glUniform1f(p.u("uTime"), sim.time % 2000f)
            GLES20.glUniform2f(p.u("uWorld"), floorW, floorH)
            bindTex(p, floorTex)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        // 浮き葉の影（水面にあるので底とのずれが最大）
        spriteProg?.let { p ->
            GLES20.glUseProgram(p.id)
            bindQuad(p)
            setTint(p, fog = 0f, alpha = 0.42f, shadow = 1f)
            GLES20.glUniform2f(p.u("uScreen"), width.toFloat(), height.toFloat())
            bindTex(p, padShadowTex)
            for (f in sim.floaters) {
                if (f.kind != 0) continue
                drawSprite(p, f.x + lightX + shiftX(1f), f.y + lightY + shiftY(1f), f.size * 1.04f, f.size * 1.04f, f.rot)
            }
        }

        // 鯉（影 → 本体、深い順）
        val sorted = sim.kois.sortedByDescending { it.depth }
        koiProg?.let { p ->
            GLES20.glUseProgram(p.id)
            val loc = p.a("aMesh")
            GLES20.glEnableVertexAttribArray(loc)
            GLES20.glVertexAttribPointer(loc, 2, GLES20.GL_FLOAT, false, 0, koiMesh)
            GLES20.glUniform2f(p.u("uScreen"), width.toFloat(), height.toFloat())

            bindTex(p, koiShadowTex)
            for (k in sorted) {
                val lift = 1f - k.depth
                setTint(p, fog = 0f, alpha = 0.55f - lift * 0.25f, shadow = 1f)
                drawKoi(p, k, k.x + shiftX(1f) + lightX * lift, k.y + shiftY(1f) + lightY * lift,
                    sizeScale(k.depth) * (1f + lift * 0.12f))
            }
            for (k in sorted) {
                bindTex(p, koiTex[k.textureIndex % koiTex.size])
                setTint(p, fog = 0.08f + 0.55f * k.depth, alpha = 1f, shadow = 0f)
                drawKoi(p, k, k.x + shiftX(k.depth), k.y + shiftY(k.depth), sizeScale(k.depth))
            }
            GLES20.glDisableVertexAttribArray(loc)
        }

        // ---- 2. 水面 ----
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glDisable(GLES20.GL_BLEND)
        waterProg?.let { p ->
            GLES20.glUseProgram(p.id)
            bindQuad(p)
            GLES20.glUniform2f(p.u("uScreen"), width.toFloat(), height.toFloat())
            GLES20.glUniform1f(p.u("uTime"), sim.time)
            GLES20.glUniform2f(p.u("uTilt"), tx, ty)
            GLES20.glUniform1f(p.u("uWaveAmp"), 1f + slosh * 1.6f)
            rippleData.fill(0f)
            sim.ripples.forEachIndexed { i, r ->
                if (i < PondSim.MAX_RIPPLES) {
                    rippleData[i * 4] = r.x
                    rippleData[i * 4 + 1] = r.y
                    rippleData[i * 4 + 2] = sim.time - r.start
                    rippleData[i * 4 + 3] = r.strength
                }
            }
            GLES20.glUniform4fv(p.u("uRipples"), PondSim.MAX_RIPPLES, rippleData, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fbo.texture)
            GLES20.glUniform1i(p.u("uScene"), 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        // ---- 3. 水面に浮かぶもの ----
        GLES20.glEnable(GLES20.GL_BLEND)
        spriteProg?.let { p ->
            GLES20.glUseProgram(p.id)
            bindQuad(p)
            GLES20.glUniform2f(p.u("uScreen"), width.toFloat(), height.toFloat())
            for (f in sim.floaters) {
                val bob = 1f + sin(sim.time * 0.8f + f.bobPhase) * 0.012f
                when (f.kind) {
                    0 -> { bindTex(p, padTex[f.textureIndex % padTex.size]); setTint(p, 0.05f, 1f, 0f) }
                    1 -> { bindTex(p, lotusTex); setTint(p, 0f, 1f, 0f) }
                    else -> { bindTex(p, petalTex); setTint(p, 0f, 0.92f, 0f) }
                }
                drawSprite(p, f.x, f.y, f.size * bob, f.size * bob, f.rot)
            }
        }
    }

    private fun sizeScale(depth: Float) = 1.16f - 0.38f * depth

    private fun bindQuad(p: Prog) {
        val loc = p.a("aPos")
        GLES20.glEnableVertexAttribArray(loc)
        GLES20.glVertexAttribPointer(loc, 2, GLES20.GL_FLOAT, false, 0, quad)
    }

    private fun bindTex(p: Prog, tex: Int) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glUniform1i(p.u("uTex"), 0)
    }

    private fun setTint(p: Prog, fog: Float, alpha: Float, shadow: Float) {
        GLES20.glUniform3f(p.u("uFogColor"), FOG[0], FOG[1], FOG[2])
        GLES20.glUniform1f(p.u("uFog"), fog)
        GLES20.glUniform1f(p.u("uAlpha"), alpha)
        GLES20.glUniform1f(p.u("uShadow"), shadow)
    }

    private fun drawSprite(p: Prog, x: Float, y: Float, w: Float, h: Float, rot: Float) {
        GLES20.glUniform2f(p.u("uCenter"), x, y)
        GLES20.glUniform2f(p.u("uSize"), w, h)
        GLES20.glUniform1f(p.u("uRot"), rot)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun drawKoi(p: Prog, k: PondSim.Koi, x: Float, y: Float, scale: Float) {
        val len = k.length * scale
        GLES20.glUniform2f(p.u("uCenter"), x, y)
        GLES20.glUniform1f(p.u("uLen"), len)
        GLES20.glUniform1f(p.u("uWid"), len * KoiArt.KOI_H / KoiArt.KOI_W)
        GLES20.glUniform1f(p.u("uAngle"), k.angle)
        GLES20.glUniform1f(p.u("uPhase"), k.phase)
        GLES20.glUniform1f(p.u("uAmp"), k.amp)
        GLES20.glUniform1f(p.u("uBend"), k.bend)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, koiMeshVerts)
    }

    private companion object {
        /** 池の底が傾きで動く最大量（画面短辺比）。鯉は深さに応じてこの一部だけ動く */
        const val SHIFT_RATIO = 0.13f
        /** シーンを描くオフスクリーンの解像度（水でぼけるので低めで十分） */
        const val SCENE_SCALE = 0.7f
        const val FLOOR_SCALE = 0.5f
        val FOG = floatArrayOf(0.05f, 0.14f, 0.13f)
    }
}
