package com.example.gyrowallpaper.ranma

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 欄間（透かし彫りの龍）の高さマップを作る。Android に依存しない。
 * ワールド座標：パネル幅 = 100、中心が原点、y は上向き。高さ 0（奥）〜 1（手前）。
 * 何も彫られていない所は「透かし」（穴）。
 */
internal class RanmaCarving(val nx: Int, val ny: Int, val worldW: Float, val worldH: Float) {

    fun interface HeightFn { fun eval(x: Float, y: Float): Float }

    private val h = FloatArray(nx * ny) { EMPTY }
    private val region = ByteArray(nx * ny) // 0: 彫刻, 1: 縦框, 2: 横框
    private val pxPerUnit = nx / worldW

    /** 指定範囲の画素に関数を評価し、高い方を残す（形の合成） */
    fun stamp(minX: Float, minY: Float, maxX: Float, maxY: Float, f: HeightFn) {
        val i0 = ((minX + worldW / 2) * pxPerUnit).toInt().coerceIn(0, nx - 1)
        val i1 = ((maxX + worldW / 2) * pxPerUnit).toInt().coerceIn(0, nx - 1)
        val j0 = ((minY + worldH / 2) * pxPerUnit).toInt().coerceIn(0, ny - 1)
        val j1 = ((maxY + worldH / 2) * pxPerUnit).toInt().coerceIn(0, ny - 1)
        for (j in j0..j1) {
            val y = (j + 0.5f) / pxPerUnit - worldH / 2
            val row = j * nx
            for (i in i0..i1) {
                val x = (i + 0.5f) / pxPerUnit - worldW / 2
                val v = f.eval(x, y)
                if (v > h[row + i]) h[row + i] = v
            }
        }
    }

    // ------------------------------------------------------------------ 形の部品

    class Node(val x: Float, val y: Float, val r: Float, val z: Float)

    enum class TubeKind {
        PLAIN, BODY, STRAND, CLOUD_TAIL,
        /** 腕（細かい鱗） */ LIMB,
        /** 指（横に入る鱗板の帯と関節のしわ） */ FINGER,
        /** 鉤爪（稜線の立った断面） */ CLAW;
        val continuous get() = this == BODY || this == LIMB || this == FINGER || this == CLAW
    }

    /** 円筒（太さ・高さが変わる管）。龍の胴・脚・角・たてがみ・ひげ・爪など */
    fun tube(nodes: List<Node>, kind: TubeKind, relief: Float = 0.045f, spikes: Boolean = false) {
        if (nodes.size < 2) return
        val sCum = FloatArray(nodes.size)
        for (i in 1 until nodes.size) sCum[i] = sCum[i - 1] + dist(nodes[i - 1], nodes[i])
        val total = sCum.last()
        if (kind.continuous) {
            bodyCore(nodes, sCum, relief, kind)
            if (!spikes) return
        }
        for (i in 0 until nodes.size - 1) {
            val a = nodes[i]
            val b = nodes[i + 1]
            val pad = max(a.r, b.r) * (if (spikes) 2.0f else 1.05f) + 0.5f
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len2 = max(dx * dx + dy * dy, 1e-6f)
            val segLen = sqrt(len2)
            val s0 = sCum[i]
            stamp(min(a.x, b.x) - pad, min(a.y, b.y) - pad, max(a.x, b.x) + pad, max(a.y, b.y) + pad) { x, y ->
                val t = (((x - a.x) * dx + (y - a.y) * dy) / len2).coerceIn(0f, 1f)
                val px = a.x + dx * t
                val py = a.y + dy * t
                val cross = (dx * (y - a.y) - dy * (x - a.x)) / segLen
                val d = sqrt((x - px) * (x - px) + (y - py) * (y - py))
                val r = a.r + (b.r - a.r) * t
                val z = a.z + (b.z - a.z) * t
                val s = s0 + segLen * t
                val sd = if (cross >= 0f) d else -d
                if (d < r && kind.continuous) {
                    EMPTY // 胴の中身は bodyCore で作る
                } else if (d < r) {
                    val q = sd / r
                    var hh = z + relief * r * max(0f, 1f - q * q).pow(if (kind == TubeKind.BODY) 0.55f else 0.45f)
                    when (kind) {
                        TubeKind.BODY -> hh += bodyDetail(s, q, r)
                        TubeKind.STRAND -> hh -= 0.018f * exp(-(q / 0.22f) * (q / 0.22f)) * min(1f, r / 0.8f)
                        TubeKind.CLOUD_TAIL -> {
                            val g = min(abs(q - 0.35f), abs(q + 0.35f))
                            hh -= 0.02f * exp(-(g / 0.12f) * (g / 0.12f))
                        }
                        else -> Unit
                    }
                    hh
                } else if (spikes && sd < 0f) {
                    // 背びれ：尾の方へなびく炎形の突起
                    val e = d - r
                    val f = fract(s / 4.2f)
                    val tail = 1f - (s / total) * 0.5f
                    val l = r * (1.0f * (1f - f).pow(1.6f) + 0.05f) * tail
                    if (e < l) z + 0.02f + 0.07f * (1f - e / l) * (0.6f + 0.4f * (1f - f)) - 0.015f * groove(f, 0.5f) else EMPTY
                } else EMPTY
            }
        }
    }

    /**
     * 胴の本体。区間ごとに高さの大きい方を残すと、曲がり角で鱗の並びが食い違う。
     * そこで画素ごとに「いちばん近い区間」の（胴に沿った長さ s, 横位置 q）を採用し、鱗を 1 枚の連続した模様にする。
     */
    private fun bodyCore(nodes: List<Node>, sCum: FloatArray, relief: Float, kind: TubeKind) {
        val maxR = nodes.maxOf { it.r } + 0.5f
        val i0 = ((nodes.minOf { it.x } - maxR + worldW / 2) * pxPerUnit).toInt().coerceIn(0, nx - 1)
        val i1 = ((nodes.maxOf { it.x } + maxR + worldW / 2) * pxPerUnit).toInt().coerceIn(0, nx - 1)
        val j0 = ((nodes.minOf { it.y } - maxR + worldH / 2) * pxPerUnit).toInt().coerceIn(0, ny - 1)
        val j1 = ((nodes.maxOf { it.y } + maxR + worldH / 2) * pxPerUnit).toInt().coerceIn(0, ny - 1)
        val bw = i1 - i0 + 1
        val bh = j1 - j0 + 1
        val bestQ = FloatArray(bw * bh) { 2f }
        val bestS = FloatArray(bw * bh)
        val bestR = FloatArray(bw * bh)
        val bestZ = FloatArray(bw * bh)
        for (seg in 0 until nodes.size - 1) {
            val a = nodes[seg]
            val b = nodes[seg + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len2 = max(dx * dx + dy * dy, 1e-6f)
            val segLen = sqrt(len2)
            val pad = max(a.r, b.r) + 0.5f
            val si0 = ((min(a.x, b.x) - pad + worldW / 2) * pxPerUnit).toInt().coerceIn(i0, i1)
            val si1 = ((max(a.x, b.x) + pad + worldW / 2) * pxPerUnit).toInt().coerceIn(i0, i1)
            val sj0 = ((min(a.y, b.y) - pad + worldH / 2) * pxPerUnit).toInt().coerceIn(j0, j1)
            val sj1 = ((max(a.y, b.y) + pad + worldH / 2) * pxPerUnit).toInt().coerceIn(j0, j1)
            for (j in sj0..sj1) {
                val y = (j + 0.5f) / pxPerUnit - worldH / 2
                for (i in si0..si1) {
                    val x = (i + 0.5f) / pxPerUnit - worldW / 2
                    val t = (((x - a.x) * dx + (y - a.y) * dy) / len2).coerceIn(0f, 1f)
                    val px = a.x + dx * t
                    val py = a.y + dy * t
                    val d = sqrt((x - px) * (x - px) + (y - py) * (y - py))
                    val r = a.r + (b.r - a.r) * t
                    if (d >= r) continue
                    val cross = dx * (y - a.y) - dy * (x - a.x)
                    val q = (if (cross >= 0f) d else -d) / r
                    val k = (j - j0) * bw + (i - i0)
                    if (abs(q) < abs(bestQ[k])) {
                        bestQ[k] = q
                        bestS[k] = sCum[seg] + segLen * t
                        bestR[k] = r
                        bestZ[k] = a.z + (b.z - a.z) * t
                    }
                }
            }
        }
        for (j in j0..j1) for (i in i0..i1) {
            val k = (j - j0) * bw + (i - i0)
            val q = bestQ[k]
            if (abs(q) >= 1f) continue
            val r = bestR[k]
            val s = bestS[k]
            val hh = when (kind) {
                TubeKind.BODY -> bestZ[k] + relief * r * max(0f, 1f - q * q).pow(0.55f) + bodyDetail(s, q, r)
                TubeKind.LIMB -> bestZ[k] + relief * r * max(0f, 1f - q * q).pow(0.6f) + scales(s, q, r, 1.15f, 0.65f)
                TubeKind.FINGER -> {
                    // 鳥や恐竜の指のような横帯の鱗板
                    val f = fract(s / 0.62f)
                    val band = 0.022f * smooth(0.0f, 0.8f, f) - 0.035f * smooth(0.86f, 1f, f)
                    bestZ[k] + relief * r * max(0f, 1f - q * q).pow(0.6f) + band * (1f - smooth(0.7f, 0.95f, abs(q)))
                }
                else -> {
                    // 鉤爪：中央に稜線、両脇に浅い溝
                    val aq = abs(q)
                    bestZ[k] + relief * r * (1f - aq).pow(0.7f) - 0.014f * exp(-((aq - 0.55f) / 0.10f).let { it * it })
                }
            }
            val idx = j * nx + i
            if (hh > h[idx]) h[idx] = hh
        }
    }

    /** 胴のうろこ（背側）と蛇腹（腹側） */
    private fun bodyDetail(s: Float, q: Float, r: Float): Float {
        if (q > 0.42f) {
            val f = fract(s / 1.55f)
            val gv = min(f, 1f - f)
            return -0.032f * exp(-(gv / 0.07f) * (gv / 0.07f)) - 0.018f * (q - 0.42f)
        }
        return scales(s, q, r, 2.5f, 1f)
    }

    /** うろこ：千鳥に並んだ円のうち、頭側のものが見える。g = 大きさ、amp = 彫りの強さ */
    private fun scales(s: Float, q: Float, r: Float, g: Float, amp: Float): Float {
        val u = s / g
        val v = (q * r * 1.35f) / g
        var bestX = 1e9f
        var bestD = 2f
        val row0 = floor(v)
        for (j in -1..1) {
            val row = row0 + j
            val off = if (((row.toInt() % 2) + 2) % 2 == 1) 0.5f else 0f
            val cx0 = floor(u - off) + off
            for (i in -1..1) {
                val cx = cx0 + i + 0.5f
                val cy = row + 0.5f
                val ddx = u - cx
                val ddy = (v - cy) * 0.85f
                val dd = sqrt(ddx * ddx + ddy * ddy) / 0.78f
                if (dd < 1f && cx < bestX) { bestX = cx; bestD = dd }
            }
        }
        if (bestD > 1.5f) return 0f
        val lift = 0.036f * smooth(0.05f, 0.92f, bestD)
        val cut = 0.060f * smooth(0.92f, 1f, bestD)
        val rib = 0.006f * groove(fract(bestD * 3f), 0.12f) * smooth(0.2f, 0.6f, bestD)
        return (lift - cut - rib - 0.012f) * amp
    }

    enum class BlobKind { DOME, SPIRAL, EYE, PEARL }

    /** 楕円のふくらみ。雲の玉・頭の部位・宝珠など */
    fun blob(cx: Float, cy: Float, rx: Float, ry: Float, rotRad: Float, base: Float, dome: Float, kind: BlobKind, turns: Float = 2.2f, cw: Float = 1f) {
        val c = cos(rotRad)
        val s = sin(rotRad)
        val pad = max(rx, ry) + 0.5f
        stamp(cx - pad, cy - pad, cx + pad, cy + pad) { x, y ->
            val lx = (x - cx) * c + (y - cy) * s
            val ly = -(x - cx) * s + (y - cy) * c
            val qx = lx / rx
            val qy = ly / ry
            val q2 = qx * qx + qy * qy
            if (q2 >= 1f) EMPTY else {
                val q = sqrt(q2)
                var hh = base + dome * (1f - q2).pow(0.45f)
                when (kind) {
                    BlobKind.SPIRAL -> {
                        val ang = atan2(qy, qx) * cw
                        val ph = q * turns - ang / (2f * PI.toFloat())
                        val g = fract(ph)
                        hh -= 0.04f * groove(g, 0.10f) * smooth(0.24f, 0.4f, q) * (1f - smooth(0.86f, 0.97f, q))
                        hh -= 0.018f * exp(-((q - 0.88f) / 0.035f).let { it * it })
                        if (q < 0.27f) hh += 0.045f * sqrt(1f - (q / 0.27f) * (q / 0.27f))
                        hh -= 0.02f * exp(-((q - 0.28f) / 0.03f).let { it * it })
                    }
                    BlobKind.EYE -> {
                        hh -= 0.05f * exp(-((q - 0.62f) / 0.09f).let { it * it })
                        hh += 0.03f * (1f - smooth(0f, 0.35f, q))
                    }
                    BlobKind.PEARL -> {
                        val ang = atan2(qy, qx)
                        val g = fract(q * 1.6f - ang / (2f * PI.toFloat()) * 3f)
                        hh -= 0.012f * groove(g, 0.15f) * smooth(0.2f, 0.5f, q)
                    }
                    BlobKind.DOME -> Unit
                }
                hh
            }
        }
    }

    /** 外枠（框）。外周から内側へ平面→段→丸い玉縁 */
    fun frame(width: Float) {
        val hw = worldW / 2
        val hh = worldH / 2
        for (j in 0 until ny) {
            val y = (j + 0.5f) / pxPerUnit - hh
            for (i in 0 until nx) {
                val x = (i + 0.5f) / pxPerUnit - hw
                val ex = hw - abs(x)
                val ey = hh - abs(y)
                val e = min(ex, ey)
                if (e < width) {
                    val inner = width - e
                    var v = 1f
                    if (inner < 2.6f) {
                        val t = (inner - 1.3f) / 1.3f
                        v = 0.80f + 0.17f * sqrt(max(0f, 1f - t * t))
                    } else if (inner < 3.3f) {
                        v = 0.90f
                    }
                    v -= 0.04f * exp(-((e - 1.2f) / 0.35f).let { it * it })
                    val idx = j * nx + i
                    if (v > h[idx]) {
                        h[idx] = v
                        region[idx] = if (ey < ex) 2 else 1
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ 仕上げ

    class Textures(val width: Int, val height: Int, val heightRgba: ByteArray, val normalRgba: ByteArray)

    /**
     * heightRgba: R=高さ, G=くぼみ(0.5基準), B=木目の向き, A=被覆（0=透かし）
     * normalRgba: RGB=法線
     * 行 0 が下端（OpenGL のテクスチャ座標と同じ）。depthWorld は彫りの深さ（ワールド単位）
     */
    fun finish(depthWorld: Float): Textures {
        val n = nx * ny
        val cover = FloatArray(n)
        val hv = FloatArray(n)
        for (k in 0 until n) {
            if (h[k] > EMPTY / 2) { cover[k] = 1f; hv[k] = h[k].coerceIn(0f, 1f) } else { hv[k] = 0f }
        }
        val coverS = boxBlur(cover, 1, 1)
        val b2 = boxBlur(hv, 2, 2)
        val b6 = boxBlur(hv, 6, 2)
        val b18 = boxBlur(hv, 18, 2)
        val unit = 1f / pxPerUnit
        // 刀の跡：小さな浅いえぐりを全面に（法線にだけ効く深さ）
        val hn = hv.copyOf()
        for (j in 0 until ny) for (i in 0 until nx) {
            val k = j * nx + i
            if (cover[k] < 0.5f || region[k].toInt() != 0) continue
            val x = (i + 0.5f) * unit
            val y = (j + 0.5f) * unit
            hn[k] -= 0.0022f * knifeMark(x, y)
        }
        val out = ByteArray(n * 4)
        val nor = ByteArray(n * 4)
        for (j in 0 until ny) for (i in 0 until nx) {
            val k = j * nx + i
            val cav = ((b2[k] - hv[k]) * 9f + (b6[k] - hv[k]) * 5f).coerceIn(-1f, 1f) * 0.5f + 0.5f
            val ao = ((b18[k] - hv[k]) * 3.5f).coerceIn(-1f, 1f) * 0.5f + 0.5f
            // 高さは 16 ビット（R = 上位、B = 下位）。線形補間しても R + B/255 で正しく戻る
            val h16 = (hv[k] * 65535f + 0.5f).toInt().coerceIn(0, 65535)
            out[k * 4] = (h16 shr 8).toByte()
            out[k * 4 + 1] = (cav * 255f).toInt().toByte()
            out[k * 4 + 2] = (h16 and 255).toByte()
            out[k * 4 + 3] = (coverS[k] * 255f + 0.5f).toInt().toByte()
            val il = max(i - 1, 0); val ir = min(i + 1, nx - 1)
            val jd = max(j - 1, 0); val ju = min(j + 1, ny - 1)
            val dhx = (hn[j * nx + ir] - hn[j * nx + il]) * depthWorld / ((ir - il) * unit)
            val dhy = (hn[ju * nx + i] - hn[jd * nx + i]) * depthWorld / ((ju - jd) * unit)
            val len = sqrt(dhx * dhx + dhy * dhy + 1f)
            nor[k * 4] = ((-dhx / len * 0.5f + 0.5f) * 255f).toInt().toByte()
            nor[k * 4 + 1] = ((-dhy / len * 0.5f + 0.5f) * 255f).toInt().toByte()
            nor[k * 4 + 2] = ((1f / len * 0.5f + 0.5f) * 255f).toInt().toByte()
            nor[k * 4 + 3] = (ao * 255f).toInt().toByte()
        }
        return Textures(nx, ny, out, nor)
    }

    /** 刃物の跡：ずらした格子の最寄り点までの距離²（0..約0.6）。細長いえぐりにするため縦横比を変える */
    private fun knifeMark(x: Float, y: Float): Float {
        val cx = 1.25f
        val cy = 0.55f
        val px = x / cx
        val py = y / cy
        val gx = floor(px).toInt()
        val gy = floor(py).toInt()
        var best = 9f
        for (dj in -1..1) for (di in -1..1) {
            var hsh = (gx + di) * 374761393 + (gy + dj) * 668265263
            hsh = (hsh xor (hsh ushr 13)) * 1274126177
            hsh = hsh xor (hsh ushr 16)
            val jx = (hsh and 1023) / 1023f
            val jy = ((hsh ushr 10) and 1023) / 1023f
            val ddx = px - (gx + di + jx)
            val ddy = py - (gy + dj + jy)
            val d2 = ddx * ddx + ddy * ddy
            if (d2 < best) best = d2
        }
        return best
    }

    private fun boxBlur(src: FloatArray, r: Int, passes: Int): FloatArray {
        var a = src.copyOf()
        val b = FloatArray(a.size)
        repeat(passes) {
            for (j in 0 until ny) {
                var acc = 0f
                val row = j * nx
                for (i in -r..r) acc += a[row + i.coerceIn(0, nx - 1)]
                for (i in 0 until nx) {
                    b[row + i] = acc / (2 * r + 1)
                    acc += a[row + (i + r + 1).coerceAtMost(nx - 1)] - a[row + (i - r).coerceAtLeast(0)]
                }
            }
            for (i in 0 until nx) {
                var acc = 0f
                for (j in -r..r) acc += b[j.coerceIn(0, ny - 1) * nx + i]
                for (j in 0 until ny) {
                    a[j * nx + i] = acc / (2 * r + 1)
                    acc += b[(j + r + 1).coerceAtMost(ny - 1) * nx + i] - b[(j - r).coerceAtLeast(0) * nx + i]
                }
            }
        }
        return a
    }

    companion object {
        const val EMPTY = -10f
        private fun dist(a: Node, b: Node) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))
        fun fract(x: Float) = x - floor(x)
        fun smooth(e0: Float, e1: Float, x: Float): Float {
            val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
        /** 周期 0..1 の中で 0 付近に溝 */
        fun groove(f: Float, w: Float): Float {
            val g = min(f, 1f - f)
            return exp(-(g / w) * (g / w))
        }
        private fun Float.pow(p: Float) = Math.pow(this.toDouble(), p.toDouble()).toFloat()
    }
}
