package com.md.juniversalcopy.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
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
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.md.juniversalcopy.R
import com.md.juniversalcopy.ocr.OcrEngine
import com.md.juniversalcopy.ui.ResultActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground service that captures exactly one screen frame after the user
 * grants MediaProjection consent, runs OCR locally, then stops itself.
 * The screenshot is kept in memory only and is never saved or uploaded.
 */
class CaptureService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                stopSelf()
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                @Suppress("DEPRECATION")
                val data: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
                if (data == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isRunning = true
                startInForeground()
                scope.launch { captureOnce(resultCode, data) }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun captureOnce(resultCode: Int, data: Intent) {
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mediaProjection = manager.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("MediaProjection grant rejected")
            projection = mediaProjection
            // Required on Android 14+ before creating a virtual display.
            mediaProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopEverything() }
            }, null)

            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                .defaultDisplay.getRealMetrics(metrics)
            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val density = metrics.densityDpi

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            virtualDisplay = mediaProjection.createVirtualDisplay(
                "JUNIVERSALCOPY",
                width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface, null, null
            )

            // Give the Quick Settings panel / consent dialog time to disappear
            // so the frame shows the app underneath, not the panel.
            delay(900)

            var bitmap: Bitmap? = null
            repeat(10) {
                if (bitmap == null) {
                    val image = reader.acquireLatestImage()
                    if (image != null) {
                        bitmap = imageToBitmap(image, width, height)
                        image.close()
                    } else {
                        delay(200)
                    }
                }
            }
            val captured = bitmap ?: throw IllegalStateException("No frame received")

            stopProjectionOnly()

            val result = withContext(Dispatchers.Default) {
                OcrEngine.recognize(applicationContext, captured)
            }
            OcrResultHolder.bitmap = captured
            OcrResultHolder.result = result
            OcrResultHolder.source = "scanner"
            notifyResultReady()
            startActivity(
                Intent(this, ResultActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Scanner চালু করা যায়নি: ${e.message}", Toast.LENGTH_LONG).show()
        } finally {
            isRunning = false
            stopEverything()
            stopSelf()
        }
    }

    /**
     * Android may block launching an activity from the background, so also
     * post a tappable notification that opens the same result screen.
     */
    private fun notifyResultReady() {
        val pending = PendingIntent.getActivity(
            this, 2,
            Intent(this, ResultActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, "copy_mode")
            .setSmallIcon(R.drawable.ic_copy_tile)
            .setContentTitle("Scanner-এর লেখা তৈরি ✅")
            .setContentText("চাপ দিয়ে বেছে নাও আর কপি করো")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(1002, notification)
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val padded = Bitmap.createBitmap(
            width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888
        )
        padded.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) padded
               else Bitmap.createBitmap(padded, 0, 0, width, height)
    }

    private fun startInForeground() {
        val channelId = "copy_mode"
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(channelId, "Scanner", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_copy_tile)
            .setContentTitle("Scanner চলছে")
            .setContentText("স্ক্রিন থেকে লেখা পড়া হচ্ছে…")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopProjectionOnly() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
    }

    private fun stopEverything() {
        stopProjectionOnly()
        isRunning = false
    }

    override fun onDestroy() {
        scope.cancel()
        stopEverything()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.md.juniversalcopy.START_CAPTURE"
        const val ACTION_STOP = "com.md.juniversalcopy.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val NOTIFICATION_ID = 1001

        @Volatile var isRunning: Boolean = false
            private set
    }
}
