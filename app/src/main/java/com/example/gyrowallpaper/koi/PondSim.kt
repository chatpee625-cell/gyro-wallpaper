package com.example.gyrowallpaper.koi

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * 池の中の動き（鯉の遊泳・浮き葉・花びら・波紋）。座標は画面ピクセル。
 * 描画スレッドからのみ呼ぶ。
 */
internal class PondSim(val width: Float, val height: Float, seed: Int = 11) {

    class Koi(
        val textureIndex: Int,
        val length: Float,
        var x: Float,
        var y: Float,
        var angle: Float,
        val baseSpeed: Float,
        val w1: Float, val w2: Float, val p1: Float, val p2: Float,
    ) {
        var speed = baseSpeed
        var turn = 0f
        var phase = 0f
        var amp = 0.06f
        var bend = 0f
        var depth = 0.5f
        var targetDepth = 0.5f
        var nextDepthChange = 0f
        var surfacing = false
        var surfaced = false
        var boostUntil = 0f
    }

    class Floater(
        val kind: Int, // 0: 蓮の葉, 1: 睡蓮(葉の上), 2: 花びら
        val textureIndex: Int,
        var x: Float, var y: Float,
        var rot: Float,
        val size: Float,
        val vx: Float, val vy: Float, val vr: Float,
        val bobPhase: Float,
    )

    class Ripple(val x: Float, val y: Float, val start: Float, val strength: Float)

    private val rnd = Random(seed)
    var time = 0f
        private set

    val kois = ArrayList<Koi>()
    val floaters = ArrayList<Floater>()
    val ripples = ArrayList<Ripple>()

    private var attractX = 0f
    private var attractY = 0f
    private var attractUntil = -1f
    private var nextAmbientDrop = 4f

    init {
        val varieties = intArrayOf(0, 1, 2, 3, 4, 5, 6)
        for (i in varieties.indices) {
            val len = width * (0.34f + rnd.nextFloat() * 0.12f)
            kois += Koi(
                textureIndex = varieties[i],
                length = len,
                x = width * (0.1f + rnd.nextFloat() * 0.8f),
                y = height * (0.1f + rnd.nextFloat() * 0.8f),
                angle = rnd.nextFloat() * 2f * PI.toFloat(),
                baseSpeed = len * (0.16f + rnd.nextFloat() * 0.10f),
                w1 = 0.11f + rnd.nextFloat() * 0.12f,
                w2 = 0.23f + rnd.nextFloat() * 0.2f,
                p1 = rnd.nextFloat() * 10f,
                p2 = rnd.nextFloat() * 10f,
            ).apply {
                depth = 0.3f + rnd.nextFloat() * 0.5f
                targetDepth = depth
                nextDepthChange = 3f + rnd.nextFloat() * 10f
            }
        }
        // 蓮の葉（右上と左下に寄せて配置）
        val pads = listOf(
            floatArrayOf(0.82f, 0.22f, 0.30f), floatArrayOf(0.62f, 0.12f, 0.20f),
            floatArrayOf(0.15f, 0.78f, 0.27f), floatArrayOf(0.30f, 0.90f, 0.18f),
        )
        pads.forEachIndexed { i, p ->
            floaters += Floater(0, i % 3, width * p[0], height * p[1], rnd.nextFloat() * 6.28f, width * p[2],
                (rnd.nextFloat() - 0.5f) * 2f, (rnd.nextFloat() - 0.5f) * 2f, (rnd.nextFloat() - 0.5f) * 0.02f, rnd.nextFloat() * 6f)
        }
        val padForLotus = floaters[0]
        floaters += Floater(1, 0, padForLotus.x - width * 0.03f, padForLotus.y + width * 0.02f, 0f, width * 0.17f,
            padForLotus.vx, padForLotus.vy, 0.004f, padForLotus.bobPhase)
        repeat(12) {
            floaters += Floater(2, 0, rnd.nextFloat() * width, rnd.nextFloat() * height, rnd.nextFloat() * 6.28f,
                width * (0.025f + rnd.nextFloat() * 0.015f),
                width * (0.006f + rnd.nextFloat() * 0.01f), height * (0.002f + rnd.nextFloat() * 0.006f),
                (rnd.nextFloat() - 0.5f) * 0.25f, rnd.nextFloat() * 6f)
        }
    }

    fun tap(x: Float, y: Float) {
        addRipple(x, y, 1.0f)
        attractX = x
        attractY = y
        attractUntil = time + 7f
    }

    /** 強く揺すったとき：鯉が驚いて速く泳ぐ */
    fun startle(strength: Float) {
        if (strength < 0.6f) return
        for (k in kois) if (k.boostUntil < time) k.boostUntil = time + 1.5f + rnd.nextFloat()
    }

    private fun addRipple(x: Float, y: Float, strength: Float) {
        if (ripples.size >= MAX_RIPPLES) ripples.removeAt(0)
        ripples += Ripple(x, y, time, strength)
    }

    fun update(dt: Float) {
        time += dt
        ripples.removeAll { time - it.start > 5f }

        if (time > nextAmbientDrop) {
            addRipple(rnd.nextFloat() * width, rnd.nextFloat() * height, 0.35f + rnd.nextFloat() * 0.25f)
            nextAmbientDrop = time + 5f + rnd.nextFloat() * 7f
        }

        val cx = width / 2f
        val cy = height / 2f
        for (k in kois) updateKoi(k, dt, cx, cy)

        for (f in floaters) {
            f.x += f.vx * dt
            f.y += f.vy * dt
            f.rot += f.vr * dt
            val m = f.size
            if (f.x < -m) f.x += width + 2 * m else if (f.x > width + m) f.x -= width + 2 * m
            if (f.y < -m) f.y += height + 2 * m else if (f.y > height + m) f.y -= height + 2 * m
        }
    }

    private fun updateKoi(k: Koi, dt: Float, cx: Float, cy: Float) {
        // ゆらゆらとした進路
        var desired = (sin(time * k.w1 + k.p1) * 0.6f + sin(time * k.w2 + k.p2) * 0.4f) * 0.55f

        // 画面の外に出すぎない
        val nx = (k.x - cx) / (width * 0.62f)
        val ny = (k.y - cy) / (height * 0.56f)
        val r = hypot(nx, ny)
        val edge = ((r - 0.7f) / 0.3f).coerceIn(0f, 1f)
        if (edge > 0f) desired += wrap(atan2(cy - k.y, cx - k.x) - k.angle) * edge * 1.8f

        // タップした所へ寄ってくる
        var targetSpeed = k.baseSpeed
        if (time < attractUntil) {
            val d = hypot(attractX - k.x, attractY - k.y)
            if (d > k.length * 0.3f) {
                desired += wrap(atan2(attractY - k.y, attractX - k.x) - k.angle) * 1.4f
                targetSpeed *= 1.7f
            } else {
                targetSpeed *= 0.5f
            }
        }
        if (time < k.boostUntil) targetSpeed *= 2.4f

        // 仲間とぶつからない
        for (o in kois) {
            if (o === k) continue
            val dx = o.x - k.x
            val dy = o.y - k.y
            val d = hypot(dx, dy)
            val minD = (k.length + o.length) * 0.32f
            if (d < minD && d > 1f && kotlin.math.abs(o.depth - k.depth) < 0.25f) {
                val away = wrap(atan2(-dy, -dx) - k.angle)
                desired += away * (1f - d / minD) * 1.2f
            }
        }

        desired = desired.coerceIn(-1.6f, 1.6f)
        k.turn += (desired - k.turn) * (dt * 2.2f).coerceAtMost(1f)
        k.angle += k.turn * dt
        k.speed += (targetSpeed - k.speed) * (dt * 1.5f).coerceAtMost(1f)
        k.x += cos(k.angle) * k.speed * dt
        k.y += sin(k.angle) * k.speed * dt

        val effort = k.speed / k.baseSpeed
        k.phase += dt * (3.2f + effort * 2.8f)
        k.amp = 0.045f + 0.035f * effort.coerceIn(0.5f, 2.5f) + kotlin.math.abs(k.turn) * 0.02f
        k.bend += (k.turn * 0.32f - k.bend) * (dt * 4f).coerceAtMost(1f)

        // 深さ：ときどき水面まで上がってきて口をパクッとする
        if (time > k.nextDepthChange) {
            if (!k.surfacing && rnd.nextFloat() < 0.3f) {
                k.surfacing = true
                k.surfaced = false
                k.targetDepth = 0.05f
                k.nextDepthChange = time + 12f
            } else {
                k.surfacing = false
                k.targetDepth = 0.28f + rnd.nextFloat() * 0.6f
                k.nextDepthChange = time + 8f + rnd.nextFloat() * 12f
            }
        }
        k.depth += (k.targetDepth - k.depth) * (dt * 0.35f).coerceAtMost(1f)
        if (k.surfacing && !k.surfaced && k.depth < 0.1f) {
            k.surfaced = true
            addRipple(k.x + cos(k.angle) * k.length * 0.4f, k.y + sin(k.angle) * k.length * 0.4f, 0.7f)
            k.nextDepthChange = time + 1.2f
        }
    }

    private fun wrap(a: Float): Float {
        var x = a
        val tau = 2f * PI.toFloat()
        while (x > PI) x -= tau
        while (x < -PI) x += tau
        return x
    }

    companion object {
        const val MAX_RIPPLES = 8
    }
}
