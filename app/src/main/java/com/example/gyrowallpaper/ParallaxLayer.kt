package com.example.gyrowallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

/**
 * 視差レイヤー。depth が大きいほど傾きで大きく動く（手前にある）。
 */
interface ParallaxLayer {
    val depth: Float

    /**
     * 画面サイズが決まった/変わったときに呼ばれる。
     * overscanPx: このレイヤーが上下左右に動く最大量。画面外にこの分だけ余白を描くこと。
     */
    fun onSizeChanged(width: Int, height: Int, overscanPx: Float)

    /** (dx, dy) だけずらして描画する。 */
    fun draw(canvas: Canvas, dx: Float, dy: Float)

    fun release() {}
}

/**
 * PNG などのビットマップを center-crop で画面＋余白を覆うように描くレイヤー。
 */
class BitmapLayer(
    override val depth: Float,
    private val loader: (targetW: Int, targetH: Int) -> Bitmap?,
) : ParallaxLayer {

    private var scaled: Bitmap? = null
    private var left = 0f
    private var top = 0f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onSizeChanged(width: Int, height: Int, overscanPx: Float) {
        release()
        val tw = (width + overscanPx * 2).toInt()
        val th = (height + overscanPx * 2).toInt()
        val src = loader(tw, th) ?: return
        val scale = maxOf(tw / src.width.toFloat(), th / src.height.toFloat())
        val sw = (src.width * scale).toInt().coerceAtLeast(1)
        val sh = (src.height * scale).toInt().coerceAtLeast(1)
        val bmp = if (sw == src.width && sh == src.height) src
        else Bitmap.createScaledBitmap(src, sw, sh, true).also { if (it !== src) src.recycle() }
        scaled = bmp
        left = (width - sw) / 2f
        top = (height - sh) / 2f
    }

    override fun draw(canvas: Canvas, dx: Float, dy: Float) {
        val bmp = scaled ?: return
        canvas.drawBitmap(bmp, left + dx, top + dy, paint)
    }

    override fun release() {
        scaled?.recycle()
        scaled = null
    }
}
