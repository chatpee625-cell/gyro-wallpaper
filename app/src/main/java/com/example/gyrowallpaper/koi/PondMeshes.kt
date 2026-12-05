package com.example.gyrowallpaper.koi

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 頂点 = 位置3 / 法線3 / uv2 / extra2 の 10 float */
internal class MeshData(val name: String, val vertices: FloatArray, val indices: ShortArray) {
    companion object { const val STRIDE = 10 }
}

private class MeshBuilder(val name: String) {
    private val v = ArrayList<Float>()
    private val idx = ArrayList<Short>()
    private var count = 0

    fun vertex(p: FloatArray, n: FloatArray, u: Float, w: Float, e0: Float = 0f, e1: Float = 0f): Int {
        v += p[0]; v += p[1]; v += p[2]; v += n[0]; v += n[1]; v += n[2]; v += u; v += w; v += e0; v += e1
        return count++
    }

    fun tri(a: Int, b: Int, c: Int) { idx += a.toShort(); idx += b.toShort(); idx += c.toShort() }

    /**
     * パラメトリック面 (u: 0..1, v: 0..1)。法線は数値微分で cross(dP/du, dP/dv)。
     */
    fun surface(
        nu: Int, nv: Int,
        pos: (Float, Float) -> FloatArray,
        uv: (Float, Float) -> FloatArray,
        extra: (Float, Float) -> FloatArray = { _, _ -> floatArrayOf(0f, 0f) },
        fallbackNormal: FloatArray = floatArrayOf(0f, 0f, 1f),
    ) {
        val base = count
        val eps = 1e-3f
        for (i in 0..nu) for (j in 0..nv) {
            val u = i / nu.toFloat()
            val w = j / nv.toFloat()
            val p = pos(u, w)
            val u0 = (u - eps).coerceAtLeast(0f); val u1 = (u + eps).coerceAtMost(1f)
            val w0 = (w - eps).coerceAtLeast(0f); val w1 = (w + eps).coerceAtMost(1f)
            val du = sub(pos(u1, w), pos(u0, w))
            val dv = sub(pos(u, w1), pos(u, w0))
            var n = cross(du, dv)
            val len = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            n = if (len < 1e-9f) fallbackNormal else floatArrayOf(n[0] / len, n[1] / len, n[2] / len)
            val t = uv(u, w)
            val e = extra(u, w)
            vertex(p, n, t[0], t[1], e[0], e[1])
        }
        val row = nv + 1
        for (i in 0 until nu) for (j in 0 until nv) {
            val a = base + i * row + j
            val b = a + row
            tri(a, b, a + 1)
            tri(a + 1, b, b + 1)
        }
    }

    fun build() = MeshData(name, v.toFloatArray(), idx.toShortArray())

    private fun sub(a: FloatArray, b: FloatArray) = floatArrayOf(a[0] - b[0], a[1] - b[1], a[2] - b[2])
    private fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(
        a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0],
    )
}

private fun f3(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)
private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
private const val TAU = (2.0 * PI).toFloat()

/**
 * 鯉の形。全長 1（鼻先 x=+0.5、尾びれ先 x≈-0.52）、y=左右、z=上下。
 * 体は s=0（尾の付け根）〜1（鼻先）。
 */
internal object KoiShape {
    const val BODY_START = -0.30f
    const val BODY_LEN = 0.80f

    fun x(s: Float) = BODY_START + BODY_LEN * s

    // 実物の鯉を上・横から見た輪郭（最大値に対する比）。s=0 尾の付け根 → 1 鼻先
    private val profS = floatArrayOf(0f, 0.08f, 0.2f, 0.35f, 0.5f, 0.62f, 0.72f, 0.82f, 0.9f, 0.95f, 0.98f, 0.995f, 1f)
    private val profW = floatArrayOf(0.20f, 0.27f, 0.45f, 0.70f, 0.90f, 1.0f, 0.98f, 0.88f, 0.72f, 0.55f, 0.38f, 0.20f, 0f)
    private val profH = floatArrayOf(0.26f, 0.34f, 0.54f, 0.78f, 0.95f, 1.0f, 0.96f, 0.84f, 0.68f, 0.52f, 0.36f, 0.19f, 0f)

    private fun interp(table: FloatArray, s: Float): Float {
        val x = s.coerceIn(0f, 1f)
        var i = 0
        while (i < profS.size - 2 && x > profS[i + 1]) i++
        val t = (x - profS[i]) / (profS[i + 1] - profS[i])
        val k = t * t * (3f - 2f * t)
        return table[i] + (table[i + 1] - table[i]) * (0.5f * t + 0.5f * k)
    }

    /** 尾の付け根を閉じる */
    private fun close(s: Float) = if (s >= 0.02f) 1f else sqrt(s / 0.02f)

    /** 体の半幅（左右） */
    fun halfWidth(s: Float) = 0.118f * interp(profW, s) * close(s)

    /** 体の半高（上下）。鯉は横幅より体高がある */
    fun halfHeight(s: Float) = 0.128f * interp(profH, s) * close(s)

    private fun rise(s: Float) = interp(profH, s)

    /** 断面中心の高さ（背がわずかに盛り上がる） */
    fun centerZ(s: Float) = 0.010f * rise(s) - 0.006f * smooth(0.8f, 1f, s)

    fun bodyPoint(s: Float, theta: Float): FloatArray {
        val hw = halfWidth(s)
        val hh = halfHeight(s)
        val c = cos(theta)
        val belly = if (c < 0f) 0.90f else 1f
        return f3(x(s), hw * sin(theta), centerZ(s) + hh * c * belly)
    }
}

internal object PondMeshes {
    const val KOI_BODY = "koiBody"
    const val KOI_FINS = "koiFins"
    const val LEAF_FLAT = "leafFlat"
    const val LEAF_CUP = "leafCup"
    const val PETAL = "petal"
    const val POD = "pod"
    const val STAMENS = "stamens"
    const val STEM = "stem"
    const val FLOOR = "floor"
    const val SCREEN = "screen"

    fun all(): List<MeshData> = listOf(
        koiBody(), koiFins(), leaf(LEAF_FLAT, 0.035f, 0.025f), leaf(LEAF_CUP, 0.30f, 0.06f),
        petal(), pod(), stamens(), stem(), floor(), screen(),
    )

    /** 体：uv = (s, a)  a は背中 0・左右 ±0.5・腹 ±1 */
    private fun koiBody(): MeshData {
        val b = MeshBuilder(KOI_BODY)
        b.surface(
            72, 40,
            pos = { u, w -> KoiShape.bodyPoint(u, -PI.toFloat() + TAU * w) },
            uv = { u, w -> floatArrayOf(u, -1f + 2f * w) },
            fallbackNormal = f3(1f, 0f, 0f),
        )
        return b.build()
    }

    /**
     * ひれ：uv = (根元0〜先端1, 横方向0〜1)、extra = (羽ばたきの重み, 左右 ±1)
     */
    private fun koiFins(): MeshData {
        val b = MeshBuilder(KOI_FINS)

        // 胸びれ・腹びれ（左右）
        fun paddle(s: Float, side: Float, radius: Float, dirAngle: Float, spread: Float, droop: Float, attachDown: Float, flap: Float) {
            val bx = KoiShape.x(s)
            val by = KoiShape.halfWidth(s) * 0.72f * side
            val bz = KoiShape.centerZ(s) - KoiShape.halfHeight(s) * attachDown
            b.surface(8, 16,
                pos = { r, phi ->
                    val ang = (dirAngle + (phi - 0.5f) * spread) * side
                    val shape = 0.72f + 0.28f * sin(PI.toFloat() * phi).pow(0.6f)
                    val rad = radius * r * shape
                    val baseOff = (phi - 0.5f) * 0.045f
                    f3(bx + baseOff + cos(ang) * rad, by + sin(ang) * rad, bz - droop * rad - 0.25f * rad * r * r * 0.2f)
                },
                uv = { r, phi -> floatArrayOf(r, phi) },
                extra = { r, _ -> floatArrayOf(r * flap, side) },
            )
        }
        val back = (PI * 0.68).toFloat()
        for (side in floatArrayOf(1f, -1f)) {
            paddle(0.70f, side, 0.215f, back, 1.6f, 0.30f, 0.55f, 1f)
            paddle(0.43f, side, 0.10f, (PI * 0.75).toFloat(), 1.2f, 0.40f, 0.72f, 0.5f)
        }

        // 背びれ（縦）
        val dFront = 0.64f
        val dBack = 0.30f
        b.surface(16, 6,
            pos = { u, h ->
                val s = dFront + (dBack - dFront) * u
                val height = 0.062f * sin(PI.toFloat() * u.pow(0.55f)).pow(0.5f) * (1f - 0.35f * u)
                val top = KoiShape.centerZ(s) + KoiShape.halfHeight(s) * 0.97f
                f3(KoiShape.x(s) - height * 0.55f * h, 0f, top + height * h)
            },
            uv = { u, h -> floatArrayOf(h, u) },
            extra = { _, _ -> floatArrayOf(0f, 2f) },
            fallbackNormal = f3(0f, 1f, 0f),
        )
        // 尻びれ（下）
        b.surface(8, 4,
            pos = { u, h ->
                val s = 0.17f - 0.12f * u
                val height = 0.045f * sin(PI.toFloat() * u.pow(0.7f)).pow(0.6f)
                val bottom = KoiShape.centerZ(s) - KoiShape.halfHeight(s) * 0.88f
                f3(KoiShape.x(s) - height * 0.5f * h, 0f, bottom - height * h)
            },
            uv = { u, h -> floatArrayOf(h, u) },
            fallbackNormal = f3(0f, 1f, 0f),
        )
        // 尾びれ（二股）。鯉の尾は広くしなやかなので、上からも扇形に見えるよう少し寝かせる
        val x0 = KoiShape.x(0.02f)
        val z0 = KoiShape.centerZ(0f)
        val lay = 0.95f
        b.surface(12, 16,
            pos = { u, w ->
                val v = -1f + 2f * w
                val len = 0.17f + 0.09f * abs(v).pow(1.3f)
                val half = 0.030f + 0.13f * u.pow(0.9f)
                f3(x0 - len * u, v * half * sin(lay), z0 + v * half * cos(lay) - 0.01f * u)
            },
            uv = { u, w -> floatArrayOf(u, w) },
            fallbackNormal = f3(0f, 1f, 0f),
        )
        return b.build()
    }

    /** 蓮の葉：半径1、uv = (r, φ)、extra = (x, y) */
    private fun leaf(name: String, cup: Float, wave: Float): MeshData {
        val b = MeshBuilder(name)
        b.surface(18, 72,
            pos = { r, phi ->
                val a = phi * TAU
                val edge = 1f + 0.025f * sin(a * 7f + 1.3f) + 0.015f * sin(a * 13f)
                val rr = r * edge
                val z = cup * r * r + wave * r.pow(3) * sin(a * 5f + 0.7f)
                f3(rr * cos(a), rr * sin(a), z)
            },
            uv = { r, phi -> floatArrayOf(r, phi) },
            extra = { r, phi -> floatArrayOf(r * cos(phi * TAU), r * sin(phi * TAU)) },
        )
        return b.build()
    }

    /** 花びら：+x 方向に長さ1。uv = (根元0〜先端1, 横 -1〜1) */
    private fun petal(): MeshData {
        val b = MeshBuilder(PETAL)
        b.surface(18, 12,
            pos = { u, w ->
                val v = -1f + 2f * w
                val width = 0.46f * sin(PI.toFloat() * u.pow(0.9f)).pow(0.55f) + 0.05f * (1f - u)
                val z = 0.24f * v * v * width / 0.46f + 0.12f * u * u
                f3(u, v * width, z)
            },
            uv = { u, w -> floatArrayOf(u, -1f + 2f * w) },
        )
        return b.build()
    }

    /** 花托（はちす）：側面 uv.x=0..1、上面 uv.x=2+r。extra = 上面の (x, y) */
    private fun pod(): MeshData {
        val b = MeshBuilder(POD)
        b.surface(4, 24,
            pos = { u, w ->
                val a = w * TAU
                val r = 0.12f + 0.10f * u
                f3(r * cos(a), r * sin(a), 0.18f * u)
            },
            uv = { u, w -> floatArrayOf(u, w) },
        )
        b.surface(6, 24,
            pos = { r, w ->
                val a = w * TAU
                f3(0.22f * r * cos(a), 0.22f * r * sin(a), 0.18f + 0.015f * (1f - r * r))
            },
            uv = { r, w -> floatArrayOf(2f + r, w) },
            extra = { r, w -> floatArrayOf(0.22f * r * cos(w * TAU), 0.22f * r * sin(w * TAU)) },
        )
        return b.build()
    }

    /** おしべの輪（櫛状の透明テクスチャで描く） */
    private fun stamens(): MeshData {
        val b = MeshBuilder(STAMENS)
        b.surface(4, 96,
            pos = { u, w ->
                val a = w * TAU
                val r = 0.20f + 0.24f * u
                f3(r * cos(a), r * sin(a), 0.05f + 0.16f * u - 0.05f * u * u)
            },
            uv = { u, w -> floatArrayOf(u, w) },
        )
        return b.build()
    }

    /** 茎：半径1・長さ1（z 方向） */
    private fun stem(): MeshData {
        val b = MeshBuilder(STEM)
        b.surface(2, 12,
            pos = { u, w -> f3(cos(w * TAU), sin(w * TAU), u) },
            uv = { u, w -> floatArrayOf(u, w) },
        )
        return b.build()
    }

    private fun floor(): MeshData {
        val b = MeshBuilder(FLOOR)
        b.surface(1, 1, pos = { u, w -> f3(-1f + 2f * u, -1f + 2f * w, 0f) }, uv = { u, w -> floatArrayOf(u, w) })
        return b.build()
    }

    private fun screen(): MeshData {
        val b = MeshBuilder(SCREEN)
        b.surface(1, 1, pos = { u, w -> f3(-1f + 2f * u, -1f + 2f * w, 0f) }, uv = { u, w -> floatArrayOf(u, w) })
        return b.build()
    }
}
