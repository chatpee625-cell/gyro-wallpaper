package com.example.gyrowallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.hardware.SensorManager
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder

class GyroWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = ParallaxEngine()

    private inner class ParallaxEngine : Engine(), Choreographer.FrameCallback {

        private val tilt = TiltTracker(getSystemService(SENSOR_SERVICE) as SensorManager)
        private var layers: List<ParallaxLayer> = emptyList()
        private var width = 0
        private var height = 0
        /** 前景（depth=1.0）が動く最大量(px) */
        private var maxShiftPx = 0f

        private var visible = false
        private var frameScheduled = false
        private var lastFrameNanos = 0L
        private var needsRedraw = true

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            if (!tilt.isAvailable) Log.w(TAG, "TYPE_GRAVITY sensor not available")
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            this.width = width
            this.height = height
            maxShiftPx = minOf(width, height) * SHIFT_RATIO
            tilt.displayRotation = currentRotation()
            layers.forEach { it.release() }
            layers = LayerFactory.create(this@GyroWallpaperService)
            layers.forEach { it.onSizeChanged(width, height, maxShiftPx * it.depth) }
            needsRedraw = true
            drawFrame()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                tilt.displayRotation = currentRotation()
                tilt.start()
                needsRedraw = true
                scheduleFrame()
            } else {
                tilt.stop()
                cancelFrame()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            tilt.stop()
            cancelFrame()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            tilt.stop()
            cancelFrame()
            layers.forEach { it.release() }
            layers = emptyList()
            super.onDestroy()
        }

        // ---- フレームループ ----

        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!visible) return
            val dt = if (lastFrameNanos == 0L) 0f else (frameTimeNanos - lastFrameNanos) / 1e9f
            lastFrameNanos = frameTimeNanos
            // 動きがほぼ無いときは描画を省いて電池を節約する
            if (tilt.update(dt) || needsRedraw) drawFrame()
            scheduleFrame()
        }

        private fun scheduleFrame() {
            if (!frameScheduled && visible) {
                frameScheduled = true
                Choreographer.getInstance().postFrameCallback(this)
            }
        }

        private fun cancelFrame() {
            Choreographer.getInstance().removeFrameCallback(this)
            frameScheduled = false
            lastFrameNanos = 0L
        }

        private fun drawFrame() {
            if (width == 0 || height == 0) return
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockHardwareCanvas()
                if (canvas != null) {
                    canvas.drawColor(Color.BLACK)
                    // 傾けた方向と逆に動かす（窓から覗いたような見え方）。手前ほど大きく動く。
                    val baseX = -tilt.offsetX * maxShiftPx
                    val baseY = -tilt.offsetY * maxShiftPx
                    for (layer in layers) {
                        layer.draw(canvas, baseX * layer.depth, baseY * layer.depth)
                    }
                    needsRedraw = false
                }
            } catch (e: Exception) {
                Log.w(TAG, "draw failed", e)
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (e: Exception) {
                        Log.w(TAG, "unlock failed", e)
                    }
                }
            }
        }

        private fun currentRotation(): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                displayContext?.display?.rotation ?: Surface.ROTATION_0
            } else {
                Surface.ROTATION_0
            }
    }

    private companion object {
        const val TAG = "GyroWallpaper"
        /** 画面短辺に対する前景の最大移動量 */
        const val SHIFT_RATIO = 0.07f
    }
}
