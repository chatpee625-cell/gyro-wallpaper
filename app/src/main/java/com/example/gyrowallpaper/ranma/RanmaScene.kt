package com.example.gyrowallpaper.ranma

import kotlin.math.sqrt

/**
 * 傾き → 目の位置と灯りの向き。画面を欄間の枠とみなし、傾けると斜めから覗き込む。
 * 灯りは部屋に固定されているので、パネルを傾けると当たる向きが変わり、彫りの陰影が動く。
 */
internal object RanmaScene {
    const val EYE_HEIGHT = 190f
    const val MAX_EYE_SHIFT = 105f
    const val BG_DEPTH = 34f
    private val baseLight = floatArrayOf(-0.55f, 0.70f, 0.55f)
    private const val LIGHT_SWING = 0.55f

    fun uniforms(tiltX: Float, tiltY: Float, aspect: Float): Map<String, FloatArray> {
        val lx = baseLight[0] + tiltX * LIGHT_SWING
        val ly = baseLight[1] - tiltY * LIGHT_SWING
        val lz = baseLight[2]
        val l = sqrt(lx * lx + ly * ly + lz * lz)
        return mapOf(
            "uPanel" to floatArrayOf(100f, 100f * aspect),
            "uEye" to floatArrayOf(-tiltX * MAX_EYE_SHIFT, tiltY * MAX_EYE_SHIFT, EYE_HEIGHT),
            "uLight" to floatArrayOf(lx / l, ly / l, lz / l),
            "uDepth" to floatArrayOf(RanmaDesign.DEPTH_WORLD),
            "uBgDepth" to floatArrayOf(BG_DEPTH),
        )
    }
}
