package com.example.gyrowallpaper.ranma

import com.example.gyrowallpaper.ranma.RanmaCarving.BlobKind
import com.example.gyrowallpaper.ranma.RanmaCarving.Node
import com.example.gyrowallpaper.ranma.RanmaCarving.TubeKind
import kotlin.math.PI
import kotlin.math.cos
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
            floatArrayOf(0.585f, 0.775f, 4.9f, 0.64f),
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

        c.tube(body, TubeKind.BODY, relief = 0.046f, spikes = true)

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
        head(c, X(0.50f), Y(0.815f), (165f * PI / 180f).toFloat(), 1.3f)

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
                BlobKind.SPIRAL, turns = 2.0f, cw = if ((i % 2 == 0) == mirror) 1f else -1f)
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
    private fun leg(c: RanmaCarving, body: List<Node>, t: Float, toElbow: FloatArray, toWrist: FloatArray, clawAngle: Float, z: Float, tuftSide: Float) {
        val sh = body[(t * (body.size - 1)).toInt()]
        val elbow = floatArrayOf(sh.x + toElbow[0], sh.y + toElbow[1])
        val wrist = floatArrayOf(elbow[0] + toWrist[0], elbow[1] + toWrist[1])
        curve(c, listOf(floatArrayOf(sh.x, sh.y), elbow), 3.4f, 2.6f, z, z + 0.04f, TubeKind.PLAIN)
        curve(c, listOf(elbow, wrist), 2.5f, 1.9f, z + 0.04f, z + 0.07f, TubeKind.PLAIN)
        // 肘の毛
        for (k in 0 until 3) {
            val ba = kotlin.math.atan2(elbow[1] - sh.y, elbow[0] - sh.x) + PI.toFloat() + tuftSide * (0.5f + k * 0.35f)
            flame(c, elbow[0], elbow[1], ba, 5.5f - k, 0.9f, z - 0.03f, tuftSide)
        }
        // 爪：手首から広がり、内側へ曲がる
        for (k in 0 until 4) {
            val a = clawAngle + (k - 1.5f) * 0.42f
            val p0 = wrist
            val p1 = floatArrayOf(p0[0] + cos(a) * 3.2f, p0[1] + sin(a) * 3.2f)
            val a2 = a - 0.7f * tuftSide
            val p2 = floatArrayOf(p1[0] + cos(a2) * 2.8f, p1[1] + sin(a2) * 2.8f)
            val a3 = a2 - 1.0f * tuftSide
            val p3 = floatArrayOf(p2[0] + cos(a3) * 2.2f, p2[1] + sin(a3) * 2.2f)
            curve(c, listOf(p0, p1, p2, p3), 1.35f, 0.14f, z + 0.09f, z + 0.05f, TubeKind.PLAIN)
        }
        c.blob(wrist[0], wrist[1], 2.4f, 2.4f, 0f, z + 0.07f, 0.10f, BlobKind.DOME)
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

        // たてがみ（後ろへ流れる炎形）
        val maneRoots = listOf(pt(-4f, 6f), pt(-6f, 4f), pt(-7f, 1.5f), pt(-7f, -1f), pt(-6f, -3.5f), pt(-4.5f, -5.5f), pt(-8f, 2.8f), pt(-8.5f, -0.2f))
        for ((i, r) in maneRoots.withIndex()) {
            val spread = (r[1] / 6f)
            val len = 14f + (i % 3) * 3f
            val pts = (0..4).map { k ->
                val t = k / 4f
                pt(r[0] - len * t, r[1] + spread * len * 0.55f * t + sin(t * 3.4f + i) * 2.2f)
            }
            T(pts, 2.2f, 0.15f, 0.70f - (i % 2) * 0.05f, 0.64f, TubeKind.STRAND)
        }
        // 角（枝分かれ）
        T(listOf(pt(-2f, 5.5f), pt(-8f, 9.5f), pt(-15f, 10.5f), pt(-21f, 14f)), 1.9f, 0.5f, 0.84f, 0.80f)
        T(listOf(pt(-11f, 10.2f), pt(-13f, 14.5f), pt(-12f, 17.5f)), 0.9f, 0.3f, 0.82f, 0.80f)
        T(listOf(pt(-3f, 3.5f), pt(-10f, 6.5f), pt(-17f, 6f), pt(-23f, 8.5f)), 1.7f, 0.45f, 0.76f, 0.72f)

        // 頭骨・鼻づら・下あご
        B(-1.5f, 1f, 8.2f, 6.6f, 0f, 0.70f, 0.24f)
        B(6.5f, 1.6f, 7.6f, 4.3f, 6f, 0.72f, 0.22f)
        B(5.5f, -4.6f, 7.4f, 2.5f, -20f, 0.64f, 0.16f)
        // 口の中と舌
        B(7.5f, -1.8f, 5.5f, 1.7f, -8f, 0.52f, 0.04f)
        T(listOf(pt(4f, -1.8f), pt(9f, -2.4f), pt(12.5f, -1.2f), pt(14f, 0.2f)), 0.9f, 0.3f, 0.62f, 0.66f)
        // 牙・歯
        for (k in 0 until 5) {
            val x = 5f + k * 1.8f
            T(listOf(pt(x, -0.6f), pt(x + 0.3f, -2.0f)), 0.55f, 0.1f, 0.80f, 0.76f)
        }
        T(listOf(pt(12.3f, -0.3f), pt(12.6f, -3.2f)), 0.8f, 0.12f, 0.84f, 0.78f)
        T(listOf(pt(9f, -6.2f), pt(9.6f, -3.6f)), 0.7f, 0.1f, 0.76f, 0.74f)
        // 鼻と鼻孔の渦
        B(13.6f, 2.6f, 2.9f, 2.6f, 0f, 0.82f, 0.16f, BlobKind.SPIRAL, 1.6f)
        // 目と眉
        B(2.8f, 4.0f, 2.7f, 2.1f, 10f, 0.84f, 0.16f, BlobKind.EYE)
        T(listOf(pt(-1.5f, 5.2f), pt(1.5f, 7.4f), pt(5f, 7.0f), pt(7.5f, 5.2f)), 1.4f, 0.6f, 0.86f, 0.84f)
        // 頬の渦
        B(-2.5f, -2.2f, 3.2f, 3f, 0f, 0.80f, 0.12f, BlobKind.SPIRAL, 1.8f)
        // ひげ（長く後ろへ）
        T(listOf(pt(13f, 3.5f), pt(10f, 9f), pt(4f, 13.5f), pt(-4f, 14.5f), pt(-11f, 18.5f), pt(-16f, 17f)), 0.75f, 0.18f, 0.92f, 0.86f)
        T(listOf(pt(12f, -2.5f), pt(15f, -7f), pt(12f, -12f), pt(6f, -14.5f), pt(0f, -19f), pt(-2f, -24f)), 0.7f, 0.16f, 0.90f, 0.82f)
        // あごひげ
        for (k in 0 until 4) {
            val x0 = 1f + k * 2.2f
            T(listOf(pt(x0, -6f), pt(x0 - 2f, -10f - k), pt(x0 - 5.5f, -13.5f - k * 0.8f)), 1.3f, 0.12f, 0.70f, 0.64f, TubeKind.STRAND)
        }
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
