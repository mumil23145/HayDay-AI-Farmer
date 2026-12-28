package com.hayday.aifarmer.capture

import android.app.Notification
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import android.content.pm.ServiceInfo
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
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import kotlin.math.max
import com.hayday.aifarmer.vision.FrameBitmapConverter
import com.hayday.aifarmer.vision.VisionFramePipeline

/** Observation-only capture. Frames are sampled for diagnostics, never stored. */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var frameCount = 0
    private val visionPipeline = VisionFramePipeline()
    private val saveNextFrame = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SAVE_FRAME -> {
                if (projection == null) {
                    Log.w(TAG, "Dataset frame save requested while capture is stopped")
                } else {
                    saveNextFrame.set(true)
                    updateNotification("Dataset save armed. Waiting for the next frame…")
                }
            }
            ACTION_STOP -> {
                stopCapture()
                stopSelf()
            }
            ACTION_START -> startCapture(intent)
        }
        return START_NOT_STICKY
    }

    private fun startCapture(intent: Intent) {
        if (projection != null) return
        createNotificationChannel()
        val notification = buildNotification("Preparing screen capture…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, RESULT_CANCELED)
        val resultData = getResultData(intent)
        if (resultCode != RESULT_OK || resultData == null) {
            stopSelf()
            return
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val activeProjection = manager.getMediaProjection(resultCode, resultData)
            projection = activeProjection
            val metrics = getScreenMetrics()
            val thread = HandlerThread("HayDayFrameCapture").also { it.start() }
            workerThread = thread
            val handler = Handler(thread.looper)
            val reader = ImageReader.newInstance(
                metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2
            )
            imageReader = reader
            reader.setOnImageAvailableListener({ source ->
                val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    frameCount++
                    if (saveNextFrame.compareAndSet(true, false)) {
                        val bitmap = FrameBitmapConverter.toBitmap(image)
                        try {
                            val saved = saveDatasetBitmap(bitmap)
                            updateNotification("Dataset frame saved: $saved")
                            Log.i(TAG, "Dataset frame saved: $saved")
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    if (frameCount % 15 == 0) {
                        val bitmap = FrameBitmapConverter.toBitmap(image)
                        try {
                            val result = visionPipeline.process(bitmap)
                            val brightness = estimateBrightness(image)
                            val message = "Vision input OK • ${result.width}×${result.height} • frame $frameCount • plots: ${result.detectedPlots} • model: ${if (result.modelAvailable) "ready" else "not installed"} • light $brightness/255"
                            Log.i(TAG, message)
                            updateNotification(message)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Frame diagnostic failed", error)
                } finally {
                    image.close()
                }
            }, handler)

            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture()
                    stopSelf()
                }
            }, handler)

            virtualDisplay = activeProjection.createVirtualDisplay(
                "HayDay-AI-Observation",
                metrics.widthPixels,
                metrics.heightPixels,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            ) ?: error("Android did not create the virtual display")
            updateNotification("Screen capture active. Waiting for diagnostic frames…")
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start screen capture", error)
            updateNotification("Screen capture failed: ${error.localizedMessage ?: "unknown error"}")
            stopCapture()
            stopSelf()
        }
    }

    /** Saves only a frame explicitly requested by the user. */
    private fun saveDatasetBitmap(bitmap: android.graphics.Bitmap): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val filename = "hayday_frame_$stamp.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/HayDayAIFarmer")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri: Uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create image entry in MediaStore")
            try {
                val stream = contentResolver.openOutputStream(uri) ?: error("Could not open image output stream")
                stream.use { output ->
                    check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, output)) {
                        "Bitmap compression failed"
                    }
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
                return "Pictures/HayDayAIFarmer/$filename"
            } catch (error: Exception) {
                contentResolver.delete(uri, null, null)
                throw error
            }
        }

        val directory = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "HayDayAIFarmer")
        check(directory.exists() || directory.mkdirs()) { "Could not create dataset directory" }
        val file = File(directory, filename)
        FileOutputStream(file).use { output ->
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, output)) {
                "Bitmap compression failed"
            }
        }
        return file.absolutePath
    }

    /** Sparse RGB sampling only; no image or pixel buffer is retained. */
    private fun estimateBrightness(image: Image): Int {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val stepX = max(1, image.width / 40)
        val stepY = max(1, image.height / 40)
        var total = 0L
        var samples = 0
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val index = y * rowStride + x * pixelStride
                if (index + 2 < buffer.limit()) {
                    val red = buffer.get(index).toInt() and 0xff
                    val green = buffer.get(index + 1).toInt() and 0xff
                    val blue = buffer.get(index + 2).toInt() and 0xff
                    total += (red + green + blue) / 3
                    samples++
                }
                x += stepX
            }
            y += stepY
        }
        return if (samples == 0) 0 else (total / samples).toInt()
    }

    @Suppress("DEPRECATION")
    private fun getResultData(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        else intent.getParcelableExtra(EXTRA_RESULT_DATA)

    @Suppress("DEPRECATION")
    private fun getScreenMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = resources.displayMetrics.densityDpi
        } else {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.defaultDisplay.getRealMetrics(metrics)
        }
        return metrics
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Screen observation", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val saveIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_SAVE_FRAME
        }
        val savePendingIntent = PendingIntent.getService(
            this,
            4103,
            saveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return builder.setContentTitle("HayDay AI Farmer")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(null, "Save dataset frame", savePendingIntent).build()
            )
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun stopCapture() {
        val oldProjection = projection
        projection = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        workerThread?.quitSafely()
        workerThread = null
        oldProjection?.stop()
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.hayday.aifarmer.capture.START"
        const val ACTION_STOP = "com.hayday.aifarmer.capture.STOP"
        const val ACTION_SAVE_FRAME = "com.hayday.aifarmer.capture.SAVE_FRAME"
        const val EXTRA_RESULT_CODE = "capture_result_code"
        const val EXTRA_RESULT_DATA = "capture_result_data"
        private const val CHANNEL_ID = "hayday_screen_observation"
        private const val NOTIFICATION_ID = 4102
        private const val TAG = "ScreenCaptureService"
        private const val RESULT_CANCELED = 0
        private const val RESULT_OK = -1
    }
}
