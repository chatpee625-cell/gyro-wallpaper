package com.example.gyrowallpaper.koi

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * 池の素材をプログラムで描く。後で PNG に差し替える場合も、ここが返す Bitmap を置き換えればよい。
 */
internal object KoiArt {

    // 鯉テクスチャ：横長。左端=尾、右端=頭
    const val KOI_W = 512
    const val KOI_H = 192

    enum class Variety { KOHAKU, SANKE, SHOWA, OGON, TANCHO, ASAGI, PLATINUM }

    private const val BODY_TAIL = 0.20f  // 体の始まり（尾の付け根）
    private const val BODY_NOSE = 0.95f

    private fun bodyHalf(s: Float): Float {
        val shape = 0.22f + 0.78f * sin(PI * s.toDouble().pow(0.75)).toFloat().coerceAtLeast(0f).pow(0.7f)
        return KOI_H * 0.27f * shape
    }

    private fun bodyPath(): Path {
        val cy = KOI_H / 2f
        val path = Path()
        val steps = 40
        val x0 = KOI_W * BODY_TAIL
        val len = KOI_W * (BODY_NOSE - BODY_TAIL)
        path.moveTo(x0, cy - bodyHalf(0f))
        for (i in 1..steps) {
            val s = i / steps.toFloat()
            path.lineTo(x0 + len * s, cy - bodyHalf(s))
        }
        val noseX = x0 + len
        path.quadTo(noseX + KOI_W * 0.035f, cy, noseX, cy + bodyHalf(1f))
        for (i in steps - 1 downTo 0) {
            val s = i / steps.toFloat()
            path.lineTo(x0 + len * s, cy + bodyHalf(s))
        }
        path.close()
        return path
    }

    private fun tailPath(): Path {
        val w = KOI_W.toFloat()
        val h = KOI_H.toFloat()
        val cy = h / 2f
        return Path().apply {
            moveTo(0.25f * w, cy - 0.05f * h)
            cubicTo(0.15f * w, cy - 0.12f * h, 0.07f * w, cy - 0.34f * h, 0.012f * w, cy - 0.40f * h)
            quadTo(0.08f * w, cy, 0.012f * w, cy + 0.40f * h)
            cubicTo(0.07f * w, cy + 0.34f * h, 0.15f * w, cy + 0.12f * h, 0.25f * w, cy + 0.05f * h)
            close()
        }
    }

    /** 胸びれ・腹びれ (中心x, 中心yのずれ, 長さ, 幅, 角度) */
    private val finSpecs = listOf(
        floatArrayOf(0.65f, 0.31f, 0.14f, 0.13f, -32f),
        floatArrayOf(0.65f, -0.31f, 0.14f, 0.13f, 32f),
        floatArrayOf(0.44f, 0.22f, 0.08f, 0.08f, -25f),
        floatArrayOf(0.44f, -0.22f, 0.08f, 0.08f, 25f),
    )

    private fun drawFins(c: Canvas, paint: Paint, rayPaint: Paint?) {
        val w = KOI_W.toFloat()
        val h = KOI_H.toFloat()
        for (f in finSpecs) {
            c.save()
            c.translate(f[0] * w, h / 2f + f[1] * h)
            c.rotate(f[4])
            val rect = RectF(-f[2] * w / 2f, -f[3] * h / 2f, f[2] * w / 2f, f[3] * h / 2f)
            c.drawOval(rect, paint)
            rayPaint?.let { rp ->
                for (k in -3..3) c.drawLine(rect.right * 0.9f, 0f, rect.left * 0.9f, k * rect.bottom / 3.5f, rp)
            }
            c.restore()
        }
        c.drawPath(tailPath(), paint)
        rayPaint?.let { rp ->
            val cy = h / 2f
            for (k in -6..6) c.drawLine(0.24f * w, cy, 0.03f * w, cy + k * 0.065f * h, rp)
        }
    }

    fun koi(variety: Variety, seed: Int): Bitmap {
        val bmp = Bitmap.createBitmap(KOI_W, KOI_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(seed)
        val w = KOI_W.toFloat()
        val h = KOI_H.toFloat()
        val cy = h / 2f

        val base: Int
        val fin: Int
        when (variety) {
            Variety.KOHAKU, Variety.SANKE, Variety.TANCHO -> { base = Color.rgb(250, 246, 240); fin = Color.argb(150, 255, 250, 245) }
            Variety.SHOWA -> { base = Color.rgb(28, 24, 24); fin = Color.argb(160, 60, 50, 50) }
            Variety.OGON -> { base = Color.rgb(240, 176, 38); fin = Color.argb(150, 255, 200, 80) }
            Variety.ASAGI -> { base = Color.rgb(112, 136, 168); fin = Color.argb(160, 235, 120, 60) }
            Variety.PLATINUM -> { base = Color.rgb(226, 230, 236); fin = Color.argb(150, 240, 244, 250) }
        }

        // ひれ（体の下）
        val finPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fin; maskFilter = BlurMaskFilter(1.5f, BlurMaskFilter.Blur.NORMAL) }
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(45, 0, 0, 0); strokeWidth = 1.2f }
        drawFins(c, finPaint, rayPaint)

        val body = bodyPath()
        c.save()
        c.clipPath(body)
        c.drawColor(base)

        val red = Color.rgb(212, 38, 28)
        val blot = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(2.5f, BlurMaskFilter.Blur.NORMAL) }
        fun patches(color: Int, count: Int, minR: Float, maxR: Float, x0: Float, x1: Float) {
            blot.color = color
            repeat(count) {
                val x = w * (x0 + rnd.nextFloat() * (x1 - x0))
                val y = cy + (rnd.nextFloat() - 0.5f) * h * 0.42f
                val rx = h * (minR + rnd.nextFloat() * (maxR - minR))
                val ry = rx * (0.6f + rnd.nextFloat() * 0.6f)
                c.drawOval(x - rx, y - ry, x + rx, y + ry, blot)
            }
        }
        when (variety) {
            Variety.KOHAKU -> patches(red, 6, 0.10f, 0.20f, 0.35f, 0.95f)
            Variety.SANKE -> {
                patches(red, 5, 0.09f, 0.18f, 0.35f, 0.92f)
                patches(Color.rgb(20, 18, 18), 7, 0.03f, 0.06f, 0.3f, 0.85f)
            }
            Variety.SHOWA -> {
                patches(red, 5, 0.09f, 0.17f, 0.35f, 0.95f)
                patches(Color.rgb(245, 240, 232), 5, 0.06f, 0.12f, 0.25f, 0.85f)
            }
            Variety.TANCHO -> {
                blot.color = red
                val r = h * 0.12f
                c.drawCircle(w * 0.86f, cy, r, blot)
            }
            Variety.ASAGI -> {
                // 脇腹の緋色
                val side = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, cy - h * 0.22f, 0f, cy + h * 0.22f,
                        intArrayOf(Color.argb(200, 230, 100, 50), Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(200, 230, 100, 50)),
                        floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w, h, side)
            }
            Variety.OGON, Variety.PLATINUM -> Unit
        }

        // うろこ
        val scaleAlpha = if (variety == Variety.ASAGI) 110 else 28
        val scalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (variety == Variety.ASAGI) 1.8f else 1.1f
            color = if (variety == Variety.ASAGI) Color.argb(scaleAlpha, 30, 45, 70) else Color.argb(scaleAlpha, 0, 0, 0)
        }
        val step = h * 0.075f
        var row = 0
        var yy = cy - h * 0.25f
        while (yy < cy + h * 0.25f) {
            var xx = w * BODY_TAIL + if (row % 2 == 0) 0f else step / 2f
            while (xx < w * 0.85f) {
                c.drawArc(xx - step / 2f, yy - step / 2f, xx + step / 2f, yy + step / 2f, 270f, 180f, false, scalePaint)
                xx += step
            }
            yy += step * 0.55f
            row++
        }

        // 丸みの陰影
        val shade = Paint().apply {
            shader = LinearGradient(0f, cy - h * 0.22f, 0f, cy + h * 0.22f,
                intArrayOf(Color.argb(120, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(120, 0, 0, 0)),
                floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w, h, shade)
        val shine = Paint().apply {
            val a = if (variety == Variety.OGON || variety == Variety.PLATINUM) 150 else 70
            shader = LinearGradient(0f, cy - h * 0.06f, 0f, cy + h * 0.06f,
                intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(a, 255, 255, 250), Color.argb(0, 255, 255, 255)),
                null, Shader.TileMode.CLAMP)
        }
        c.drawRect(w * 0.3f, cy - h * 0.06f, w * 0.92f, cy + h * 0.06f, shine)
        c.restore()

        // 目
        val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 20, 24) }
        val ex = w * (BODY_TAIL + (BODY_NOSE - BODY_TAIL) * 0.93f)
        val eHalf = bodyHalf(0.93f) * 0.62f
        c.drawCircle(ex, cy - eHalf, h * 0.018f, eye)
        c.drawCircle(ex, cy + eHalf, h * 0.018f, eye)
        return bmp
    }

    /** 鯉の影（ぼかしたシルエット） */
    fun koiShadow(): Bitmap {
        val bmp = Bitmap.createBitmap(KOI_W, KOI_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL)
        }
        val finP = Paint(p).apply { alpha = 150 }
        drawFins(c, finP, null)
        c.drawPath(bodyPath(), p)
        return bmp
    }

    /** 池の底（小石）。worldW/H は表示上の大きさ、scale で解像度を落として生成 */
    fun floor(worldW: Int, worldH: Int, scale: Float, seed: Int = 3): Bitmap {
        val bw = (worldW * scale).toInt().coerceAtLeast(16)
        val bh = (worldH * scale).toInt().coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(seed)
        c.drawColor(Color.rgb(46, 50, 40))
        val unit = bw / 720f

        // 泥・苔のむら
        val moss = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(30f * unit, BlurMaskFilter.Blur.NORMAL) }
        repeat(60) {
            moss.color = if (rnd.nextBoolean()) Color.argb(60, 70, 90, 40) else Color.argb(60, 20, 22, 18)
            val r = (40f + rnd.nextFloat() * 120f) * unit
            c.drawCircle(rnd.nextFloat() * bw, rnd.nextFloat() * bh, r, moss)
        }

        val palette = intArrayOf(
            Color.rgb(128, 118, 102), Color.rgb(92, 88, 80), Color.rgb(156, 142, 120),
            Color.rgb(72, 74, 68), Color.rgb(134, 104, 82), Color.rgb(170, 160, 142),
            Color.rgb(110, 100, 90), Color.rgb(60, 58, 54),
        )
        val shadowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 0, 0, 0)
            maskFilter = BlurMaskFilter(3f * unit + 1f, BlurMaskFilter.Blur.NORMAL)
        }
        val stoneP = Paint(Paint.ANTI_ALIAS_FLAG)
        fun stone(x: Float, y: Float, r: Float) {
            val col = palette[rnd.nextInt(palette.size)]
            val ry = r * (0.6f + rnd.nextFloat() * 0.35f)
            val rot = rnd.nextFloat() * 180f
            c.save()
            c.translate(x, y)
            c.rotate(rot)
            c.drawOval(-r + r * 0.15f, -ry + r * 0.2f, r + r * 0.15f, ry + r * 0.2f, shadowP)
            stoneP.shader = RadialGradient(
                -r * 0.3f, -ry * 0.35f, r * 1.3f,
                intArrayOf(lighten(col, 1.35f), col, lighten(col, 0.55f)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawOval(-r, -ry, r, ry, stoneP)
            c.restore()
        }
        val area = bw * bh.toFloat()
        val count = (area / (260f * unit * unit)).toInt().coerceAtMost(9000)
        repeat(count) {
            val r = (4f + rnd.nextFloat().pow(2) * 14f) * unit
            stone(rnd.nextFloat() * bw, rnd.nextFloat() * bh, r)
        }
        // 大きな石
        repeat(5) {
            stone(rnd.nextFloat() * bw, rnd.nextFloat() * bh, (22f + rnd.nextFloat() * 16f) * unit)
        }
        return bmp
    }

    private fun lighten(color: Int, k: Float): Int = Color.rgb(
        (Color.red(color) * k).toInt().coerceIn(0, 255),
        (Color.green(color) * k).toInt().coerceIn(0, 255),
        (Color.blue(color) * k).toInt().coerceIn(0, 255),
    )

    private fun padPath(size: Float, notchDeg: Float): Path {
        val r = size * 0.46f
        val cx = size / 2f
        return Path().apply {
            moveTo(cx, cx)
            val start = notchDeg / 2f
            arcTo(RectF(cx - r, cx - r, cx + r, cx + r), start, 360f - notchDeg)
            close()
        }
    }

    /** 蓮の葉 */
    fun lilyPad(seed: Int, size: Int = 256): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(seed)
        val s = size.toFloat()
        val cx = s / 2f
        val path = padPath(s, 22f + rnd.nextFloat() * 12f)
        val green = if (rnd.nextInt(4) == 0) Color.rgb(120, 140, 50) else Color.rgb(58, 112, 48)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx * 0.85f, cx * 0.85f, s * 0.5f,
                intArrayOf(lighten(green, 1.35f), green, lighten(green, 0.7f)),
                floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawPath(path, fill)
        c.save()
        c.clipPath(path)
        val vein = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 20, 50, 15); strokeWidth = s * 0.006f }
        for (k in 0 until 18) {
            val a = k * 2 * PI / 18
            c.drawLine(cx, cx, cx + cos(a).toFloat() * s * 0.5f, cx + sin(a).toFloat() * s * 0.5f, vein)
        }
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = s * 0.02f; color = Color.argb(90, 200, 230, 150)
        }
        c.drawPath(path, rim)
        // 水滴
        val drop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 230, 250, 255) }
        repeat(3) {
            val a = rnd.nextFloat() * 2 * PI
            val d = rnd.nextFloat() * s * 0.3f
            c.drawCircle(cx + cos(a).toFloat() * d, cx + sin(a).toFloat() * d, s * (0.008f + rnd.nextFloat() * 0.012f), drop)
        }
        c.restore()
        return bmp
    }

    fun lilyPadShadow(size: Int = 128): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; maskFilter = BlurMaskFilter(size * 0.05f, BlurMaskFilter.Blur.NORMAL)
        }
        c.drawPath(padPath(size.toFloat(), 26f), p)
        return bmp
    }

    /** 睡蓮の花（上から） */
    fun lotus(size: Int = 256): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size.toFloat()
        val cx = s / 2f
        val petal = Paint(Paint.ANTI_ALIAS_FLAG)
        val rings = listOf(Triple(12, 0.44f, 0f), Triple(10, 0.34f, 18f), Triple(8, 0.24f, 9f))
        rings.forEachIndexed { idx, (n, len, off) ->
            petal.shader = LinearGradient(0f, 0f, 0f, -s * len,
                intArrayOf(Color.rgb(255, 245, 248), Color.rgb(246, 150, 185 - idx * 10)), null, Shader.TileMode.CLAMP)
            for (k in 0 until n) {
                c.save()
                c.translate(cx, cx)
                c.rotate(off + k * 360f / n)
                val pw = s * (0.085f - idx * 0.012f)
                c.drawOval(-pw, -s * len, pw, -s * 0.03f, petal)
                c.restore()
            }
        }
        val center = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cx, s * 0.08f, Color.rgb(255, 230, 90), Color.rgb(220, 160, 30), Shader.TileMode.CLAMP)
        }
        c.drawCircle(cx, cx, s * 0.08f, center)
        return bmp
    }

    /** 桜の花びら */
    fun petal(size: Int = 64): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size.toFloat()
        val path = Path().apply {
            moveTo(s * 0.5f, s * 0.95f)
            cubicTo(s * 0.05f, s * 0.7f, s * 0.1f, s * 0.15f, s * 0.42f, s * 0.08f)
            lineTo(s * 0.5f, s * 0.2f)
            lineTo(s * 0.58f, s * 0.08f)
            cubicTo(s * 0.9f, s * 0.15f, s * 0.95f, s * 0.7f, s * 0.5f, s * 0.95f)
            close()
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, s, 0f, 0f, Color.rgb(250, 200, 215), Color.rgb(255, 236, 242), Shader.TileMode.CLAMP)
        }
        c.drawPath(path, p)
        return bmp
    }
}
