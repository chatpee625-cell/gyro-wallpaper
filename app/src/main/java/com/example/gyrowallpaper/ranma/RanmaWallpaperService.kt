package com.example.gyrowallpaper.ranma

import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import com.example.gyrowallpaper.TiltTracker

/**
 * 欄間「昇り龍」ライブ壁紙。木彫りの写真と自動生成した深度マップを、視差遮蔽マッピングで立体表示する。
 * GLSurfaceView のスレッド管理を借りて、壁紙の Surface に描画する。
 */
class RanmaWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = RanmaEngine()

    inner class RanmaEngine : Engine(), Choreographer.FrameCallback {

        private val tilt = TiltTracker(getSystemService(SENSOR_SERVICE) as SensorManager).apply {
            // 表示開始時の姿勢を (0, 0) とし、±25° で最大（sin 25° ≒ 0.42）。値はなめらかに補間する
            recenterSeconds = 6.0f
            fullTilt = 0.42f
            smoothingSeconds = 0.12f
        }
        private val renderer = RanmaRenderer(assets, tilt)
        private var glView: WallpaperGLView? = null
        private var visible = false
        private var frameScheduled = false
        private var lastRequestNanos = 0L

        /** 壁紙の SurfaceHolder を使う GLSurfaceView */
        inner class WallpaperGLView : GLSurfaceView(this@RanmaWallpaperService) {
            override fun getHolder(): SurfaceHolder = this@RanmaEngine.surfaceHolder
            fun destroy() = super.onDetachedFromWindow()
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            glView = WallpaperGLView().apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 0, 0, 0)
                preserveEGLContextOnPause = true
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                tilt.displayRotation = currentRotation()
                tilt.start()
                glView?.onResume()
                renderer.resetClock()
                scheduleFrame()
            } else {
                tilt.stop()
                cancelFrame()
                glView?.onPause()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            tilt.displayRotation = currentRotation()
        }

        override fun onDestroy() {
            tilt.stop()
            cancelFrame()
            glView?.destroy()
            glView = null
            super.onDestroy()
        }

        /** 傾けている間だけ約60fpsで描き、静止したら描画を止めて電池を節約する */
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!visible) return
            val moving = System.nanoTime() - renderer.lastMotionNanos < 600_000_000L
            // 静止中もセンサーの変化を拾うため、低頻度で様子を見る
            val interval = if (moving) FRAME_60 else FRAME_IDLE
            if (frameTimeNanos - lastRequestNanos >= interval) {
                lastRequestNanos = frameTimeNanos
                glView?.requestRender()
            }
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
        }

        private fun currentRotation(): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                displayContext?.display?.rotation ?: Surface.ROTATION_0
            } else {
                Surface.ROTATION_0
            }
    }

    private companion object {
        const val FRAME_60 = 15_500_000L
        const val FRAME_IDLE = 95_000_000L
    }
}
