package com.example.gyrowallpaper.koi

import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import com.example.gyrowallpaper.TiltTracker

/**
 * 錦鯉の池ライブ壁紙（OpenGL ES 2.0 の 3D）。
 * GLSurfaceView のスレッド管理を借りて、壁紙の Surface に描画する。
 */
class KoiPondWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = KoiEngine()

    inner class KoiEngine : Engine(), Choreographer.FrameCallback {

        private val tilt = TiltTracker(getSystemService(SENSOR_SERVICE) as SensorManager).apply {
            recenterSeconds = 5.0f
            fullTilt = 0.30f
            smoothingSeconds = 0.12f
        }
        private val renderer = KoiPondRenderer(tilt)
        private var glView: WallpaperGLView? = null
        private var visible = false
        private var frameScheduled = false
        private var lastRequestNanos = 0L

        /** 壁紙の SurfaceHolder を使う GLSurfaceView */
        inner class WallpaperGLView : GLSurfaceView(this@KoiPondWallpaperService) {
            override fun getHolder(): SurfaceHolder = this@KoiEngine.surfaceHolder
            fun destroy() = super.onDetachedFromWindow()
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            glView = WallpaperGLView().apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(MsaaConfigChooser())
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

        /** 傾けている間は約60fps、静止中は約30fps（鯉はゆっくりなので十分なめらか） */
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!visible) return
            val moving = System.nanoTime() - renderer.lastMotionNanos < 600_000_000L
            val interval = if (moving) FRAME_60 else FRAME_30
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
        const val FRAME_30 = 32_000_000L
    }
}
