package com.example.gyrowallpaper.koi

import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import com.example.gyrowallpaper.TiltTracker

/**
 * 錦鯉の池ライブ壁紙（OpenGL ES 2.0）。
 * GLSurfaceView のスレッド管理を借りて、壁紙の Surface に描画する。
 */
class KoiPondWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = KoiEngine()

    inner class KoiEngine : Engine(), Choreographer.FrameCallback {

        private val tilt = TiltTracker(getSystemService(SENSOR_SERVICE) as SensorManager).apply {
            recenterSeconds = 4.0f
            fullTilt = 0.26f
        }
        private val renderer = KoiPondRenderer(tilt)
        private var glView: WallpaperGLView? = null
        private var visible = false
        private var frameScheduled = false
        private var lastRequestNanos = 0L
        private var lastTapMs = 0L

        /** 壁紙の SurfaceHolder を使う GLSurfaceView */
        inner class WallpaperGLView : GLSurfaceView(this@KoiPondWallpaperService) {
            override fun getHolder(): SurfaceHolder = this@KoiEngine.surfaceHolder
            fun destroy() = super.onDetachedFromWindow()
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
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

        override fun onTouchEvent(event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) tap(event.x, event.y)
        }

        override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
            // ホーム画面の何もない所をタップしたとき、ランチャーから届く
            if (action == "android.wallpaper.tap") tap(x.toFloat(), y.toFloat())
            return null
        }

        private fun tap(x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            if (now - lastTapMs < 120) return // タッチとコマンドの二重検出を防ぐ
            lastTapMs = now
            renderer.queueTap(x, y)
        }

        override fun onDestroy() {
            tilt.stop()
            cancelFrame()
            glView?.destroy()
            glView = null
            super.onDestroy()
        }

        // 120Hz 画面でも 60fps 程度に抑えて電池を節約
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!visible) return
            if (frameTimeNanos - lastRequestNanos >= MIN_FRAME_NANOS) {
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
        const val MIN_FRAME_NANOS = 15_500_000L
    }
}
