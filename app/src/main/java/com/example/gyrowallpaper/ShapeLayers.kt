package com.example.gyrowallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.sin
import kotlin.random.Random

/*
 * PNG が無いときに使う仮の図形レイヤー。
 * どれも画面の外側 overscan ぶんまで描いて、動いても端が見えないようにしている。
 */

/** 背景: 夜空のグラデーション・星・月 */
class SkyShapeLayer(override val depth: Float) : ParallaxLayer {
    private val skyPaint = Paint()
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val moonGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val moonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 243, 196) }
    private var stars = FloatArray(0)   // x, y, r, alpha の繰り返し
    private var o = 0f
    private var w = 0
    private var h = 0
    private var moonX = 0f
    private var moonY = 0f
    private var moonR = 0f

    override fun onSizeChanged(width: Int, height: Int, overscanPx: Float) {
        w = width; h = height; o = overscanPx
        skyPaint.shader = LinearGradient(
            0f, -o, 0f, h + o,
            intArrayOf(Color.rgb(10, 12, 40), Color.rgb(35, 40, 100), Color.rgb(120, 80, 140)),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP,
        )
        val rnd = Random(42)
        val count = 160
        stars = FloatArray(count * 4)
        val density = width / 1440f
        for (i in 0 until count) {
            stars[i * 4] = rnd.nextFloat() * (w + 2 * o) - o
            stars[i * 4 + 1] = rnd.nextFloat() * (h * 0.7f + o) - o
            stars[i * 4 + 2] = (1.5f + rnd.nextFloat() * 3f) * density
            stars[i * 4 + 3] = 90f + rnd.nextFloat() * 165f
        }
        moonX = w * 0.72f; moonY = h * 0.18f; moonR = w * 0.09f
        moonGlowPaint.shader = RadialGradient(
            moonX, moonY, moonR * 3f,
            Color.argb(90, 255, 240, 200), Color.TRANSPARENT, Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas, dx: Float, dy: Float) {
        canvas.save()
        canvas.translate(dx, dy)
        canvas.drawRect(-o, -o, w + o, h + o, skyPaint)
        var i = 0
        while (i < stars.size) {
            starPaint.alpha = stars[i + 3].toInt()
            canvas.drawCircle(stars[i], stars[i + 1], stars[i + 2], starPaint)
            i += 4
        }
        canvas.drawCircle(moonX, moonY, moonR * 3f, moonGlowPaint)
        canvas.drawCircle(moonX, moonY, moonR, moonPaint)
        canvas.restore()
    }
}

/** 中景: 2列の山なみ */
class MountainShapeLayer(override val depth: Float) : ParallaxLayer {
    private val farPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(62, 74, 140) }
    private val nearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 48, 100) }
    private val farPath = Path()
    private val nearPath = Path()

    override fun onSizeChanged(width: Int, height: Int, overscanPx: Float) {
        val o = overscanPx
        buildRidge(farPath, width, height, o, baseY = height * 0.62f, amp = height * 0.10f, seed = 7)
        buildRidge(nearPath, width, height, o, baseY = height * 0.70f, amp = height * 0.07f, seed = 13)
    }

    private fun buildRidge(path: Path, w: Int, h: Int, o: Float, baseY: Float, amp: Float, seed: Int) {
        path.reset()
        val rnd = Random(seed)
        val left = -o
        val right = w + o
        val steps = 9
        path.moveTo(left, h + o)
        for (i in 0..steps) {
            val x = left + (right - left) * i / steps
            val peak = if (i % 2 == 0) rnd.nextFloat() * 0.4f else 0.6f + rnd.nextFloat() * 0.4f
            path.lineTo(x, baseY - amp * peak)
        }
        path.lineTo(right, h + o)
        path.close()
    }

    override fun draw(canvas: Canvas, dx: Float, dy: Float) {
        canvas.save()
        canvas.translate(dx, dy)
        canvas.drawPath(farPath, farPaint)
        canvas.drawPath(nearPath, nearPaint)
        canvas.restore()
    }
}

/** 前景: 手前の丘と木のシルエット */
class ForestShapeLayer(override val depth: Float) : ParallaxLayer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(12, 14, 36) }
    private val path = Path()

    override fun onSizeChanged(width: Int, height: Int, overscanPx: Float) {
        val o = overscanPx
        val w = width.toFloat()
        val h = height.toFloat()
        path.reset()
        // なだらかな丘
        val hillY = { x: Float -> h * 0.80f + sin((x / w) * 5.5f) * h * 0.025f }
        path.moveTo(-o, h + o)
        var x = -o
        while (x <= w + o) {
            path.lineTo(x, hillY(x))
            x += w / 40f
        }
        path.lineTo(w + o, h + o)
        path.close()
        // 針葉樹
        val rnd = Random(99)
        var tx = -o
        while (tx < w + o) {
            val treeH = h * (0.07f + rnd.nextFloat() * 0.08f)
            val treeW = treeH * 0.45f
            val baseY = hillY(tx) + h * 0.01f
            for (tier in 0 until 3) {
                val tierTop = baseY - treeH + tier * treeH * 0.22f
                val tierBottom = baseY - treeH * (0.45f - tier * 0.2f)
                val half = treeW * (0.5f + tier * 0.25f) / 2f
                path.moveTo(tx, tierTop)
                path.lineTo(tx + half, tierBottom)
                path.lineTo(tx - half, tierBottom)
                path.close()
            }
            path.addRect(tx - treeW * 0.06f, baseY - treeH * 0.3f, tx + treeW * 0.06f, baseY + h * 0.02f, Path.Direction.CW)
            tx += w * (0.06f + rnd.nextFloat() * 0.10f)
        }
    }

    override fun draw(canvas: Canvas, dx: Float, dy: Float) {
        canvas.save()
        canvas.translate(dx, dy)
        canvas.drawPath(path, paint)
        canvas.restore()
    }
}
