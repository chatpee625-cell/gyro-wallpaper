package com.example.gyrowallpaper.ranma

import kotlin.math.max
import kotlin.math.sqrt

/**
 * 傾き → 目の位置と灯りの向き、および見た目の調整値。画面幅 = 100 の単位。
 * 画面を額縁の窓とみなし、傾けると斜めから覗き込む。灯りは部屋に固定されているので、
 * 傾けると当たる向きが変わり、彫りの陰影が動く。
 */
internal object RanmaScene {
    /** 目の高さ（遠近の強さ）と、最大に傾けたときの目の横移動量 */
    const val EYE_HEIGHT = 190f
    const val MAX_EYE_SHIFT = 141f   // 見込み角 約 37°（atan(141/190)）

    /** 彫りの深さ・格子パネルまでの距離 */
    const val RELIEF_DEPTH = 9.0f
    const val BG_DEPTH = 16f

    /** 額縁：幅、面取りの幅、彫刻が額縁の前面より沈んでいる量 */
    const val FRAME_WIDTH = 5.5f
    const val FRAME_BEVEL = 2.2f
    const val FRAME_RECESS = 3.0f

    /** 写真を額縁の窓いっぱいに置いたうえでの拡大率（写真の縁を額縁の下に隠す） */
    const val IMAGE_ZOOM = 1.06f

    /** 傾きに連動する光の効き（0 = 写真の陰影のまま、1 = しっかり動く） */
    const val RELIGHT = 0.7f

    /**
     * 檜・古木調の色補正：彩度、明るさ、古色（暖かみ）、コントラスト。
     * 白木の写真をホーム画面で落ち着いて見えるよう、彩度と明るさを少し抑える。
     */
    val GRADE = floatArrayOf(0.76f, 0.64f, 0.14f, 1.10f)

    private val baseLight = floatArrayOf(-0.40f, 0.50f, 0.80f)
    private const val LIGHT_SWING = 0.6f

    /**
     * @param aspect 画面の高さ / 幅
     * @param imageAspect 写真の高さ / 幅
     * @param texW, texH テクスチャの画素数
     */
    fun uniforms(tiltX: Float, tiltY: Float, aspect: Float, imageAspect: Float, texW: Int, texH: Int): Map<String, FloatArray> {
        val panelH = 100f * aspect
        val openX = 50f - FRAME_WIDTH
        val openY = panelH / 2f - FRAME_WIDTH
        // 窓を覆う大きさ（はみ出した分は額縁の下）
        val s = max(openX, openY / imageAspect) * IMAGE_ZOOM
        val lx = baseLight[0] + tiltX * LIGHT_SWING
        val ly = baseLight[1] - tiltY * LIGHT_SWING
        val lz = baseLight[2]
        val l = sqrt(lx * lx + ly * ly + lz * lz)
        return mapOf(
            "uPanel" to floatArrayOf(100f, panelH),
            "uImgHalf" to floatArrayOf(s, s * imageAspect),
            "uTexel" to floatArrayOf(1f / texW, 1f / texH),
            "uEye" to floatArrayOf(-tiltX * MAX_EYE_SHIFT, tiltY * MAX_EYE_SHIFT, EYE_HEIGHT),
            "uLight" to floatArrayOf(lx / l, ly / l, lz / l),
            "uFrame" to floatArrayOf(FRAME_WIDTH, FRAME_BEVEL, FRAME_RECESS),
            "uDepth" to floatArrayOf(RELIEF_DEPTH),
            "uBgDepth" to floatArrayOf(BG_DEPTH),
            "uRelight" to floatArrayOf(RELIGHT),
            "uGrade" to GRADE,
        )
    }
}
