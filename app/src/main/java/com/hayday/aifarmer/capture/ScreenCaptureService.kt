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
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.Gravity
import android.view.MotionEvent
import android.widget.TextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import kotlin.math.max
import com.hayday.aifarmer.vision.FrameBitmapConverter
import com.hayday.aifarmer.vision.VisionFramePipeline
import com.hayday.aifarmer.vision.TfliteModelRuntime
import com.hayday.aifarmer.vision.ModelContract
import com.hayday.aifarmer.vision.BitmapPatchLandmarkMatcher
import com.hayday.aifarmer.agent.SceneRegistrationEstimator
import com.hayday.aifarmer.agent.ScaleTranslationRegistrationEstimator
import com.hayday.aifarmer.agent.FarmGoalParser

/** Live screen observation with explicit, user-started teaching sessions. Teaching frames are stored privately only while a session is active. */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var frameCount = 0
    private var modelRuntime: TfliteModelRuntime? = null
    private var visionPipeline = VisionFramePipeline()
    private val landmarkMatcher = BitmapPatchLandmarkMatcher()
    private val registrationEstimator = SceneRegistrationEstimator()
    private val scaleRegistrationEstimator = ScaleTranslationRegistrationEstimator()
    private var previousRegistrationFrame: android.graphics.Bitmap? = null
    private var registrationFrameCount = 0
    private val saveNextFrame = AtomicBoolean(false)
    @Volatile private var teachingActive = false
    private var teachingDirectory: File? = null
    private var teachingSkillName: String = ""
    private var teachingStartedElapsed = 0L
    private var lastTeachingFrameElapsed = 0L
    private var teachingFrameIndex = 0
    private var teachingMarkerCount = 0
    private var floatingButton: TextView? = null
    private var floatingPanel: LinearLayout? = null
    private var floatingStatusText: TextView? = null
    private var floatingCommandResult: TextView? = null
    private val farmGoalParser = FarmGoalParser()
    private var floatingParams: WindowManager.LayoutParams? = null
    private var windowManager: WindowManager? = null
    private val mainHandler = Handler(Looper.getMainLooper())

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
            val loadedRuntime = TfliteModelRuntime.load(this)
            val contract = ModelContract.load(this)
            val contractError = when {
                loadedRuntime == null -> "Model file missing or invalid"
                contract == null -> "Model metadata missing or invalid"
                else -> contract.validate(loadedRuntime)
            }
            if (contractError == null) {
                modelRuntime = loadedRuntime
                visionPipeline = VisionFramePipeline(runtime = modelRuntime)
            } else {
                loadedRuntime?.close()
                modelRuntime = null
                visionPipeline = VisionFramePipeline(configurationError = contractError)
                Log.w(TAG, "Model disabled: $contractError")
            }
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
                    if (teachingActive) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastTeachingFrameElapsed >= TEACHING_FRAME_INTERVAL_MS) {
                            lastTeachingFrameElapsed = now
                            try { saveTeachingFrame(image, now) }
                            catch (error: Exception) { Log.w(TAG, "Teaching frame save failed", error) }
                        }
                    }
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
                            val scaledWidth = 360
                            val scaledHeight = (bitmap.height * scaledWidth.toFloat() / bitmap.width).toInt().coerceAtLeast(1)
                            val registrationFrame = android.graphics.Bitmap.createScaledBitmap(
                                bitmap, scaledWidth, scaledHeight, true
                            )
                            val previousFrame = previousRegistrationFrame
                            val matches = if (previousFrame == null) emptyList()
                                else landmarkMatcher.match(previousFrame, registrationFrame)
                            val scaleRegistration = if (matches.isEmpty()) null
                                else scaleRegistrationEstimator.estimate(matches)
                            val translationRegistration = if (scaleRegistration?.stable == true || matches.isEmpty()) null
                                else registrationEstimator.estimate(matches)
                            previousRegistrationFrame?.recycle()
                            previousRegistrationFrame = registrationFrame
                            registrationFrameCount++
                            val registrationStatus = when {
                                registrationFrameCount == 1 -> "waiting for second view"
                                scaleRegistration?.stable == true ->
                                    "stable • scale x${String.format(Locale.US, "%.2f", scaleRegistration.scale)} • ${scaleRegistration.inlierCount}/${scaleRegistration.totalMatches} landmarks"
                                translationRegistration?.stable == true ->
                                    "stable • translation only • ${translationRegistration.inlierCount}/${translationRegistration.totalMatches} landmarks"
                                scaleRegistration != null ->
                                    "uncertain • scale model ${scaleRegistration.inlierCount}/${scaleRegistration.totalMatches} inliers"
                                translationRegistration != null ->
                                    "uncertain • translation model ${translationRegistration.inlierCount}/${translationRegistration.totalMatches} inliers"
                                else -> "insufficient visual matches"
                            }
                            val modelStatus = result.modelStatus
                            val message = "Vision input OK • ${result.width}×${result.height} • frame $frameCount • plots: ${result.detectedPlots} • model: $modelStatus • outputs: ${result.outputTensorCount} • registration: $registrationStatus • light $brightness/255"
                            Log.i(TAG, message)
                            updateNotification(message)
                            val overlayDetails = "Model: ${result.modelStatus}\nScene registration: $registrationStatus\nOutput tensors: ${result.outputTensorCount}\nDecoder: pending\nPlot detection unavailable"
                            updateFloatingStatus(overlayDetails)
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
            showFloatingSaveButton()
            updateNotification("Screen observation active. Open the assistant and start a teaching session before demonstrating a skill.")
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start screen capture", error)
            updateNotification("Screen capture failed: ${error.localizedMessage ?: "unknown error"}")
            stopCapture()
            stopSelf()
        }
    }

    private fun showFloatingSaveButton() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !android.provider.Settings.canDrawOverlays(this)) {
            updateNotification("Capture active. Enable display-over-other-apps permission for the floating assistant.")
            return
        }
        if (floatingButton != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val button = TextView(this).apply {
            text = "🌾 AI"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(0xdd3949ab.toInt())
            contentDescription = "Open HayDay AI Farmer assistant panel"
            setPadding(18, 14, 18, 14)
            setOnClickListener { toggleFloatingPanel() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 220
        }
        button.setOnTouchListener(object : android.view.View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0
            private var moved = false
            override fun onTouch(view: android.view.View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downX).toInt()
                        val dy = (event.rawY - downY).toInt()
                        if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                        params.x = (startX - dx).coerceAtLeast(0)
                        params.y = (startY + dy).coerceAtLeast(0)
                        wm.updateViewLayout(view, params)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) view.performClick()
                        return true
                    }
                }
                return false
            }
        })

        val statusText = TextView(this).apply {
            text = listOf("Capture: active", "Model: not installed", "Plot detection unavailable").joinToString(separator = "\n")
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(12, 12, 12, 12)
        }
        val saveButton = Button(this).apply {
            text = "Save dataset frame"
            setOnClickListener {
                if (projection != null) {
                    saveNextFrame.set(true)
                    updateNotification("Dataset save armed. Waiting for the next frame…")
                } else {
                    updateNotification("Screen capture is not active.")
                }
            }
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 10, 14, 10)
            setBackgroundColor(0xee202a44.toInt())
            addView(TextView(this@ScreenCaptureService).apply {
                text = "HayDay AI Farmer"
                textSize = 17f
                setTextColor(android.graphics.Color.WHITE)
            })
            addView(statusText)
            val commandInput = EditText(this@ScreenCaptureService).apply {
                hint = "Command: plant wheat / ازرع قمح"
                textSize = 14f
                setSingleLine(false)
                setTextColor(android.graphics.Color.WHITE)
                setHintTextColor(0xffbbbbbb.toInt())
                setPadding(10, 8, 10, 8)
                backgroundTintList = android.content.res.ColorStateList.valueOf(0xff9fa8da.toInt())
            }
            addView(commandInput)
            addView(Button(this@ScreenCaptureService).apply {
                text = "Start teaching this skill"
                setOnClickListener { beginTeachingSession(commandInput.text.toString()) }
            })
            addView(Button(this@ScreenCaptureService).apply {
                text = "Finish teaching"
                setOnClickListener { finishTeachingSession() }
            })
            val actionLabelInput = EditText(this@ScreenCaptureService).apply {
                hint = "What action are you demonstrating? e.g. select wheat"
                textSize = 14f
                setSingleLine(false)
                setTextColor(android.graphics.Color.WHITE)
                setHintTextColor(0xffbbbbbb.toInt())
                setPadding(10, 8, 10, 8)
                backgroundTintList = android.content.res.ColorStateList.valueOf(0xff9fa8da.toInt())
            }
            addView(actionLabelInput)
            addView(Button(this@ScreenCaptureService).apply {
                text = "Mark action start"
                setOnClickListener { recordActionMarker("START", actionLabelInput.text.toString()) }
            })
            addView(Button(this@ScreenCaptureService).apply {
                text = "Mark action complete"
                setOnClickListener { recordActionMarker("END", actionLabelInput.text.toString()) }
            })
            addView(Button(this@ScreenCaptureService).apply {
                text = "Understand command"
                setOnClickListener {
                    val parsed = farmGoalParser.parse(commandInput.text.toString())
                    floatingCommandResult?.text = if (parsed.requiresClarification) {
                        "Need clarification: ${parsed.message}"
                    } else {
                        "Understood: ${parsed.message}\\nWaiting for trained field detection. No game action sent."
                    }
                }
            })
            addView(TextView(this@ScreenCaptureService).apply {
                text = "Command interpretation: not checked"
                textSize = 12f
                setTextColor(android.graphics.Color.WHITE)
                setPadding(8, 6, 8, 6)
                floatingCommandResult = this
            })
            addView(saveButton)
            addView(TextView(this@ScreenCaptureService).apply {
                text = "Teaching stores screen frames and your labelled action markers only. It never records touch coordinates or replays gestures."
                textSize = 11f
                setTextColor(0xffdddddd.toInt())
            })
        }
        val panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 290
        }
        try {
            wm.addView(button, params)
            wm.addView(panel, panelParams)
            panel.visibility = android.view.View.GONE
            floatingButton = button
            floatingParams = params
            floatingPanel = panel
            floatingStatusText = statusText
        } catch (error: Exception) {
            try { wm.removeView(button) } catch (_: Exception) { }
            try { wm.removeView(panel) } catch (_: Exception) { }
            Log.w(TAG, "Could not display floating assistant", error)
            updateNotification("Floating assistant could not be displayed: ${error.localizedMessage ?: "unknown error"}")
        }
    }

    private fun beginTeachingSession(skillName: String) {
        if (projection == null) {
            updateNotification("Start screen observation before teaching a skill.")
            return
        }
        if (teachingActive) {
            updateNotification("A teaching session is already active. Finish it first.")
            return
        }
        val name = skillName.trim().ifBlank { "unnamed_skill" }
        val safeName = name.replace(Regex("[^A-Za-z0-9_-]"), "_").take(48)
        val sessionId = "demo_" + System.currentTimeMillis()
        val directory = File(filesDir, "dataset/teaching_sessions/" + sessionId + "/frames")
        if (!directory.mkdirs() && !directory.isDirectory) {
            updateNotification("Could not create a private teaching session folder.")
            return
        }
        File(directory.parentFile, "session.txt").writeText(
            "session_id=" + sessionId + "\nskill_name=" + name +
                "\nsource=live_screen_observation\nstarted_at_epoch_ms=" + System.currentTimeMillis() +
                "\nnote=Visual evidence only; touch coordinates and gestures are not recorded.\n"
        )
        File(directory.parentFile, "frames.csv").writeText("frame_index,filename,elapsed_ms,epoch_ms\n")
        File(directory.parentFile, "action_markers.csv").writeText(
            "marker_index,phase,action_label,elapsed_ms,epoch_ms,frames_captured\n"
        )
        teachingDirectory = directory
        teachingSkillName = name
        teachingStartedElapsed = SystemClock.elapsedRealtime()
        lastTeachingFrameElapsed = 0L
        teachingFrameIndex = 0
        teachingMarkerCount = 0
        teachingActive = true
        updateFloatingStatus("TEACHING: " + name + "\nLive visual observations are being collected. Perform the skill, then tap Finish teaching.")
        updateNotification("Teaching started: " + safeName + ". Perform the skill, then finish teaching.")
    }

    /**
     * Records a user-labelled semantic action boundary. This is timestamped
     * teaching metadata, not a touch event, screen coordinate, or executable macro.
     */
    private fun recordActionMarker(phase: String, actionLabel: String) {
        if (!teachingActive) {
            updateNotification("Start a teaching session before marking an action.")
            return
        }
        val label = actionLabel.trim()
        if (label.isBlank()) {
            updateNotification("Enter a short action description before marking its boundary.")
            return
        }
        val sessionDirectory = teachingDirectory?.parentFile
        if (sessionDirectory == null) {
            updateNotification("Teaching session storage is unavailable.")
            return
        }
        val elapsed = SystemClock.elapsedRealtime() - teachingStartedElapsed
        val safeLabel = label.replace("\\r", " ").replace("\\n", " ").replace(",", ";")
        val row = listOf(
            teachingMarkerCount.toString(),
            phase,
            safeLabel,
            elapsed.toString(),
            System.currentTimeMillis().toString(),
            teachingFrameIndex.toString()
        ).joinToString(",")
        try {
            File(sessionDirectory, "action_markers.csv").appendText(row + "\\n")
            teachingMarkerCount++
            updateFloatingStatus(
                "TEACHING: " + teachingSkillName + "\\n" +
                    "Marked " + phase.lowercase(Locale.US) + ": " + safeLabel +
                    "\\nAction boundaries are user labels, not inferred causes."
            )
            updateNotification("Action " + phase.lowercase(Locale.US) + " marker saved.")
        } catch (error: Exception) {
            Log.w(TAG, "Could not save teaching action marker", error)
            updateNotification("Could not save action marker: " + (error.localizedMessage ?: "storage error"))
        }
    }

    private fun saveTeachingFrame(image: Image, elapsedNow: Long) {
        val directory = teachingDirectory ?: return
        val bitmap = FrameBitmapConverter.toBitmap(image)
        try {
            val index = teachingFrameIndex++
            val filename = "frame_" + index.toString().padStart(5, '0') + ".jpg"
            val file = File(directory, filename)
            FileOutputStream(file).use { output ->
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, output)) {
                    "Could not compress teaching frame"
                }
            }
            val elapsed = elapsedNow - teachingStartedElapsed
            File(directory.parentFile, "frames.csv").appendText(
                index.toString() + "," + filename + "," + elapsed + "," + System.currentTimeMillis() + "\n"
            )
            if (index == 0 || index % 10 == 0) {
                updateFloatingStatus("TEACHING: " + teachingSkillName + "\nCaptured " + teachingFrameIndex + " visual observations. No touch coordinates are stored.")
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun finishTeachingSession() {
        if (!teachingActive) {
            updateNotification("No teaching session is active.")
            return
        }
        teachingActive = false
        val directory = teachingDirectory
        val elapsed = SystemClock.elapsedRealtime() - teachingStartedElapsed
        directory?.parentFile?.let { sessionDirectory ->
            File(sessionDirectory, "session.txt").appendText(
                "finished_at_epoch_ms=" + System.currentTimeMillis() +
                    "\nduration_ms=" + elapsed + "\nframes=" + teachingFrameIndex +
                    "\naction_markers=" + teachingMarkerCount +
                    "\nstatus=awaiting_review_and_semantic_annotation\n"
            )
        }
        val count = teachingFrameIndex
        val markerCount = teachingMarkerCount
        val name = teachingSkillName
        teachingDirectory = null
        teachingSkillName = ""
        teachingMarkerCount = 0
        updateFloatingStatus(
            "Teaching captured: " + name + "\n" + count + " frames and " + markerCount +
                " action markers saved. Semantic analysis is still required."
        )
        updateNotification(
            "Teaching capture finished: " + count + " frames and " + markerCount +
                " user action markers saved privately. Semantic analysis is still required."
        )
    }

    private fun toggleFloatingPanel() {
        val panel = floatingPanel ?: return
        panel.visibility = if (panel.visibility == android.view.View.VISIBLE)
            android.view.View.GONE else android.view.View.VISIBLE
    }

    private fun updateFloatingStatus(details: String) {
        mainHandler.post {
            floatingStatusText?.text = listOf("Capture: active", details.replace("\\n", "\n")).joinToString(separator = "\n")
        }
    }

    private fun removeFloatingSaveButton() {
        val button = floatingButton
        val panel = floatingPanel
        try { if (button != null) windowManager?.removeView(button) } catch (_: Exception) { }
        try { if (panel != null) windowManager?.removeView(panel) } catch (_: Exception) { }
        floatingButton = null
        floatingPanel = null
        floatingStatusText = null
        floatingParams = null
        windowManager = null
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
        if (teachingActive) finishTeachingSession()
        removeFloatingSaveButton()
        val oldProjection = projection
        projection = null
        previousRegistrationFrame?.recycle()
        previousRegistrationFrame = null
        registrationFrameCount = 0
        modelRuntime?.close()
        modelRuntime = null
        visionPipeline = VisionFramePipeline()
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
        private const val TEACHING_FRAME_INTERVAL_MS = 500L
        private const val TAG = "ScreenCaptureService"
        private const val RESULT_CANCELED = 0
        private const val RESULT_OK = -1
    }
}
