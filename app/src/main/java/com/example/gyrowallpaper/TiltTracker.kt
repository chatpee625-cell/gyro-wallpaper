package com.example.gyrowallpaper

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlin.math.abs
import kotlin.math.exp

/**
 * TYPE_GRAVITY から傾きを求め、-1..1 の視差オフセットに変換する。
 *
 * - baseline（中立姿勢）が現在の姿勢へゆっくり追従するので、
 *   どんな角度で持っていても少し待つと絵が中心に戻る。
 * - 表示値は短い時定数で平滑化してガタつきを抑える。
 */
class TiltTracker(private val sensorManager: SensorManager) : SensorEventListener {

    /** 中心へ戻る速さ（秒）。大きいほどゆっくり戻る。 */
    var recenterSeconds = 4.0f

    /** 表示値の平滑化（秒）。 */
    var smoothingSeconds = 0.09f

    /** この傾き量（重力の正規化成分、0.26 ≒ 15°）でオフセットが最大になる。 */
    var fullTilt = 0.26f

    /** 画面の回転（Surface.ROTATION_*）。センサー軸を画面軸に合わせるため。 */
    var displayRotation = Surface.ROTATION_0

    private val gravitySensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)

    // センサーはメインスレッド、update() は描画スレッド(GL)から呼ばれることがあるので volatile
    @Volatile private var rawX = 0f
    @Volatile private var rawY = 0f
    @Volatile private var baseX = 0f
    @Volatile private var baseY = 0f
    @Volatile private var hasSample = false
    @Volatile private var needsBaselineReset = true

    /** 現在のオフセット（-1..1）。x: 右に傾けると正、y: 手前に傾けると正。 */
    @Volatile var offsetX = 0f
        private set
    @Volatile var offsetY = 0f
        private set

    val isAvailable: Boolean get() = gravitySensor != null

    fun start() {
        gravitySensor ?: return
        // 再表示時は今の姿勢を新しい中心にする（オフセットは平滑化で自然に戻る）
        needsBaselineReset = true
        sensorManager.registerListener(this, gravitySensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val g = SensorManager.GRAVITY_EARTH
        // 端末座標 → 画面座標に変換
        val sx = event.values[0] / g
        val sy = event.values[1] / g
        val (x, y) = when (displayRotation) {
            Surface.ROTATION_90 -> -sy to sx
            Surface.ROTATION_180 -> -sx to -sy
            Surface.ROTATION_270 -> sy to -sx
            else -> sx to sy
        }
        // 右端を下げると重力 x は負になるので反転して「右に傾ける＝正」にする
        rawX = -x
        rawY = y
        hasSample = true
        if (needsBaselineReset) {
            baseX = rawX
            baseY = rawY
            needsBaselineReset = false
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /**
     * 1フレーム分進める。戻り値は前回から目に見えて動いたかどうか。
     */
    fun update(dtSeconds: Float): Boolean {
        if (!hasSample) return false
        val dt = dtSeconds.coerceIn(0f, 0.1f)

        // 中立姿勢をゆっくり現在の姿勢へ寄せる → 中心へ戻る
        val kBase = 1f - exp(-dt / recenterSeconds)
        baseX += (rawX - baseX) * kBase
        baseY += (rawY - baseY) * kBase

        val targetX = ((rawX - baseX) / fullTilt).coerceIn(-1f, 1f)
        val targetY = ((rawY - baseY) / fullTilt).coerceIn(-1f, 1f)

        val kSmooth = 1f - exp(-dt / smoothingSeconds)
        val nx = offsetX + (targetX - offsetX) * kSmooth
        val ny = offsetY + (targetY - offsetY) * kSmooth
        val moved = abs(nx - offsetX) > EPSILON || abs(ny - offsetY) > EPSILON
        offsetX = nx
        offsetY = ny
        return moved
    }

    private companion object {
        const val EPSILON = 0.0004f
    }
}
