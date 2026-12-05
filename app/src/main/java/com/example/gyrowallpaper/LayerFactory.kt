package com.example.gyrowallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log

/**
 * レイヤー構成。assets/layers/<name>.png があればそれを使い、無ければ図形で描く。
 * PNG を差し替えるだけで見た目を変えられ、コードの変更は不要。
 */
object LayerFactory {

    private const val TAG = "GyroWallpaper"
    private const val DIR = "layers"

    private class Spec(val fileName: String, val depth: Float, val fallback: (Float) -> ParallaxLayer)

    /** 奥から手前の順。depth は動く量の比率（1.0 で最大）。 */
    private val specs = listOf(
        Spec("background.png", 0.15f) { SkyShapeLayer(it) },
        Spec("midground.png", 0.55f) { MountainShapeLayer(it) },
        Spec("foreground.png", 1.0f) { ForestShapeLayer(it) },
    )

    fun create(context: Context): List<ParallaxLayer> {
        val available = runCatching { context.assets.list(DIR)?.toSet() }.getOrNull().orEmpty()
        return specs.map { spec ->
            if (spec.fileName in available) {
                BitmapLayer(spec.depth) { tw, th -> loadAsset(context, "$DIR/${spec.fileName}", tw, th) }
            } else {
                spec.fallback(spec.depth)
            }
        }
    }

    private fun loadAsset(context: Context, path: String, targetW: Int, targetH: Int): Bitmap? = try {
        // まずサイズだけ読み、必要以上に大きい画像は間引いて読む（メモリ節約）
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        context.assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) {
        Log.w(TAG, "Failed to load $path", e)
        null
    }
}
