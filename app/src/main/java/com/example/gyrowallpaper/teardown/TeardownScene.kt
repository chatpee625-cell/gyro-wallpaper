package com.example.gyrowallpaper.teardown

import kotlin.math.max

/**
 * 傾き → 目の位置・点光源・ガラスの映り込み、および見た目の調整値。画面幅 = 100 の単位。
 * 画面をカバーガラスとみなし、傾けるとガラス越しに斜めから中を覗き込む。
 * 目と光は部屋に固定されているので、傾けると点光源が画面の上をすべり、金属の艶が流れる。
 */
internal object TeardownScene {
    /** 目の高さ（遠近の強さ）と、最大に傾けたときの目の横移動量 */
    const val EYE_HEIGHT = 190f
    const val MAX_EYE_SHIFT = 175f   // 見込み角 約 43°（atan(175/190)）。20° までの動きは従来と同じで、30° まで動き続ける

    /**
     * ガラスから部品のいちばん手前までのすき間と、部品の高低差（いちばん奥の溝まで）。
     * すき間は基板全体が枠に対してずれる量なので、増やしても絵が崩れない。
     * 高低差は 7〜7.5 くらいまでが限度（それ以上は 30° 傾けたとき部品の側面の伸びやゆがみが目立つ）。
     */
    const val GLASS_GAP = 2.5f
    const val RELIEF_DEPTH = 7.0f

    /** ダークアルミの内枠：幅、面取りの幅、開口部の角の丸み */
    const val FRAME_WIDTH = 3.0f
    const val FRAME_BEVEL = 0.9f
    const val FRAME_RADIUS = 2.4f

    /** 写真を開口部いっぱいに置いたうえでの拡大率（写真の縁を枠の下に隠す） */
    const val IMAGE_ZOOM = 1.03f
    /** 写真の縦横比の補正（端末の画面のほうが縦長なので、わずかに縦へ伸ばして左右の切れを減らす） */
    const val IMAGE_STRETCH = 1.04f

    /** 傾きに連動する光の効き（0 = 写真の陰影のまま、1 = しっかり動く） */
    const val RELIGHT = 0.75f

    /** 彩度、露出（全体の明るさ 85〜90%）、寒色寄り、コントラスト */
    val GRADE = floatArrayOf(0.95f, 0.87f, 0.025f, 1.06f)

    /** ニュートラル〜やや寒色の白 */
    private val LIGHT_COLOR = floatArrayOf(0.93f, 0.97f, 1.04f)
    private val lightBase = floatArrayOf(-22f, 70f, 150f)
    private const val LIGHT_SWING = 110f

    /** ガラスの映り込み：帯の位置（画面幅単位、斜め方向）、幅、強さ、2 本目までの距離、傾きでの移動量 */
    private const val GLASS_BASE = 0.10f
    private const val GLASS_WIDTH = 0.16f
    private const val GLASS_STRENGTH = 0.065f
    private const val GLASS_SECOND = 0.42f
    private const val GLASS_SWING = 0.80f

    /**
     * @param aspect 画面の高さ / 幅
     * @param imageAspect 写真の高さ / 幅
     * @param texW, texH テクスチャの画素数
     */
    fun uniforms(tiltX: Float, tiltY: Float, aspect: Float, imageAspect: Float, texW: Int, texH: Int): Map<String, FloatArray> {
        val panelH = 100f * aspect
        val openX = 50f - FRAME_WIDTH
        val openY = panelH / 2f - FRAME_WIDTH
        val ia = imageAspect * IMAGE_STRETCH
        // 開口部を覆う大きさ（はみ出した分は枠の下）
        val s = max(openX, openY / ia) * IMAGE_ZOOM
        // 目と光は部屋に固定 → 端末から見ると同じ向きに動く
        val ex = -tiltX * MAX_EYE_SHIFT
        val ey = tiltY * MAX_EYE_SHIFT
        val lx = lightBase[0] - tiltX * LIGHT_SWING
        val ly = lightBase[1] + tiltY * LIGHT_SWING
        val glass = GLASS_BASE + (tiltX * 0.8f + tiltY) * GLASS_SWING
        return mapOf(
            "uPanel" to floatArrayOf(100f, panelH),
            "uImgHalf" to floatArrayOf(s, s * ia),
            "uTexel" to floatArrayOf(1f / texW, 1f / texH),
            "uEye" to floatArrayOf(ex, ey, EYE_HEIGHT),
            "uLightPos" to floatArrayOf(lx, ly, lightBase[2]),
            "uLightCol" to LIGHT_COLOR,
            "uFrame" to floatArrayOf(FRAME_WIDTH, FRAME_BEVEL, FRAME_RADIUS, GLASS_GAP),
            "uDepth" to floatArrayOf(RELIEF_DEPTH),
            "uRelight" to floatArrayOf(RELIGHT),
            "uGlass" to floatArrayOf(glass, GLASS_WIDTH, GLASS_STRENGTH, GLASS_SECOND),
            "uGrade" to GRADE,
        )
    }
}
