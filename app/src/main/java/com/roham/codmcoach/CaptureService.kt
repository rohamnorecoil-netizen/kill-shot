package com.roham.codmcoach

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * User-consented screen capture. Frames are sampled locally and stored as the
 * latest JPEG for the coach pipeline; no screen content is uploaded by this service.
 */
class CaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private val processing = AtomicBoolean(false)
    private var width = 720
    private var height = 1280
    private var density = 1

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotification()
        if (projection != null) return START_NOT_STICKY

        val code = intent?.getIntExtra("resultCode", 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra("resultData", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("resultData")
        }
        if (data == null || code == 0) {
            stopSelf()
            return START_NOT_STICKY
        }

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val scale = minOf(1f, 720f / maxOf(metrics.widthPixels, metrics.heightPixels).toFloat())
        width = (metrics.widthPixels * scale).toInt().coerceAtLeast(1)
        height = (metrics.heightPixels * scale).toInt().coerceAtLeast(1)
        density = metrics.densityDpi

        worker = HandlerThread("CodmFrameCapture").also { it.start() }
        handler = Handler(worker!!.looper)
        val reader = ImageReader.newInstance(width, height, android.graphics.PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ source ->
            if (!processing.compareAndSet(false, true)) {
                source.acquireLatestImage()?.close()
                return@setOnImageAvailableListener
            }
            try {
                val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                image.use {
                    val plane = it.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val padded = Bitmap.createBitmap(
                        width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888
                    )
                    padded.copyPixelsFromBuffer(buffer)
                    val frame = Bitmap.createBitmap(padded, 0, 0, width, height)
                    padded.recycle()
                    val file = File(cacheDir, "latest_game_frame.jpg")
                    FileOutputStream(file).use { out ->
                        frame.compress(Bitmap.CompressFormat.JPEG, 62, out)
                    }
                    frame.recycle()
                    sendBroadcast(Intent(ACTION_FRAME_READY).setPackage(packageName))
                }
            } catch (_: Exception) {
                // A dropped frame is preferable to interrupting gameplay.
            } finally {
                processing.set(false)
            }
        }, handler)

        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, handler)
        virtualDisplay = projection?.createVirtualDisplay(
            "CODM-Coach-Capture", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface, null, handler
        )
        sendBroadcast(Intent(ACTION_CAPTURE_STARTED).setPackage(packageName))
        return START_NOT_STICKY
    }

    private fun createNotification() {
        val channelId = "codm_capture"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "مشاهده صفحه بازی", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("CODM Coach فعال است")
            .setContentText("تصویر بازی با اجازه تو، فقط روی گوشی دریافت می‌شود.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        startForeground(21, notification)
    }

    override fun onDestroy() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null
        projection?.stop()
        projection = null
        worker?.quitSafely()
        worker = null
        handler = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_CAPTURE_STARTED = "com.roham.codmcoach.CAPTURE_STARTED"
        const val ACTION_FRAME_READY = "com.roham.codmcoach.FRAME_READY"
    }
}
