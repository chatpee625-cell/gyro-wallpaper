package com.example.gyrowallpaper.koi

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** 1回の描画命令。Android の描画部もプレビュー用ツールも同じものを実行する。 */
internal class DrawCall(val program: String, val mesh: String) {
    val uniforms = LinkedHashMap<String, FloatArray>()
    var blend = false
    var depthTest = true
    var depthWrite = true
    fun u(name: String, vararg v: Float) = apply { uniforms[name] = floatArrayOf(*v) }
    fun m(name: String, mat: FloatArray) = apply { uniforms[name] = mat }
}

internal class Frame {
    val globals = LinkedHashMap<String, FloatArray>()
    /** 池の底の焼き込み（描画側が一度だけ実行する） */
    val bakeCalls = ArrayList<DrawCall>()
    val shadowCalls = ArrayList<DrawCall>()
    val mainCalls = ArrayList<DrawCall>()
    val clearColor = FloatArray(3)
}

/**
 * 錦鯉の池。画面を「水面にはめた窓」とみなし、傾きで目の位置を動かして覗き込む。
 * 水面より下（鯉・底）は奥へ、水面より上（蓮の花）は手前へ、本当の遠近で見える。
 */
internal class PondScene(seed: Int = 7) {

    private class Koi(
        val variety: Int, val length: Float, var x: Float, var y: Float, var z: Float, var heading: Float,
        val baseSpeed: Float, val seedX: Float, val seedY: Float, val w1: Float, val w2: Float, val p1: Float, val p2: Float,
    ) {
        var speed = baseSpeed
        var turn = 0f
        var phase = 0f
        var amp = 0.035f
        var bend = 0f
        var pitch = 0f
        var roll = 0f
        var targetZ = z
        var nextDepth = 0f
        var flap = 0f
    }

    private class Leaf(val x: Float, val y: Float, val z: Float, val radius: Float, val rot: Float, val cup: Boolean, val seed: Float)

    private val rnd = Random(seed)
    var time = 0f
        private set

    private var halfH = 108f
    private val kois = listOf(
        Koi(0, 56f, -8f, -20f, -14f, 0.5f, 4.6f, 3.1f, 7.7f, 0.07f, 0.13f, 1.0f, 4.0f),
        Koi(1, 47f, 14f, 35f, -24f, 3.6f, 4.0f, 0f, 0f, 0.09f, 0.16f, 2.5f, 0.3f),
    )

    private val leaves = ArrayList<Leaf>()
    private val flowerPos = floatArrayOf(25f, 62f, 13f)
    private val budPos = floatArrayOf(38f, 80f, 18f)

    init {
        kois.forEach { it.nextDepth = 10f + rnd.nextFloat() * 10f }
    }

    private var layoutAspect = 0f

    /** 傾きがこれまでと変わり、底の焼き込み範囲が変わったら true（描画側で焼き直す） */
    var layoutVersion = 0
        private set

    private fun layout(aspect: Float) {
        if (aspect == layoutAspect) return
        layoutAspect = aspect
        layoutVersion++
        halfH = 50f * aspect
        val hy = halfH
        leaves.clear()
        // 浮き葉
        leaves += Leaf(37f, hy * 0.38f, 0.25f, 15f, 0.4f, false, 1.3f)
        leaves += Leaf(-33f, -hy * 0.66f, 0.25f, 19f, 2.1f, false, 2.7f)
        leaves += Leaf(-43f, -hy * 0.42f, 0.25f, 11f, 4.0f, false, 4.1f)
        leaves += Leaf(-38f, hy * 0.90f, 0.25f, 13f, 5.0f, false, 5.9f)
        // 立ち葉（茎で水面から持ち上がる）
        leaves += Leaf(4f, hy * 0.80f, 5.5f, 16f, 1.0f, true, 7.3f)
        flowerPos[0] = 24f; flowerPos[1] = hy * 0.60f
        budPos[0] = 36f; budPos[1] = hy * 0.80f
    }

    // ---- 調整用 ----
    /** 鯉の体の長さの倍率（太さはそのままで、頭から尾まで体の向きにだけ伸ばす） */
    private val koiStretch = 1.2f

    private val eyeHeight = 110f
    private val maxEyeShift = 68f
    private val floorZ = -60f
    private val lightDir = normalize(floatArrayOf(-0.35f, 0.45f, 1f))
    private val waterColor = floatArrayOf(0.045f, 0.105f, 0.092f)

    fun update(dt: Float) {
        time += dt
        for (k in kois) updateKoi(k, dt)
    }

    private fun updateKoi(k: Koi, dt: Float) {
        val len = k.length * koiStretch
        val boundX = 50f - len * 0.35f
        val boundY = halfH - len * 0.45f
        var desired = (sin(time * k.w1 + k.p1) * 0.6f + sin(time * k.w2 + k.p2) * 0.4f) * 0.22f
        // 画面内にとどまる
        val nx = k.x / boundX
        val ny = k.y / boundY
        val r = sqrt(nx * nx + ny * ny)
        val edge = ((r - 0.6f) / 0.4f).coerceIn(0f, 1f)
        if (edge > 0f) desired += wrap(atan2(-k.y, -k.x) - k.heading) * edge * 0.9f
        // 仲間と重ならない
        for (o in kois) {
            if (o === k) continue
            val dx = o.x - k.x
            val dy = o.y - k.y
            val d = hypot(dx, dy)
            val minD = (k.length + o.length) * koiStretch * 0.55f
            if (d < minD && abs(o.z - k.z) < 9f) desired += wrap(atan2(-dy, -dx) - k.heading) * (1f - d / minD) * 0.6f
        }
        desired = desired.coerceIn(-0.45f, 0.45f)
        k.turn += (desired - k.turn) * (dt * 0.7f).coerceAtMost(1f)
        k.heading += k.turn * dt
        k.x += cos(k.heading) * k.speed * dt
        k.y += sin(k.heading) * k.speed * dt

        if (time > k.nextDepth) {
            k.targetZ = -9f - rnd.nextFloat() * 17f
            k.nextDepth = time + 14f + rnd.nextFloat() * 14f
        }
        val vz = (k.targetZ - k.z) * 0.12f
        k.z += vz * dt
        k.pitch += (-atan(vz / k.speed) * 0.8f - k.pitch) * (dt * 1.5f).coerceAtMost(1f)
        k.roll += (-k.turn * 0.45f - k.roll) * (dt * 1.2f).coerceAtMost(1f)

        k.phase += dt * (2.2f + k.speed / k.length * 9f)
        k.amp = 0.032f + abs(k.turn) * 0.04f
        k.bend += (k.turn * 0.22f - k.bend) * (dt * 1.5f).coerceAtMost(1f)
        k.flap += dt * 1.1f
    }

    /**
     * 描画命令を組み立てる。tiltX/Y は -1..1、aspect = 画面の高さ/幅。
     */
    fun frame(tiltX: Float, tiltY: Float, aspect: Float): Frame {
        layout(aspect)
        val f = Frame()
        val ex = -tiltX * maxEyeShift
        val ey = tiltY * maxEyeShift
        val d = eyeHeight
        val n = 20f
        val far = 400f
        val view = Mat4.translate(-ex, -ey, -d)
        val proj = Mat4.frustum((-50f - ex) * n / d, (50f - ex) * n / d, (-halfH - ey) * n / d, (halfH - ey) * n / d, n, far)
        val viewProj = Mat4.mul(proj, view)

        // 底の範囲（最も傾けた時も画面を覆う大きさ）
        val sFloor = d / (d - floorZ)
        val fx = 50f / sFloor + maxEyeShift * (1f / sFloor - 1f) + 4f
        val fy = halfH / sFloor + maxEyeShift * (1f / sFloor - 1f) + 4f
        val shadowRect = floatArrayOf(-fx, -fy, fx * 2f, fy * 2f)

        f.globals["uViewProj"] = viewProj
        f.globals["uEye"] = floatArrayOf(ex, ey, d)
        f.globals["uLightDir"] = lightDir
        f.globals["uWaterColor"] = waterColor
        f.globals["uFogDensity"] = floatArrayOf(0.0115f)
        f.globals["uFloorZ"] = floatArrayOf(floorZ)
        f.globals["uShadowRect"] = shadowRect
        f.globals["uTime"] = floatArrayOf(time % 1000f)
        f.globals["uAspect"] = floatArrayOf(aspect)
        f.globals["uTilt"] = floatArrayOf(tiltX, tiltY)
        f.globals["uKoiStretch"] = floatArrayOf(koiStretch)
        waterColor.copyInto(f.clearColor)

        val main = f.mainCalls
        val shadow = f.shadowCalls

        // 底
        f.bakeCalls += DrawCall("floorBake", PondMeshes.SCREEN).apply { depthTest = false; depthWrite = false }
        main += DrawCall("floor", PondMeshes.FLOOR).m("uModel", Mat4.mul(Mat4.translate(0f, 0f, floorZ), Mat4.scale(fx, fy, 1f)))

        // 茎（水中部分）
        val stems = ArrayList<Pair<FloatArray, FloatArray>>() // base → top, radius in [0] of extra list
        val stemRadius = ArrayList<Float>()
        fun addStem(top: FloatArray, lean: Float, r: Float) {
            val base = floatArrayOf(top[0] + lean, top[1] - lean * 0.6f, floorZ)
            stems += base to top
            stemRadius += r
        }
        for (l in leaves) addStem(floatArrayOf(l.x, l.y, l.z - 0.2f), if (l.cup) -2f else 3f, if (l.cup) 0.75f else 0.55f)
        val sway = sin(time * 0.35f) * 0.03f
        val flowerTop = floatArrayOf(flowerPos[0], flowerPos[1], flowerPos[2] - 1f)
        addStem(flowerTop, -1.5f, 0.8f)
        addStem(floatArrayOf(budPos[0], budPos[1], budPos[2] - 2f), 1f, 0.6f)
        for ((i, s) in stems.withIndex()) {
            val (base, top) = s
            val t0 = (0f - base[2]) / (top[2] - base[2])
            val surf = floatArrayOf(base[0] + (top[0] - base[0]) * t0, base[1] + (top[1] - base[1]) * t0, 0f)
            main += stemCall(base, surf, stemRadius[i])
            shadow += stemShadow(base, top, stemRadius[i])
        }

        // 鯉（深い順）
        val sorted = kois.sortedBy { it.z }
        for (k in sorted) {
            val model = koiModel(k)
            fun koiCall(prog: String, mesh: String) = DrawCall(prog, mesh).m("uModel", model)
                .u("uPhase", k.phase).u("uAmp", k.amp).u("uBend", k.bend).u("uFlapPhase", k.flap)
            main += koiCall("koi", PondMeshes.KOI_BODY).u("uIsFin", 0f).u("uVariety", k.variety.toFloat())
                .u("uSeed", k.seedX, k.seedY).u("uPatternBias", 0f)
            shadow += koiCall("shadowKoi", PondMeshes.KOI_BODY).u("uIsFin", 0f).u("uShadowAlpha", 0.55f)
            shadow += koiCall("shadowKoi", PondMeshes.KOI_FINS).u("uIsFin", 1f).u("uShadowAlpha", 0.18f)
        }
        for (k in sorted) {
            val model = koiModel(k)
            val finColor = if (k.variety == 0) floatArrayOf(0.95f, 0.95f, 0.96f) else floatArrayOf(1.0f, 0.72f, 0.22f)
            main += DrawCall("fin", PondMeshes.KOI_FINS).m("uModel", model)
                .u("uPhase", k.phase).u("uAmp", k.amp).u("uBend", k.bend).u("uFlapPhase", k.flap).u("uIsFin", 1f)
                .u("uFinColor", *finColor).u("uFinAlpha", if (k.variety == 0) 0.78f else 0.80f)
                .apply { blend = true; depthWrite = false }
        }

        // 水面の映り込み
        main += DrawCall("water", PondMeshes.SCREEN).u("uMode", 0f).apply { blend = true; depthTest = false; depthWrite = false }

        // 茎（水上部分）
        for ((i, s) in stems.withIndex()) {
            val (base, top) = s
            if (top[2] <= 0.3f) continue
            val t0 = (0f - base[2]) / (top[2] - base[2])
            val surf = floatArrayOf(base[0] + (top[0] - base[0]) * t0, base[1] + (top[1] - base[1]) * t0, 0f)
            main += stemCall(surf, top, stemRadius[i])
        }

        // 葉
        for (l in leaves) {
            val model = Mat4.mul(Mat4.translate(l.x, l.y, l.z), Mat4.rotZ(l.rot), Mat4.scale(l.radius))
            val mesh = if (l.cup) PondMeshes.LEAF_CUP else PondMeshes.LEAF_FLAT
            main += DrawCall("leaf", mesh).m("uModel", model).u("uLeafSeed", l.seed).u("uCup", if (l.cup) 1f else 0f)
            shadow += DrawCall("shadowStatic", mesh).m("uModel", model).u("uShadowAlpha", 0.7f)
        }

        // 蓮の花
        val flowerBase = Mat4.mul(
            Mat4.translate(flowerPos[0], flowerPos[1], flowerPos[2]),
            Mat4.rotX(sway), Mat4.rotY(sway * 0.7f), Mat4.scale(11.5f),
        )
        addFlower(main, shadow, flowerBase, open = true)
        val budBase = Mat4.mul(
            Mat4.translate(budPos[0], budPos[1], budPos[2]), Mat4.rotY(-0.25f + sway), Mat4.rotX(0.15f), Mat4.scale(6.0f),
        )
        addFlower(main, shadow, budBase, open = false)

        // 周辺減光
        main += DrawCall("water", PondMeshes.SCREEN).u("uMode", 1f).apply { blend = true; depthTest = false; depthWrite = false }
        return f
    }

    private fun koiModel(k: Koi) = Mat4.mul(
        Mat4.translate(k.x, k.y, k.z), Mat4.rotZ(k.heading), Mat4.rotX(k.roll), Mat4.rotY(k.pitch), Mat4.scale(k.length),
    )

    private fun addFlower(main: MutableList<DrawCall>, shadow: MutableList<DrawCall>, base: FloatArray, open: Boolean) {
        val r = Random(if (open) 21 else 33)
        // (枚数, 長さ, 開き角度[度], 回転オフセット[度], 根元の半径)
        val rings = if (open) listOf(
            floatArrayOf(7f, 1.0f, 24f, 0f, 0.16f),
            floatArrayOf(7f, 0.92f, 44f, 25.7f, 0.15f),
            floatArrayOf(5f, 0.80f, 60f, 12f, 0.17f),
        ) else listOf(
            floatArrayOf(5f, 1.0f, 80f, 0f, 0.05f),
            floatArrayOf(4f, 0.9f, 84f, 36f, 0.03f),
        )
        var seed = 0f
        for (ring in rings) {
            val count = ring[0].toInt()
            for (i in 0 until count) {
                val ang = ((ring[3] + i * 360f / count) * PI / 180f).toFloat() + (r.nextFloat() - 0.5f) * 0.12f
                val openA = ((ring[2] + (r.nextFloat() - 0.5f) * 8f) * PI / 180f).toFloat()
                val len = ring[1] * (0.94f + r.nextFloat() * 0.1f)
                val model = Mat4.mul(
                    base, Mat4.rotZ(ang), Mat4.translate(ring[4], 0f, 0f), Mat4.rotY(-openA),
                    Mat4.rotX((r.nextFloat() - 0.5f) * 0.2f), Mat4.scale(len, len * if (open) 1f else 0.8f, len),
                )
                seed += 1.7f
                main += DrawCall("petal", PondMeshes.PETAL).m("uModel", model).u("uPetalSeed", seed)
                shadow += DrawCall("shadowStatic", PondMeshes.PETAL).m("uModel", model).u("uShadowAlpha", 0.35f)
            }
        }
        if (open) {
            main += DrawCall("pod", PondMeshes.POD).m("uModel", base).u("uPart", 0f)
            main += DrawCall("pod", PondMeshes.STAMENS).m("uModel", base).u("uPart", 1f).apply { blend = true; depthWrite = false }
        }
    }

    private fun stemFrame(a: FloatArray, b: FloatArray, r: Float): FloatArray {
        val dir = floatArrayOf(b[0] - a[0], b[1] - a[1], b[2] - a[2])
        val dn = normalize(dir)
        val ref = if (abs(dn[2]) < 0.9f) floatArrayOf(0f, 0f, 1f) else floatArrayOf(1f, 0f, 0f)
        val u = normalize(cross(dn, ref))
        val w = cross(dn, u)
        return Mat4.fromColumns(
            floatArrayOf(u[0] * r, u[1] * r, u[2] * r), floatArrayOf(w[0] * r, w[1] * r, w[2] * r), dir, a,
        )
    }

    private fun stemCall(a: FloatArray, b: FloatArray, r: Float) = DrawCall("stem", PondMeshes.STEM).m("uModel", stemFrame(a, b, r))
        .apply { blend = true }
    private fun stemShadow(a: FloatArray, b: FloatArray, r: Float) =
        DrawCall("shadowStatic", PondMeshes.STEM).m("uModel", stemFrame(a, b, r)).u("uShadowAlpha", 0.25f)

    private fun wrap(a: Float): Float {
        var x = a
        val tau = (2 * PI).toFloat()
        while (x > PI) x -= tau
        while (x < -PI) x += tau
        return x
    }

    private fun normalize(v: FloatArray): FloatArray {
        val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
    }

    private fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(
        a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0],
    )
}
