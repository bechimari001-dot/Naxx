package com.example.screen

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import java.io.ByteArrayOutputStream

class ScreenCaptureService : Service() {

    private val tag = "ScreenCaptureService"
    private val channelId = "max_screen_share_channel"
    private val notificationId = 2401

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    @Volatile
    private var lastFrameSentMs = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.d(tag, "MediaProjection stopped by user or system")
            cleanupProjection()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cleanupProjection()
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notification = createNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    notificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(notificationId, notification)
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed entering mediaProjection foreground state", e)
            ScreenShareManager.setSharing(false)
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            Log.e(tag, "Invalid MediaProjection result")
            ScreenShareManager.setSharing(false)
            stopSelf()
            return START_NOT_STICKY
        }

        startCapture(resultCode, resultData)
        return START_NOT_STICKY
    }

    @SuppressLint("WrongConstant")
    private fun startCapture(resultCode: Int, resultData: Intent) {
        cleanupProjection()
        val mpm = getSystemService(MediaProjectionManager::class.java) ?: return
        val projection = mpm.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            ScreenShareManager.setSharing(false)
            stopSelf()
            return
        }
        mediaProjection = projection

        val thread = HandlerThread("MaxScreenCapture").apply { start() }
        captureThread = thread
        val handler = Handler(thread.looper)
        captureHandler = handler

        projection.registerCallback(projectionCallback, handler)

        val (screenWidth, screenHeight, densityDpi) = resolveCaptureMetrics()
        val targetWidth = 480
        val targetHeight = ((screenHeight.toFloat() / screenWidth.toFloat()) * targetWidth)
            .toInt()
            .coerceIn(320, 960)

        val reader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        reader.setOnImageAvailableListener({ imgReader ->
            var image: Image? = null
            try {
                image = imgReader.acquireLatestImage() ?: return@setOnImageAvailableListener
                val now = System.currentTimeMillis()
                if (now - lastFrameSentMs < 1800L) {
                    return@setOnImageAvailableListener
                }
                lastFrameSentMs = now

                val planes = image.planes
                if (planes.isEmpty()) return@setOnImageAvailableListener
                val buffer = planes[0].buffer
                val pixelStride = planes[0].pixelStride
                val rowStride = planes[0].rowStride
                val rowPadding = rowStride - pixelStride * image.width

                val fullBitmap = Bitmap.createBitmap(
                    image.width + rowPadding / pixelStride,
                    image.height,
                    Bitmap.Config.ARGB_8888
                )
                fullBitmap.copyPixelsFromBuffer(buffer)

                val croppedBitmap = if (rowPadding == 0) {
                    fullBitmap
                } else {
                    Bitmap.createBitmap(fullBitmap, 0, 0, image.width, image.height).also {
                        fullBitmap.recycle()
                    }
                }

                val out = ByteArrayOutputStream()
                croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 65, out)
                croppedBitmap.recycle()

                ScreenShareManager.dispatchCapturedFrame(out.toByteArray())
            } catch (e: Exception) {
                Log.w(tag, "Screen frame encode error: ${e.message}")
            } finally {
                try {
                    image?.close()
                } catch (_: Exception) {}
            }
        }, handler)

        virtualDisplay = projection.createVirtualDisplay(
            "MaxVisionDisplay",
            targetWidth,
            targetHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )

        ScreenShareManager.setSharing(true)
        Log.d(tag, "Screen capture started (${targetWidth}x${targetHeight})")
    }

    private fun resolveCaptureMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val dpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width().coerceAtLeast(1), bounds.height().coerceAtLeast(1), dpi)
        } else {
            Triple(
                resources.displayMetrics.widthPixels.coerceAtLeast(1),
                resources.displayMetrics.heightPixels.coerceAtLeast(1),
                dpi
            )
        }
    }

    private fun cleanupProjection() {
        ScreenShareManager.setSharing(false)
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {}
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (_: Exception) {}
        imageReader = null
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    override fun onDestroy() {
        cleanupProjection()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Max Screen Vision",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this,
            2402,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openAppPending = PendingIntent.getActivity(
            this,
            2403,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle(getString(R.string.screen_share_notification_title))
            .setContentText(getString(R.string.screen_share_notification_text))
            .setSmallIcon(R.drawable.ic_zoya_tile)
            .setContentIntent(openAppPending)
            .addAction(0, "Stop Sharing", stopPending)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.screen.ACTION_START"
        const val ACTION_STOP = "com.example.screen.ACTION_STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
    }
}
