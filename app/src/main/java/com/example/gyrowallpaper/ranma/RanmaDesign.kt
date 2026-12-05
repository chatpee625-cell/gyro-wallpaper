package com.example.gyrowallpaper.ranma

import com.example.gyrowallpaper.ranma.RanmaCarving.BlobKind
import com.example.gyrowallpaper.ranma.RanmaCarving.Node
import com.example.gyrowallpaper.ranma.RanmaCarving.TubeKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 図案：雲間を昇る龍と宝珠。座標は (u, v) = パネル内の割合（左下 0,0 → 右上 1,1）、
 * 大きさはワールド単位（パネル幅 = 100）。
 */
internal object RanmaDesign {

    const val DEPTH_WORLD = 10f

    fun build(nx: Int, aspect: Float): RanmaCarving.Textures {
        val w = 100f
        val h = 100f * aspect
        val ny = (nx * aspect).toInt()
        val c = RanmaCarving(nx, ny, w, h)
        fun X(u: Float) = (u - 0.5f) * w
        fun Y(v: Float) = (v - 0.5f) * h

        c.frame(5.5f)

        // ---- 瑞雲（龍より奥）
        clouds(c, X(0.22f), Y(0.655f), 1.62f, 0.30f, false)
        clouds(c, X(0.86f), Y(0.475f), 1.50f, 0.28f, true)
        clouds(c, X(0.50f), Y(0.43f), 1.32f, 0.25f, false)
        clouds(c, X(0.15f), Y(0.245f), 1.56f, 0.30f, false)
        clouds(c, X(0.84f), Y(0.075f), 1.62f, 0.30f, true)
        clouds(c, X(0.40f), Y(0.94f), 1.44f, 0.28f, false)
        clouds(c, X(0.86f), Y(0.89f), 1.32f, 0.28f, true)
        clouds(c, X(0.50f), Y(0.20f), 1.20f, 0.26f, true)
        clouds(c, X(0.15f), Y(0.05f), 1.26f, 0.27f, false)
        clouds(c, X(0.12f), Y(0.80f), 1.08f, 0.27f, true)
        clouds(c, X(0.88f), Y(0.30f), 1.14f, 0.26f, false)
        clouds(c, X(0.30f), Y(0.56f), 0.96f, 0.24f, true)

        // ---- 波（画面下）
        waves(c, X(0f), Y(0f), w)

        // 隙間を埋める小さな雲
        clouds(c, X(0.62f), Y(0.70f), 0.55f, 0.22f, true)
        clouds(c, X(0.06f), Y(0.44f), 0.70f, 0.24f, false)
        clouds(c, X(0.95f), Y(0.19f), 0.60f, 0.22f, true)
        clouds(c, X(0.66f), Y(0.955f), 0.65f, 0.22f, false)
        clouds(c, X(0.96f), Y(0.72f), 0.60f, 0.22f, true)
        clouds(c, X(0.40f), Y(0.78f), 0.55f, 0.22f, false)
        clouds(c, X(0.08f), Y(0.62f), 0.75f, 0.20f, true)
        clouds(c, X(0.62f), Y(0.50f), 0.70f, 0.20f, false)
        clouds(c, X(0.30f), Y(0.70f), 0.60f, 0.20f, true)
        clouds(c, X(0.92f), Y(0.40f), 0.70f, 0.20f, false)
        clouds(c, X(0.50f), Y(0.27f), 0.75f, 0.20f, false)
        clouds(c, X(0.08f), Y(0.33f), 0.65f, 0.20f, true)
        clouds(c, X(0.30f), Y(0.86f), 0.60f, 0.20f, false)
        clouds(c, X(0.70f), Y(0.83f), 0.55f, 0.20f, true)
        clouds(c, X(0.96f), Y(0.56f), 0.55f, 0.20f, false)

        // ---- 胴（首から尾へ）
        val spine = listOf(
            floatArrayOf(0.53f, 0.805f, 4.2f, 0.36f),
            floatArrayOf(0.60f, 0.77f, 4.9f, 0.50f),
            floatArrayOf(0.71f, 0.735f, 5.8f, 0.62f),
            floatArrayOf(0.80f, 0.655f, 6.6f, 0.60f),
            floatArrayOf(0.70f, 0.575f, 7.2f, 0.55f),
            floatArrayOf(0.46f, 0.545f, 7.5f, 0.50f),
            floatArrayOf(0.25f, 0.48f, 7.5f, 0.53f),
            floatArrayOf(0.22f, 0.395f, 7.2f, 0.58f),
            floatArrayOf(0.37f, 0.335f, 7.0f, 0.62f),
            floatArrayOf(0.62f, 0.315f, 6.5f, 0.58f),
            floatArrayOf(0.79f, 0.255f, 5.8f, 0.53f),
            floatArrayOf(0.77f, 0.17f, 4.8f, 0.49f),
            floatArrayOf(0.59f, 0.12f, 3.8f, 0.50f),
            floatArrayOf(0.41f, 0.105f, 2.8f, 0.52f),
            floatArrayOf(0.30f, 0.14f, 1.8f, 0.55f),
            floatArrayOf(0.285f, 0.19f, 0.8f, 0.56f),
        ).map { floatArrayOf(X(it[0]), Y(it[1]), it[2], it[3]) }
        val body = spline(spine, 0.7f)

        // 脚（胴より先に：胴が上に重なる）
        // 脚：肩の位置（胴の割合）、肘・手首へのずれ（ワールド単位）、爪の向き
        leg(c, body, 0.07f, floatArrayOf(9f, 6f), floatArrayOf(2f, 8f), 1.3f, 0.70f, -1f)
        leg(c, body, 0.21f, floatArrayOf(9f, -2f), floatArrayOf(3f, -7f), -1.2f, 0.64f, 1f)
        leg(c, body, 0.52f, floatArrayOf(-9f, -3f), floatArrayOf(-2f, -8f), -2.0f, 0.62f, -1f)
        leg(c, body, 0.70f, floatArrayOf(4f, -9f), floatArrayOf(-5f, -5f), -2.6f, 0.62f, 1f)

        c.tube(body, TubeKind.BODY, relief = 0.062f, spikes = true)

        // 龍の手前にかかる雲（奥行きの重なり）
        clouds(c, X(0.30f), Y(0.36f), 0.85f, 0.80f, false)
        clouds(c, X(0.80f), Y(0.60f), 0.75f, 0.78f, true)

        // 尾の先の炎
        val tail = body.last()
        for (k in 0 until 5) {
            val a = (100f + k * 22f) * PI.toFloat() / 180f
            flame(c, tail.x, tail.y, a, 6f + k % 2 * 2f, 1.1f, 0.54f, if (k % 2 == 0) 1f else -1f)
        }

        // ---- 頭
        head(c, X(0.50f), Y(0.815f), (165f * PI / 180f).toFloat(), 1.42f)

        // ---- 宝珠
        pearl(c, X(0.17f), Y(0.875f), 5.2f)

        return c.finish(DEPTH_WORLD)
    }

    // ------------------------------------------------------------------

    /** Catmull-Rom で滑らかにし、間隔 step ごとの点にする */
    private fun spline(ctrl: List<FloatArray>, step: Float): List<Node> {
        val out = ArrayList<Node>()
        for (i in 0 until ctrl.size - 1) {
            val p0 = ctrl[(i - 1).coerceAtLeast(0)]
            val p1 = ctrl[i]
            val p2 = ctrl[i + 1]
            val p3 = ctrl[(i + 2).coerceAtMost(ctrl.size - 1)]
            val segLen = sqrt((p2[0] - p1[0]) * (p2[0] - p1[0]) + (p2[1] - p1[1]) * (p2[1] - p1[1]))
            val n = (segLen / step).toInt().coerceAtLeast(2)
            for (k in 0 until n) {
                val t = k / n.toFloat()
                val v = FloatArray(4) { d -> cr(p0[d], p1[d], p2[d], p3[d], t) }
                out += Node(v[0], v[1], v[2].coerceAtLeast(0.15f), v[3])
            }
        }
        val l = ctrl.last()
        out += Node(l[0], l[1], l[2], l[3])
        return out
    }

    private fun cr(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (2f * p1 + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 + (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
    }

    /** 点列（x, y）から太さ r0→r1・高さ z0→z1 の管 */
    private fun curve(c: RanmaCarving, pts: List<FloatArray>, r0: Float, r1: Float, z0: Float, z1: Float, kind: TubeKind, relief: Float = 0.045f) {
        val ctrl = pts.mapIndexed { i, p ->
            val t = i / (pts.size - 1f)
            floatArrayOf(p[0], p[1], r0 + (r1 - r0) * t, z0 + (z1 - z0) * t)
        }
        c.tube(spline(ctrl, 0.35f), kind, relief)
    }

    /** 炎・毛の房：根元 (x,y) から角度 a へ、S 字にうねる先細りの房 */
    private fun flame(c: RanmaCarving, x: Float, y: Float, a: Float, len: Float, r: Float, z: Float, bendSign: Float) {
        val pts = ArrayList<FloatArray>()
        for (k in 0..4) {
            val t = k / 4f
            val off = sin(t * PI.toFloat() * 1.3f) * len * 0.22f * bendSign
            val px = x + cos(a) * len * t - sin(a) * off
            val py = y + sin(a) * len * t + cos(a) * off
            pts += floatArrayOf(px, py)
        }
        curve(c, pts, r, 0.12f, z, z - 0.04f, TubeKind.STRAND)
    }

    private fun clouds(c: RanmaCarving, cx: Float, cy: Float, s: Float, z: Float, mirror: Boolean) {
        val m = if (mirror) -1f else 1f
        val lobes = listOf(
            floatArrayOf(0f, 0f, 6.2f), floatArrayOf(7.6f, 1.2f, 4.6f), floatArrayOf(-7.0f, 1.6f, 4.3f),
            floatArrayOf(2.6f, 5.6f, 3.9f), floatArrayOf(-2.6f, -4.3f, 3.3f), floatArrayOf(12.6f, -1.3f, 2.8f),
        )
        // 尾（流れる筋）
        curve(c, listOf(
            floatArrayOf(cx - m * 7f * s, cy - 3.5f * s), floatArrayOf(cx - m * 15f * s, cy - 7.5f * s),
            floatArrayOf(cx - m * 23f * s, cy - 6.5f * s), floatArrayOf(cx - m * 29f * s, cy - 3f * s),
        ), 2.6f * s, 0.4f, z - 0.02f, z - 0.06f, TubeKind.CLOUD_TAIL)
        for ((i, l) in lobes.withIndex()) {
            c.blob(cx + m * l[0] * s, cy + l[1] * s, l[2] * s, l[2] * s * 0.92f, 0f, z + 0.01f * i, 0.16f * l[2] / 6f + 0.06f,
                BlobKind.SPIRAL, turns = 1.4f, cw = if ((i % 2 == 0) == mirror) 1f else -1f)
        }
    }

    /** 画面下の荒波：重なるうねりの帯、巻き込む波頭、波の指先、飛沫の玉 */
    private fun waves(c: RanmaCarving, left: Float, bottom: Float, w: Float) {
        // うねりの帯（奥から手前へ 4 段）
        for (row in 0 until 4) {
            val y0 = bottom + 4f + row * 3.6f
            val pts = ArrayList<FloatArray>()
            var x = left - 4f
            while (x <= left + w + 4f) {
                pts += floatArrayOf(x, y0 + sin(x * 0.11f + row * 1.7f) * 2.2f + sin(x * 0.29f + row) * 0.8f)
                x += 4f
            }
            curve(c, pts, 2.6f, 2.6f, 0.30f + row * 0.03f, 0.30f + row * 0.03f, TubeKind.PLAIN, relief = 0.035f)
        }
        // 波頭
        val crests = listOf(
            floatArrayOf(12f, 19f, 1.0f, 1f), floatArrayOf(38f, 22f, 1.25f, 1f),
            floatArrayOf(66f, 18f, 0.95f, -1f), floatArrayOf(90f, 21f, 1.1f, -1f),
        )
        for (cr in crests) {
            val cx = left + cr[0]
            val cy = bottom + cr[1]
            val s = cr[2]
            val d = cr[3]
            val R = 5.2f * s
            val pts = ArrayList<FloatArray>()
            pts += floatArrayOf(cx - d * 2.4f * R, cy - 1.5f * R)
            pts += floatArrayOf(cx - d * 1.3f * R, cy - 0.4f * R)
            val n = 12
            for (k in 0..n) {
                val t = k / n.toFloat()
                val a = PI.toFloat() * (1f - 2.1f * t)
                val rr = R * (1f - 0.62f * t)
                pts += floatArrayOf(cx + d * cos(a) * rr, cy + sin(a) * rr)
            }
            curve(c, pts, 2.9f * s, 0.7f * s, 0.42f, 0.52f, TubeKind.PLAIN)
            // 渦の芯
            c.blob(cx + d * 0.6f * s, cy - 0.3f * s, 1.5f * s, 1.5f * s, 0f, 0.50f, 0.10f, BlobKind.SPIRAL, turns = 1.5f, cw = d)
            // 波の指（波頭から前へ垂れる爪）
            for (k in 0 until 4) {
                val a = (75f - k * 28f) * PI.toFloat() / 180f
                val bx = cx + d * cos(a) * R * 1.05f
                val by = cy + sin(a) * R * 1.05f
                val ang = if (d > 0) a - 0.9f else PI.toFloat() - a + 0.9f
                flame(c, bx, by, ang, 4.2f * s, 0.95f * s, 0.50f, -d)
            }
            // 飛沫
            for (k in 0 until 6) {
                val a = (100f - k * 32f) * PI.toFloat() / 180f
                val dist = R * (1.75f + 0.25f * (k % 2))
                val br = (1.3f - 0.12f * k) * s
                c.blob(cx + d * cos(a) * dist, cy + sin(a) * dist, br, br, 0f, 0.46f, 0.12f, BlobKind.DOME)
            }
        }
    }

    /** 脚：肩（胴上の位置 t）→ 肘 → 手首、手首から4本の爪 */
    private fun leg(c: RanmaCarving, body: List<Node>, t: Float, toElbow: FloatArray, toWrist: FloatArray, clawAngle: Float, z: Float, side: Float) {
        val sh = body[(t * (body.size - 1)).toInt()]
        val elbow = floatArrayOf(sh.x + toElbow[0], sh.y + toElbow[1])
        val wrist = floatArrayOf(elbow[0] + toWrist[0], elbow[1] + toWrist[1])
        // 肘の毛（腕より奥）
        for (k in 0 until 3) {
            val ba = atan2(elbow[1] - sh.y, elbow[0] - sh.x) + PI.toFloat() + side * (0.5f + k * 0.35f)
            flame(c, elbow[0], elbow[1], ba, 6.0f - k, 1.0f, z - 0.03f, side)
        }
        // 上腕：力こぶのふくらみ。前腕：手首へ締まる
        val mu = floatArrayOf((sh.x + elbow[0]) / 2, (sh.y + elbow[1]) / 2)
        val mf = floatArrayOf((elbow[0] + wrist[0]) / 2, (elbow[1] + wrist[1]) / 2)
        c.tube(spline(listOf(
            floatArrayOf(sh.x, sh.y, 3.4f, z),
            floatArrayOf(mu[0], mu[1], 3.9f, z + 0.03f),
            floatArrayOf(elbow[0], elbow[1], 2.9f, z + 0.05f),
        ), 0.3f), TubeKind.LIMB, 0.065f)
        c.tube(spline(listOf(
            floatArrayOf(elbow[0], elbow[1], 2.9f, z + 0.05f),
            floatArrayOf(mf[0], mf[1], 2.9f, z + 0.07f),
            floatArrayOf(wrist[0], wrist[1], 2.1f, z + 0.08f),
        ), 0.3f), TubeKind.LIMB, 0.065f)
        hand(c, wrist, clawAngle, z + 0.10f, side, 1.32f)
    }

    /**
     * 恐竜のような手：太い節くれだった指 3 本と、向かい合う親指。指先から鉤爪が大きく曲がる。
     * dirA = 指の向き、side = 握り込む向き（+1/-1）
     */
    private fun hand(c: RanmaCarving, w: FloatArray, dirA: Float, z: Float, side: Float, k: Float) {
        // 掌（甲）：ごつい盛り上がり
        c.blob(w[0] + cos(dirA) * 1.3f * k, w[1] + sin(dirA) * 1.3f * k, 2.9f * k, 2.4f * k, dirA, z, 0.14f, BlobKind.DOME)
        // 手首の骨の出っ張り
        c.blob(w[0] - sin(dirA) * side * 1.6f * k, w[1] + cos(dirA) * side * 1.6f * k, 1.0f * k, 0.9f * k, 0f, z + 0.06f, 0.08f, BlobKind.DOME)
        val fingers = listOf(
            floatArrayOf(-0.78f, 0.82f), floatArrayOf(-0.26f, 1.00f), floatArrayOf(0.26f, 0.94f), floatArrayOf(1.55f, 0.66f),
        )
        val segL = floatArrayOf(2.4f, 2.0f, 1.6f)
        val rads = floatArrayOf(1.30f, 1.12f, 0.95f)
        for ((idx, f) in fingers.withIndex()) {
            val thumb = idx == 3
            val curl = if (thumb) side else -side
            var a = dirA + f[0] * side
            var x = w[0] + cos(a) * 1.7f * k
            var y = w[1] + sin(a) * 1.7f * k
            val len = f[1] * k
            val zf = z + 0.05f
            val pts = mutableListOf(floatArrayOf(x, y, 1.35f * k * (if (thumb) 0.9f else 1f), zf))
            for (j in 0 until 3) {
                a += curl * (0.14f + 0.08f * j)
                val l = segL[j] * len
                // 節の間は細く、関節は太い
                pts += floatArrayOf(x + cos(a) * l * 0.5f, y + sin(a) * l * 0.5f, rads[j] * 0.78f * k, zf + 0.02f * j + 0.01f)
                x += cos(a) * l
                y += sin(a) * l
                pts += floatArrayOf(x, y, rads[j] * (if (j == 2) 0.92f else 1f) * k, zf + 0.02f * j + 0.03f)
            }
            c.tube(spline(pts, 0.2f), TubeKind.FINGER, 0.075f)
            // 鉤爪：指先から太く出て、鋭く曲がる
            val cp = ArrayList<FloatArray>()
            var ca = a
            var cx = x
            var cy = y
            val clawLen = (if (thumb) 4.2f else 5.8f) * k * f[1]
            val n = 6
            for (j in 0..n) {
                val tt = j / n.toFloat()
                cp += floatArrayOf(cx, cy, (1.02f * (1f - tt).pow(0.85f) + 0.05f) * k, zf + 0.12f - 0.05f * tt)
                ca += curl * 0.27f
                cx += cos(ca) * clawLen / n
                cy += sin(ca) * clawLen / n
            }
            c.tube(spline(cp, 0.15f), TubeKind.CLAW, 0.10f)
        }
    }

    /**
     * 頭。ローカル座標 x = 鼻先方向、y = 上。angle 方向を向き、左向きは上下が逆にならないよう反転する。
     */
    private fun head(c: RanmaCarving, hx: Float, hy: Float, angle: Float, s: Float) {
        val ca = cos(angle)
        val sa = sin(angle)
        val flip = if (ca < 0f) -1f else 1f
        fun P(lx: Float, ly: Float) = floatArrayOf(hx + (ca * lx - sa * ly * flip) * s, hy + (sa * lx + ca * ly * flip) * s)
        fun B(lx: Float, ly: Float, rx: Float, ry: Float, rotDeg: Float, base: Float, dome: Float, kind: BlobKind = BlobKind.DOME, turns: Float = 2f) {
            val p = P(lx, ly)
            val rot = angle + flip * rotDeg * PI.toFloat() / 180f
            c.blob(p[0], p[1], rx * s, ry * s, rot, base, dome, kind, turns)
        }
        fun T(pts: List<FloatArray>, r0: Float, r1: Float, z0: Float, z1: Float, kind: TubeKind = TubeKind.PLAIN) =
            curve(c, pts.map { P(it[0], it[1]) }, r0 * s, r1 * s, z0, z1, kind)
        fun pt(x: Float, y: Float) = floatArrayOf(x, y)
        /** 根元から房を描く：角度 a（度、ローカル）、長さ、太さ、うねり */
        fun tuft(x: Float, y: Float, aDeg: Float, len: Float, r: Float, z: Float, bend: Float) {
            val a = aDeg * PI.toFloat() / 180f
            val pts = (0..5).map { k ->
                val t = k / 5f
                val off = sin(t * PI.toFloat() * 1.2f) * len * 0.20f * bend + t * t * len * 0.25f * bend
                pt(x + cos(a) * len * t - sin(a) * off, y + sin(a) * len * t + cos(a) * off)
            }
            T(pts, r, 0.10f, z, z - 0.05f, TubeKind.STRAND)
        }

        // ---- たてがみ：後ろへ流れる細い房を重ねる（奥の段 → 手前の段）
        for (i in 0 until 22) {
            val row = i % 2
            val v = (i / 21f) * 2f - 1f
            val rx = -5.0f - row * 2.2f - (1f - v * v) * 1.5f
            val ry = v * 6.8f + 0.5f
            val len = 12f + (i * 7 % 5) * 1.8f
            tuft(rx, ry, 182f + v * 30f, len, 1.15f - row * 0.15f, 0.60f + row * 0.05f, if (i % 3 == 0) -1f else 1f)
        }
        // ---- 角：鹿角のように後ろへ伸び、枝分かれ
        T(listOf(pt(-1f, 6.5f), pt(-7f, 10.5f), pt(-14f, 11.5f), pt(-21f, 15.5f)), 1.7f, 0.45f, 0.86f, 0.80f)
        T(listOf(pt(-10f, 11.2f), pt(-12.5f, 15f), pt(-11.5f, 18f)), 0.8f, 0.28f, 0.84f, 0.80f)
        T(listOf(pt(-16f, 12.5f), pt(-19f, 11.5f), pt(-21.5f, 12.5f)), 0.6f, 0.22f, 0.82f, 0.80f)
        T(listOf(pt(-2.5f, 4.5f), pt(-9f, 7.5f), pt(-16f, 7f), pt(-22f, 9.5f)), 1.5f, 0.40f, 0.78f, 0.72f)

        // ---- 頬・あごの毛（櫛目の入った炎形の房）
        for (k in 0 until 6) {
            tuft(-5.0f + k * 0.7f, -4.0f - k * 0.75f, 196f + k * 9f, 8f + (k % 3) * 1.8f, 1.15f, 0.70f, if (k % 2 == 0) 1f else -1f)
        }

        // ---- 頭の本体（頭骨・鼻づら・鼻・口・あご・目を 1 つの彫りとして作る）
        val inv = 1f / s
        val pad = 25f * s
        c.stamp(hx - pad, hy - pad, hx + pad, hy + pad) { x, y ->
            val dx = (x - hx) * inv
            val dy = (y - hy) * inv
            val lx = ca * dx + sa * dy
            val ly = (-sa * dx + ca * dy) * flip
            sculptHead(lx, ly)
        }

        // ---- 眉の上の炎毛（後ろ上へ）
        for (k in 0 until 6) {
            tuft(0.0f + k * 1.6f, 9.6f - k * 0.45f, 148f - k * 5f, 6.5f + k * 0.5f, 1.05f, 0.94f, -1f)
        }
        // ---- ひげ（鼻の脇から長く）
        T(listOf(pt(16f, 6.2f), pt(14f, 11f), pt(7f, 14.5f), pt(-3f, 15f), pt(-10f, 19f), pt(-16f, 17.5f)), 0.75f, 0.16f, 0.97f, 0.86f)
        T(listOf(pt(15.5f, 1.4f), pt(20f, -3.5f), pt(18f, -10f), pt(10f, -14f), pt(3f, -18.5f), pt(1f, -25f)), 0.7f, 0.15f, 0.95f, 0.82f)
        // ---- あごひげ
        for (k in 0 until 7) {
            val x0 = 1f + k * 1.7f
            tuft(x0, -7.9f + k * 0.05f, 248f - k * 4f, 7.5f + (k % 3) * 1.6f, 1.05f, 0.70f, -1f)
        }
    }

    /**
     * 龍の頭の彫り（ローカル座標：x が鼻先方向、y が上）。高さ 0〜1、外は EMPTY。
     * ワニのような長く太い口吻、大きく開いた口と並ぶ牙、張り出した眉と眉間の皺を強く彫る。
     */
    private fun sculptHead(x: Float, y: Float): Float {
        val no = -5f
        fun fract(v: Float) = v - floor(v)
        fun smooth(e0: Float, e1: Float, v: Float): Float {
            val t = ((v - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
        fun groove(f: Float, w: Float): Float {
            val g = min(f, 1f - f)
            return exp(-(g / w) * (g / w))
        }
        fun ell(cx: Float, cy: Float, rx: Float, ry: Float, rotDeg: Float = 0f): Float {
            val r = rotDeg * PI.toFloat() / 180f
            val px = x - cx
            val py = y - cy
            val qx = (px * cos(r) + py * sin(r)) / rx
            val qy = (-px * sin(r) + py * cos(r)) / ry
            return qx * qx + qy * qy
        }
        fun dome(q2: Float, base: Float, d: Float) = if (q2 < 1f) base + d * sqrt(1f - q2) else no
        /** 線分 a→b、太さ ra→rb のカプセル。戻り値は (正規化距離², t) */
        fun cap(ax: Float, ay: Float, bx: Float, by: Float, ra: Float, rb: Float): FloatArray {
            val vx = bx - ax
            val vy = by - ay
            val t = (((x - ax) * vx + (y - ay) * vy) / (vx * vx + vy * vy)).coerceIn(0f, 1f)
            val px = x - (ax + vx * t)
            val py = y - (ay + vy * t)
            val r = ra + (rb - ra) * t
            return floatArrayOf((px * px + py * py) / (r * r), t)
        }
        fun smax(a: Float, b: Float, k: Float): Float {
            val hh = (0.5f + 0.5f * (a - b) / k).coerceIn(0f, 1f)
            return b + (a - b) * hh + k * hh * (1f - hh)
        }
        /** 円錐形の牙：根元 (bx,by) から向き (dx,dy) へ長さ L、根元の半幅 W、高さ z */
        fun tooth(bx: Float, by: Float, dx: Float, dy: Float, len: Float, wid: Float, z: Float): Float {
            val u = (x - bx) * dx + (y - by) * dy
            if (u < -0.4f || u > len) return no
            val v = -(x - bx) * dy + (y - by) * dx
            val tt = max(u, 0f) / len
            val w = wid * (1f - tt).pow(0.85f) + 0.02f
            if (abs(v) >= w) return no
            val q = v / w
            return z + 0.075f * sqrt(1f - q * q) * (1f - 0.35f * tt) - 0.05f * tt - 0.012f * exp(-((abs(q) - 0.5f) / 0.15f).let { it * it })
        }

        // ---- 大きな塊：頭骨、長く太い口吻、顎の筋肉、鼻の瘤
        var m = dome(ell(-2.2f, 2.8f, 7.0f, 6.6f), 0.54f, 0.32f)
        val sn = cap(0.5f, 3.0f, 15.2f, 2.8f, 4.7f, 2.9f)
        val snout = if (sn[0] < 1f) 0.56f + 0.32f * sqrt(1f - sn[0]) * (1f - 0.10f * sn[1]) else no
        m = smax(m, snout, 0.07f)
        val cheekQ = ell(-1.2f, -2.4f, 5.0f, 4.6f, 12f)
        m = smax(m, dome(cheekQ, 0.58f, 0.34f), 0.05f)
        m = smax(m, dome(ell(16.4f, 4.3f, 2.8f, 2.7f, 15f), 0.72f, 0.28f), 0.05f)
        if (m < 0f) m = no

        if (m > 0f) {
            // 口吻の上の骨板（ワニの背のような粒の列）
            for (k in 0 until 8) {
                val bx = 2.8f + k * 1.6f
                val r = 4.7f - 1.8f * (bx - 0.5f) / 14.7f
                val by = 3.0f - 0.2f * (bx - 0.5f) / 14.7f + r * 0.72f
                val q = ell(bx, by, 0.80f, 0.62f, -10f)
                if (q < 1f) m += 0.040f * sqrt(1f - q)
                val q2 = ell(bx + 0.8f, by - 1.6f, 0.65f, 0.5f, -10f)
                if (q2 < 1f) m += 0.028f * sqrt(1f - q2)
            }
            // 鼻筋の皺：唸るように盛り上がる横向きの畝
            val rx = x + 0.13f * (y - 5.5f) * (y - 5.5f)
            if (rx > 8.5f && rx < 14.8f && y > 2.6f) {
                val f = (rx - 8.5f) / (1.2f + 0.06f * (rx - 8.5f))
                val ph = fract(f)
                val ridge = sin(ph * PI.toFloat())
                val w = smooth(2.6f, 4.0f, y) * smooth(8.5f, 9.3f, rx) * (1f - smooth(13.6f, 14.8f, rx))
                m += 0.10f * w * (ridge * ridge - 0.45f)
            }
            // 頬（顎の筋肉）の輪郭を深く切って筋肉を際立たせる
            val cq = sqrt(cheekQ)
            m -= 0.05f * exp(-((cq - 1f) / 0.07f).let { it * it }) * smooth(-6f, -2f, y)
            // 頬の渦
            val px = x + 1.6f
            val py = y + 2.6f
            val q = sqrt(px * px + py * py) / 2.6f
            if (q < 1f) {
                val ph = q * 1.8f + atan2(py, px) / (2f * PI.toFloat())
                m -= 0.035f * groove(fract(ph), 0.12f) * smooth(0.15f, 0.35f, q) * (1f - smooth(0.85f, 1f, q))
            }
            // 目の下から口角へ流れる深い皺
            for (rr in floatArrayOf(4.2f, 5.3f)) {
                val d = sqrt((x - 5.2f) * (x - 5.2f) + (y - 6.4f) * (y - 6.4f))
                val fade = smooth(-1.0f, 2.5f, x) * (1f - smooth(8.5f, 10f, x)) * (1f - smooth(3.6f, 4.6f, y))
                m -= 0.045f * exp(-((d - rr) / 0.20f).let { it * it }) * fade
            }
            // 鼻孔：鼻の瘤に深い穴と渦
            val nx = x - 17.0f
            val ny = y - 4.9f
            val nq = sqrt(nx * nx + ny * ny) / 1.35f
            if (nq < 1f) {
                val ph = nq * 1.3f - atan2(ny, nx) / (2f * PI.toFloat())
                m -= 0.05f * groove(fract(ph), 0.14f) * smooth(0.25f, 0.5f, nq) + 0.09f * (1f - smooth(0f, 0.42f, nq))
            }
        }

        // ---- 口：大きく開き、奥へ深くえぐる。口角は目の下まで裂ける
        val mq = min(ell(9.8f, -3.1f, 8.6f, 2.9f, -8f), cap(0.2f, -2.4f, 6f, -3.0f, 0.8f, 2.2f)[0])
        if (mq < 1f) {
            m = 0.30f + 0.10f * smooth(0.3f, 1f, mq) + 0.04f * smooth(4f, 14f, x)
        }
        // 舌（奥で丸まり、先が反る）
        val tg = cap(3.0f, -3.6f, 12.5f, -3.9f, 1.15f, 0.85f)
        if (tg[0] < 1f) m = max(m, 0.42f + 0.08f * sqrt(1f - tg[0]) - 0.02f * exp(-tg[0] * 12f))
        val tg2 = cap(12.5f, -3.9f, 15.6f, -2.3f, 0.85f, 0.35f)
        if (tg2[0] < 1f) m = max(m, 0.48f + 0.06f * sqrt(1f - tg2[0]))

        // 上あごの縁（唇の鱗）
        val lip = cap(0.8f, -1.2f, 16.8f, 0.4f, 1.15f, 1.15f)
        if (lip[0] < 1f) {
            val bump = 0.5f + 0.5f * cos(lip[1] * 15f * 2f * PI.toFloat())
            m = max(m, 0.74f + 0.10f * sqrt(1f - lip[0]) + 0.02f * bump * sqrt(1f - lip[0]))
        }
        // 下あご：重く太い。顎先は瘤
        val jaw = cap(0.6f, -5.5f, 15.6f, -6.6f, 3.0f, 1.8f)
        if (jaw[0] < 1f) m = max(m, 0.54f + 0.28f * sqrt(1f - jaw[0]))
        m = max(m, dome(ell(16.3f, -6.0f, 2.1f, 1.9f), 0.62f, 0.22f))
        val llip = cap(1.2f, -4.3f, 16.0f, -5.2f, 0.95f, 0.95f)
        if (llip[0] < 1f) {
            val bump = 0.5f + 0.5f * cos(llip[1] * 14f * 2f * PI.toFloat())
            m = max(m, 0.72f + 0.09f * sqrt(1f - llip[0]) + 0.018f * bump * sqrt(1f - llip[0]))
        }
        // 下あごの側面の筋
        if (jaw[0] < 1f && jaw[0] > 0.05f) {
            val under = y < -5.5f - 0.0733f * (x - 0.6f)
            if (under) m -= 0.025f * exp(-((sqrt(jaw[0]) - 0.55f) / 0.07f).let { it * it })
        }

        // ---- 牙：上は下向き、下は上向き。大小を交互にして噛み合わせる
        val upLen = floatArrayOf(1.4f, 1.9f, 1.3f, 2.8f, 1.5f, 1.2f, 1.8f, 1.4f, 2.3f, 1.3f, 1.6f, 3.2f, 1.5f)
        for ((k, l) in upLen.withIndex()) {
            val bx = 2.2f + k * 1.15f
            val by = -1.2f + (bx - 0.8f) / 16f * 1.6f - 0.75f
            val ln = 1f / sqrt(0.18f * 0.18f + 1f)
            m = max(m, tooth(bx, by, 0.18f * ln, -1f * ln, l, 0.42f + 0.10f * l, 0.80f))
        }
        val loLen = floatArrayOf(1.2f, 1.6f, 2.2f, 1.3f, 1.5f, 2.6f, 1.2f, 1.7f, 1.4f, 2.0f, 1.3f, 2.7f)
        for ((k, l) in loLen.withIndex()) {
            val bx = 2.8f + k * 1.15f
            val by = -4.3f - (bx - 1.2f) / 14.8f * 0.9f + 0.75f
            val ln = 1f / sqrt(0.12f * 0.12f + 1f)
            m = max(m, tooth(bx, by, -0.12f * ln, 1f * ln, l, 0.40f + 0.09f * l, 0.76f))
        }

        // ---- 目：深く落ちくぼんだ眼窩、ぎょろりとした眼球、縦長の瞳
        val ex = 4.8f
        val ey = 5.1f
        val ed = sqrt((x - ex) * (x - ex) + (y - ey) * (y - ey) * 1.2f)
        if (m > 0f) m -= 0.14f * exp(-((ed - 2.0f) / 1.0f).let { it * it }) * (1f - smooth(3.6f, 4.4f, ed))
        if (ed < 1.95f) {
            val q = ed / 1.95f
            var e = 0.74f + 0.15f * sqrt(1f - q * q)
            e -= 0.03f * exp(-((q - 0.72f) / 0.07f).let { it * it })
            val sy = (y - ey) / 1.6f
            if (abs(sy) < 1f && abs(x - ex) < 0.30f * (1f - sy * sy)) e -= 0.05f
            m = max(m, e)
        }
        // 下まぶた
        run {
            val d = abs(ed - 2.3f)
            if (d < 0.42f && y < ey + 0.3f) m = max(m, 0.80f + 0.06f * (1f - d / 0.42f))
        }

        // ---- 眉：目の上に大きく張り出す骨の稜。毛彫り
        val br1 = cap(-1.4f, 6.8f, 3.6f, 9.4f, 2.0f, 2.6f)
        val br2 = cap(3.6f, 9.4f, 9.6f, 7.4f, 2.6f, 1.4f)
        val bq = min(br1[0], br2[0])
        if (bq < 1f) {
            val along = if (br1[0] < br2[0]) br1[1] * 0.5f else 0.5f + br2[1] * 0.5f
            var b = 0.86f + 0.16f * sqrt(1f - bq)
            b -= 0.03f * groove(fract(along * 10f + sqrt(bq) * 1.1f), 0.16f) * smooth(0.15f, 0.5f, bq)
            m = max(m, b)
        }
        // 眉間：眉の前端から鼻筋へ落ちる深い縦皺
        if (m > 0f) {
            for (k in 0 until 3) {
                val lx0 = 8.0f + k * 0.9f
                val d = abs((x - lx0) * 0.94f + (y - 7.0f) * 0.34f)
                val along = (y - 4.5f)
                val fade = smooth(0f, 1f, along) * (1f - smooth(3.2f, 4.2f, along))
                m -= 0.06f * exp(-(d / 0.18f) * (d / 0.18f)) * fade
            }
        }
        return if (m < 0.05f) RanmaCarving.EMPTY else min(m, 1f)
    }

    /** 宝珠と炎 */
    private fun pearl(c: RanmaCarving, x: Float, y: Float, r: Float) {
        for (k in 0 until 7) {
            val a = (40f + k * 50f) * PI.toFloat() / 180f
            flame(c, x + cos(a) * r * 0.6f, y + sin(a) * r * 0.6f, a + 0.6f, r * 1.9f, 1.9f, 0.58f, 1f)
        }
        c.blob(x, y, r, r, 0f, 0.70f, 0.28f, BlobKind.PEARL)
    }
}
