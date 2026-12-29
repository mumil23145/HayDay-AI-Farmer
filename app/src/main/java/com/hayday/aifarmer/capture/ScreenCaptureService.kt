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
import java.io.ByteArrayOutputStream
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
import com.hayday.aifarmer.agent.FarmConversationEngine
import com.hayday.aifarmer.agent.TeachingSessionReview
import com.hayday.aifarmer.control.FarmAccessibilityService
import com.hayday.aifarmer.ai.ChatGptPlanAuth
import com.hayday.aifarmer.ai.ChatGptVisionProvider
import com.hayday.aifarmer.agent.MultimodalAnalysisRequest
import com.hayday.aifarmer.agent.MultimodalFrame
import com.hayday.aifarmer.agent.AgentUnderstandingKind
import com.hayday.aifarmer.agent.ConfirmedSkillMemory
import com.hayday.aifarmer.agent.SkillMemoryStore
import com.hayday.aifarmer.agent.ProposedGameGesture
import com.hayday.aifarmer.agent.ProposedGestureType
import com.hayday.aifarmer.control.GameActionSafetyGate
import java.util.concurrent.Executors
import java.util.UUID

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
    private var lastTeachingSessionReview: String? = null
    private var floatingButton: TextView? = null
    private var floatingPanel: android.view.View? = null
    private var floatingStatusText: TextView? = null
    private var floatingCommandResult: TextView? = null
    private val conversationEngine = FarmConversationEngine()
    private val skillMemoryStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { SkillMemoryStore(this) }
    @Volatile private var pendingSkillConfirmation: ConfirmedSkillMemory? = null
    private var floatingParams: WindowManager.LayoutParams? = null
    private var windowManager: WindowManager? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val aiExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var latestAiFrameBytes: ByteArray? = null
    @Volatile private var latestAiFrameCapturedAtMillis = 0L
    @Volatile private var latestAiFrameId = 0L
    @Volatile private var latestAiFrameWidth = 0
    @Volatile private var latestAiFrameHeight = 0
    @Volatile private var pendingActionVerification: String? = null
    @Volatile private var pendingActionAtElapsed = 0L
    private val verificationInFlight = AtomicBoolean(false)
    @Volatile private var aiObservationMode = false
    private val aiObservationInFlight = AtomicBoolean(false)
    private var lastAiObservationElapsed = 0L
    @Volatile private var chatGptVisionProvider: ChatGptVisionProvider? = null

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
                            // Keep only the latest compact frame for an explicit ChatGPT request.
                            // Frames are not uploaded continuously or stored by this path.
                            try {
                                val frameBuffer = ByteArrayOutputStream()
                                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 68, frameBuffer)
                                latestAiFrameBytes = frameBuffer.toByteArray()
                                latestAiFrameCapturedAtMillis = System.currentTimeMillis()
                                latestAiFrameId = frameCount.toLong()
                                latestAiFrameWidth = bitmap.width
                                latestAiFrameHeight = bitmap.height
                                maybeVerifyPendingAction()
                                maybeObserveWithChatGpt()
                            } catch (frameError: Exception) {
                                Log.w(TAG, "Could not prepare the latest ChatGPT frame", frameError)
                            }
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
                            val message = "Vision input OK • ${result.width}×${result.height} • frame $frameCount • plot detections: ${result.plotDetectionStatus} • model: $modelStatus • outputs: ${result.outputTensorCount} • registration: $registrationStatus • light $brightness/255"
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
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        fun surface(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
        fun styledButton(title: String, primary: Boolean = false, danger: Boolean = false, action: () -> Unit) =
            Button(this).apply {
                text = title
                isAllCaps = false
                textSize = 13f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(when {
                    primary -> android.graphics.Color.WHITE
                    danger -> android.graphics.Color.rgb(157, 69, 54)
                    else -> android.graphics.Color.rgb(43, 91, 59)
                })
                minHeight = dp(46)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = surface(
                    when {
                        primary -> android.graphics.Color.rgb(55, 133, 78)
                        danger -> android.graphics.Color.rgb(250, 235, 229)
                        else -> android.graphics.Color.rgb(232, 242, 229)
                    }, 13
                )
                stateListAnimator = null
                elevation = 0f
                setOnClickListener { action() }
            }
        fun heading(value: String, size: Float, color: Int, bold: Boolean = false) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(dp(2), dp(4), dp(2), dp(4))
            }

        val button = TextView(this).apply {
            text = "🌾  FARM AI"
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            background = surface(android.graphics.Color.rgb(43, 112, 65), 24)
            contentDescription = "Open HayDay AI Farmer assistant panel"
            setPadding(dp(16), dp(12), dp(16), dp(12))
            elevation = dp(7).toFloat()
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
            x = dp(16)
            y = dp(220)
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
                        if (kotlin.math.abs(dx) > dp(8) || kotlin.math.abs(dy) > dp(8)) moved = true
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
            text = "●  Screen observation active\nModel: not installed\nPlot detection: unavailable"
            textSize = 12f
            setTextColor(android.graphics.Color.rgb(229, 239, 226))
            setLineSpacing(dp(3).toFloat(), 1.05f)
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = surface(android.graphics.Color.rgb(48, 70, 53), 12)
        }
        val saveButton = styledButton("Save farm screenshot") {
            if (projection != null) {
                saveNextFrame.set(true)
                updateNotification("Dataset save armed. Waiting for the next frame…")
            } else updateNotification("Screen capture is not active.")
        }

        lateinit var controlButton: Button
        controlButton = styledButton(
            if (FarmAccessibilityService.isExecutionArmed()) "Disarm game control"
            else "Arm game control"
        ) {
            if (!FarmAccessibilityService.isConnected()) {
                startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                updateNotification("Enable HayDay AI Farmer under Android Accessibility settings, then return and arm game control.")
            } else {
                val nextArmed = !FarmAccessibilityService.isExecutionArmed()
                if (FarmAccessibilityService.setExecutionArmed(nextArmed)) {
                    controlButton.text = if (nextArmed) "Disarm game control" else "Arm game control"
                    updateFloatingStatus(
                        if (nextArmed) "GAME CONTROL ARMED by user. Gestures are available to the agent."
                        else "GAME CONTROL DISARMED. No game gestures can be dispatched."
                    )
                    updateNotification(if (nextArmed) "Game control armed by user." else "Game control disarmed.")
                }
            }
        }
        val chatHistory = TextView(this).apply {
            text = "FARM AI  •  READY\nمرحباً! اكتب أمراً أو علّمني ما تراه في المزرعة.\n\nجرّب: مساعدة"
            textSize = 12f
            setTextColor(android.graphics.Color.rgb(236, 243, 232))
            setLineSpacing(dp(4).toFloat(), 1.05f)
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = surface(android.graphics.Color.rgb(48, 70, 53), 12)
        }
        val chatScroll = android.widget.ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            overScrollMode = android.view.View.OVER_SCROLL_ALWAYS
            isNestedScrollingEnabled = true
            // The chat is a scrollable region inside the panel's own ScrollView.
            // Keep the outer panel from stealing vertical gestures that start
            // over the conversation, so long ChatGPT replies remain readable.
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
            addView(chatHistory, android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val chatInput = EditText(this).apply {
            hint = "اكتب أمراً أو وصفاً للحقل..."
            textSize = 13f
            setSingleLine(false)
            minLines = 1
            maxLines = 3
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(0xffc3d0c1.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = surface(android.graphics.Color.rgb(54, 76, 59), 12)
        }
        fun appendChat(userText: String, assistantText: String) {
            chatHistory.append("\n\nأنت: " + userText + "\nFARM AI: " + assistantText)
            chatScroll.post { chatScroll.fullScroll(android.view.View.FOCUS_DOWN) }
        }
        fun appendAssistantReply(assistantText: String) {
            chatHistory.append("\n\nFARM AI: " + assistantText)
            chatScroll.post { chatScroll.fullScroll(android.view.View.FOCUS_DOWN) }
        }
        fun saveTeachingNote(label: String): String {
            if (!teachingActive) {
                updateFloatingStatus("ابدأ جلسة تعليم أولاً حتى أربط الوصف بإطار محفوظ.")
                return "لم يُحفظ الوصف؛ لا توجد جلسة تعليم نشطة."
            }
            val framesDirectory = teachingDirectory
            val sessionDirectory = framesDirectory?.parentFile
            if (framesDirectory == null || sessionDirectory == null) {
                return "تعذر الوصول إلى مجلد جلسة التعليم."
            }
            if (teachingFrameIndex <= 0) {
                return "لم يُحفظ الوصف بعد؛ انتظر التقاط أول إطار أو استخدم حفظ صورة أولاً."
            }
            val frameIndex = teachingFrameIndex - 1
            val frameName = "frame_" + frameIndex.toString().padStart(5, '0') + ".jpg"
            if (!File(framesDirectory, frameName).isFile) {
                return "لم يُحفظ الوصف؛ الإطار الأخير غير موجود على القرص."
            }
            val elapsed = SystemClock.elapsedRealtime() - teachingStartedElapsed
            val file = File(sessionDirectory, "teaching_notes.csv")
            if (!file.exists()) file.writeText("note_index,label,frame_index,frame_filename,annotation_elapsed_ms,epoch_ms\n")
            val noteIndex = (file.readLines().size - 1).coerceAtLeast(0)
            val safeLabel = label.replace(",", ";").replace("\n", " ").replace("\r", " ")
            file.appendText("$noteIndex,$safeLabel,$frameIndex,$frameName,$elapsed,${System.currentTimeMillis()}\n")
            updateFloatingStatus("تم حفظ وصف المستخدم: $label\nالإطار المرتبط: $frameName. يلزم التحقق اليدوي من الصورة.")
            return "تم حفظ الوصف وربطه بالإطار $frameName. راجع الصورة يدوياً قبل اعتماده كتسمية تدريب."
        }
        fun sendChatMessage() {
            val message = chatInput.text.toString().trim()
            if (message.isBlank()) return
            chatInput.setText("")
            val pending = pendingSkillConfirmation
            if (pending != null && isSkillConfirmation(message)) {
                try {
                    skillMemoryStore.saveConfirmed(pending.copy(confirmedAtMillis = System.currentTimeMillis()))
                    pendingSkillConfirmation = null
                    appendChat(message, "أكدتَ فهمي وحفظت المهارة «${pending.name}» في الذاكرة المحلية. سأسترجع ملخصها عندما تطلبها لاحقاً.")
                } catch (error: Exception) {
                    appendChat(message, "لم أتمكن من حفظ المهارة: ${error.message ?: "خطأ في التخزين"}. لم أفقد العرض المسجل.")
                }
                return
            }
            if (pending != null && isSkillCorrection(message)) {
                pendingSkillConfirmation = null
            }
            val reply = conversationEngine.interpret(message, teachingActive)
            var response = reply.message
            when (reply.kind) {
                FarmConversationEngine.Kind.HELP, FarmConversationEngine.Kind.UNKNOWN, FarmConversationEngine.Kind.CLARIFY, FarmConversationEngine.Kind.PLAN_TASK -> Unit
                FarmConversationEngine.Kind.CHECK_UNDERSTANDING,
                FarmConversationEngine.Kind.REPEAT_SKILL -> Unit
                FarmConversationEngine.Kind.TEACHING_NOTE -> {
                    response = saveTeachingNote("شرح المستخدم: " + reply.value)
                }
                FarmConversationEngine.Kind.START_TEACHING -> {
                    val alreadyActive = teachingActive
                    if (!alreadyActive) beginTeachingSession(reply.value.ifBlank { "chat_taught_skill" })
                    response = when {
                        alreadyActive -> "هناك جلسة تعليم نشطة بالفعل. أكمل العرض الحالي أو أنهِ الجلسة قبل بدء مهارة جديدة."
                        teachingActive -> reply.message + "\nبدأت الجلسة. نفّذ المهارة واشرح لي ما يحدث، وسأحفظ الإطارات وملاحظاتك."
                        else -> "لم أتمكن من بدء الجلسة. تحقق من حالة التقاط الشاشة."
                    }
                }
                FarmConversationEngine.Kind.FINISH_TEACHING -> {
                    val wasActive = teachingActive
                    finishTeachingSession()
                    response = if (wasActive) "انتهت الجلسة وحُفظت الإطارات والعلامات." else "لا توجد جلسة تعليم نشطة."
                }
                FarmConversationEngine.Kind.MARK_START, FarmConversationEngine.Kind.MARK_END -> {
                    val label = reply.value.ifBlank { "demonstrated_action" }
                    val wasActive = teachingActive
                    response = if (wasActive) {
                        recordActionMarker(
                            if (reply.kind == FarmConversationEngine.Kind.MARK_START) "START" else "END",
                            label
                        )
                        "تم تسجيل العلامة: $label."
                    } else {
                        "لم تُسجّل العلامة؛ ابدأ جلسة التعليم أولاً."
                    }
                }
                FarmConversationEngine.Kind.LABEL_EMPTY -> { response = saveTeachingNote("empty_plot") }
                FarmConversationEngine.Kind.LABEL_GROWING -> { response = saveTeachingNote("growing_wheat") }
                FarmConversationEngine.Kind.LABEL_RIPE -> { response = saveTeachingNote("ripe_wheat") }
                FarmConversationEngine.Kind.REVIEW -> {
                    response = if (teachingActive) {
                        buildTeachingReview(
                            teachingDirectory?.parentFile, teachingSkillName,
                            teachingFrameIndex, teachingMarkerCount
                        )
                    } else {
                        lastTeachingSessionReview
                            ?: "لا توجد جلسة تعليم نشطة أو جلسة سابقة متاحة للمراجعة."
                    }
                }
                FarmConversationEngine.Kind.SAVE_FRAME -> {
                    if (projection != null) { saveNextFrame.set(true); response = "تم طلب حفظ الإطار التالي." }
                    else response = "التقاط الشاشة غير نشط."
                }
            }
            val requiresChatGpt = reply.kind in setOf(
                // The local layer may handle explicit recording controls, but general
                // help and open-ended questions must reach the single reasoning model.
                FarmConversationEngine.Kind.HELP,
                FarmConversationEngine.Kind.START_TEACHING,
                FarmConversationEngine.Kind.PLAN_TASK,
                FarmConversationEngine.Kind.TEACHING_NOTE,
                FarmConversationEngine.Kind.CHECK_UNDERSTANDING,
                FarmConversationEngine.Kind.REPEAT_SKILL,
                FarmConversationEngine.Kind.CLARIFY,
                FarmConversationEngine.Kind.UNKNOWN
            )
            if (!requiresChatGpt) {
                appendChat(message, response)
            } else {
                val connected = ChatGptPlanAuth(this@ScreenCaptureService)
                    .currentSession()?.canUseChatGptPlan == true
                when {
                    !connected -> appendChat(
                        message,
                        "لفهم الشاشة والرد بذكاء ChatGPT، اربط حسابك أولاً من زر «Connect ChatGPT plan» في الصفحة الرئيسية. لم أرسل الصورة إلى أي جهة."
                    )
                    else -> {
                        // One reasoning provider handles both ordinary conversation and game-aware requests.
                        // Only game-related requests need a fresh unobstructed screenshot.
                        val needsGameScreenshot = isGameRelatedMessage(message)
                        val panelWasVisible = floatingPanel?.visibility == android.view.View.VISIBLE
                        val buttonWasVisible = floatingButton?.visibility == android.view.View.VISIBLE
                        if (needsGameScreenshot) {
                            floatingPanel?.visibility = android.view.View.GONE
                            floatingButton?.visibility = android.view.View.GONE
                        }
                        if (needsGameScreenshot) appendChat(message, "أخفيت لوحة المساعد مؤقتاً لالتقاط صورة واضحة للمزرعة…")
                        else appendChat(message, "أفكر في سؤالك…")
                        aiExecutor.execute {
                            try {
                                if (needsGameScreenshot) Thread.sleep(900L)
                                val frameBytes = if (needsGameScreenshot) latestAiFrameBytes?.copyOf() else null
                                val frameTime = if (needsGameScreenshot) latestAiFrameCapturedAtMillis else 0L
                                val frameId = latestAiFrameId
                                val frameWidth = latestAiFrameWidth
                                val frameHeight = latestAiFrameHeight
                                if (needsGameScreenshot && (frameBytes == null || frameTime <= 0L ||
                                    System.currentTimeMillis() - frameTime !in 0L..5_000L)) {
                                    mainHandler.post {
                                        if (buttonWasVisible) floatingButton?.visibility = android.view.View.VISIBLE
                                        if (panelWasVisible) floatingPanel?.visibility = android.view.View.VISIBLE
                                        appendAssistantReply("لم تصل صورة جديدة بعد إخفاء اللوحة. أبقِ مشاركة الشاشة نشطة ثم أعد المحاولة.")
                                    }
                                    return@execute
                                }
                                if (needsGameScreenshot) mainHandler.post { appendChat("", "أحلل لقطة المزرعة الواضحة باستخدام ChatGPT…") }
                                try {
                                val provider = chatGptVisionProvider
                                    ?: ChatGptVisionProvider(this@ScreenCaptureService).also {
                                        chatGptVisionProvider = it
                                    }
                                val result = provider.analyze(
                                    MultimodalAnalysisRequest(
                                        userMessage = message,
                                        frame = if (needsGameScreenshot && frameBytes != null) MultimodalFrame(
                                            frameId = frameId,
                                            capturedAtMillis = frameTime,
                                            mimeType = "image/jpeg",
                                            imageBytes = frameBytes,
                                            width = frameWidth,
                                            height = frameHeight
                                        ) else null,
                                        knownSkills = skillMemoryStore.loadAll().map {
                                            "${it.name}: ${it.summary}"
                                        }
                                    )
                                )
                                val answer = when (result.kind) {
                                    AgentUnderstandingKind.CLARIFICATION ->
                                        result.interpretation + (result.clarificationQuestion?.let { "\n\nسؤالي: $it" } ?: "")
                                    AgentUnderstandingKind.UNSUPPORTED ->
                                        "هذه العملية غير مدعومة حالياً. " + result.interpretation
                                    AgentUnderstandingKind.UNCERTAIN ->
                                        "لست متأكداً بما يكفي. " + result.interpretation +
                                            (result.clarificationQuestion?.let { "\n\nللتوضيح: $it" } ?: "")
                                    AgentUnderstandingKind.INTERPRETATION -> result.interpretation
                                }
                                if (reply.kind == FarmConversationEngine.Kind.CHECK_UNDERSTANDING &&
                                    teachingActive && result.kind == AgentUnderstandingKind.INTERPRETATION) {
                                    val steps = result.interpretation.lines()
                                        .map { it.trim().removePrefix("-").trim() }
                                        .filter { it.isNotBlank() }
                                    pendingSkillConfirmation = ConfirmedSkillMemory(
                                        id = UUID.randomUUID().toString(),
                                        name = teachingSkillName.ifBlank { "مهارة معروضة" },
                                        trigger = teachingSkillName,
                                        summary = result.interpretation,
                                        steps = steps,
                                        confirmedAtMillis = 0L
                                    )
                                }
                                val plotInventory = if (result.detectedPlots.isNotEmpty()) {
                                    val empty = result.detectedPlots.count { it.state == com.hayday.aifarmer.agent.WheatPlotState.EMPTY_PLOT }
                                    val growing = result.detectedPlots.count { it.state == com.hayday.aifarmer.agent.WheatPlotState.GROWING_WHEAT }
                                    val ripe = result.detectedPlots.count { it.state == com.hayday.aifarmer.agent.WheatPlotState.RIPE_WHEAT }
                                    val uncertain = result.detectedPlots.count { it.state == com.hayday.aifarmer.agent.WheatPlotState.UNCERTAIN }
                                    "\n\nالحقول التي حددتها بصرياً: فارغة $empty، قمح نامٍ $growing، قمح ناضج $ripe، غير مؤكدة $uncertain."
                                } else "\n\nلم أتمكن من تحديد حدود قطع فردية في هذه اللقطة."
                                val answerWithPlots = answer + plotInventory
                                val explicitAction = isExplicitGameActionRequest(message)
                                val proposedAction = result.suggestedActions.firstOrNull()
                                val plantingRequest = message.contains("ازرع") || message.contains("زراعة") ||
                                    message.contains("plant", ignoreCase = true)
                                val harvestingRequest = message.contains("احصد") || message.contains("حصاد") ||
                                    message.contains("harvest", ignoreCase = true)
                                // Never infer harvesting as the default for an unrelated or ambiguous command.
                                // A combined harvest-and-plant request must be handled as separate verified cycles.
                                val targetState = when {
                                    plantingRequest && !harvestingRequest ->
                                        com.hayday.aifarmer.agent.WheatPlotState.EMPTY_PLOT
                                    harvestingRequest && !plantingRequest ->
                                        com.hayday.aifarmer.agent.WheatPlotState.RIPE_WHEAT
                                    else -> null
                                }
                                val actionInsideMatchingPlot = proposedAction?.let { action ->
                                    targetState != null && result.detectedPlots.any { plot ->
                                        plot.state == targetState && plot.confidence >= 0.90 &&
                                            action.confidence >= 0.90 &&
                                            action.x in plot.left..plot.right &&
                                            action.y in plot.top..plot.bottom &&
                                            (action.type != com.hayday.aifarmer.agent.ProposedGestureType.SWIPE ||
                                                (action.endX != null && action.endY != null &&
                                                    action.endX in plot.left..plot.right &&
                                                    action.endY in plot.top..plot.bottom))
                                    }
                                } == true
                                if (explicitAction && proposedAction != null && actionInsideMatchingPlot &&
                                    !teachingActive && reply.kind != FarmConversationEngine.Kind.START_TEACHING) {
                                    executeSuggestedAction(proposedAction, frameTime) { actionStatus ->
                                        if (buttonWasVisible) floatingButton?.visibility = android.view.View.VISIBLE
                                        if (panelWasVisible) floatingPanel?.visibility = android.view.View.VISIBLE
                                        appendAssistantReply(
                                            answer + "\n\n" + actionStatus +
                                                if (pendingSkillConfirmation != null &&
                                                    reply.kind == FarmConversationEngine.Kind.CHECK_UNDERSTANDING)
                                                    "\nإذا كان الملخص صحيحاً، قل «نعم، احفظ المهارة». وإذا كان غير صحيح، صحح لي."
                                                else ""
                                        )
                                    }
                                } else {
                                    val actionNote = if (result.suggestedActions.isNotEmpty() && !FarmAccessibilityService.isExecutionArmed())
                                        "\n\nلدي اقتراح حركة، لكن التحكم غير مسلّح. فعّل «Arm game control» بعد تمكين خدمة إمكانية الوصول في Android."
                                    else ""
                                    mainHandler.post {
                                        if (buttonWasVisible) floatingButton?.visibility = android.view.View.VISIBLE
                                        if (panelWasVisible) floatingPanel?.visibility = android.view.View.VISIBLE
                                        appendAssistantReply(
                                            answerWithPlots + actionNote + if (pendingSkillConfirmation != null &&
                                                reply.kind == FarmConversationEngine.Kind.CHECK_UNDERSTANDING)
                                                "\n\nإذا كان الملخص صحيحاً، قل «نعم، احفظ المهارة». وإذا كان غير صحيح، صحح لي."
                                            else ""
                                        )
                                    }
                                }
                            } catch (error: Exception) {
                                Log.w(TAG, "ChatGPT vision request failed", error)
                                val detail = error.message ?: "تعذر إكمال طلب ChatGPT."
                                mainHandler.post {
                                    if (buttonWasVisible) floatingButton?.visibility = android.view.View.VISIBLE
                                    if (panelWasVisible) floatingPanel?.visibility = android.view.View.VISIBLE
                                    appendAssistantReply("تعذر تحليل الشاشة عبر ChatGPT: $detail")
                                }
                            }
                            } catch (captureError: Exception) {
                                Log.w(TAG, "Fresh unobstructed frame capture failed", captureError)
                                mainHandler.post {
                                    if (buttonWasVisible) floatingButton?.visibility = android.view.View.VISIBLE
                                    if (panelWasVisible) floatingPanel?.visibility = android.view.View.VISIBLE
                                    appendAssistantReply("تعذر تجهيز صورة واضحة للمزرعة: ${captureError.message ?: "خطأ غير معروف"}")
                                }
                            }
                        }
                    }
                }
            }
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = surface(android.graphics.Color.rgb(29, 49, 35), 20)
            elevation = dp(12).toFloat()
            addView(LinearLayout(this@ScreenCaptureService).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(heading("🌾  HayDay AI Farmer", 17f, android.graphics.Color.WHITE, true),
                    LinearLayout.LayoutParams(0, -2, 1f))
                // Minimize the large chat panel to the draggable FARM AI bubble.
                // This immediately restores the farm view without stopping capture
                // or ending the current teaching/conversation session.
                addView(TextView(this@ScreenCaptureService).apply {
                    text = "⌄"
                    textSize = 25f
                    setTextColor(android.graphics.Color.rgb(206, 224, 203))
                    gravity = Gravity.CENTER
                    setPadding(dp(9), 0, dp(9), 0)
                    contentDescription = "Minimize assistant and show farm"
                    setOnClickListener { floatingPanel?.visibility = android.view.View.GONE }
                })
                addView(TextView(this@ScreenCaptureService).apply {
                    text = "×"
                    textSize = 24f
                    setTextColor(android.graphics.Color.rgb(206, 224, 203))
                    gravity = Gravity.CENTER
                    setPadding(dp(8), 0, dp(4), 0)
                    contentDescription = "Close assistant panel"
                    setOnClickListener { floatingPanel?.visibility = android.view.View.GONE }
                })
            })
            addView(heading("YOUR FARM COMPANION", 10f, android.graphics.Color.rgb(169, 202, 170), true))
            addView(statusText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(10) })
            addView(heading("CHAT WITH YOUR FARM ASSISTANT", 10f, android.graphics.Color.rgb(169, 202, 170), true))
            addView(chatScroll, LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(7); bottomMargin = dp(8) })
            addView(chatInput, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
            addView(styledButton("Send  •  إرسال", true) { sendChatMessage() },
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            addView(heading("QUICK ACTION", 10f, android.graphics.Color.rgb(169, 202, 170), true))
            addView(saveButton)
            addView(controlButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            addView(heading(
                "Teaching saves screen frames and your labels only. It does not record touch coordinates or replay gestures.",
                10f, android.graphics.Color.rgb(190, 207, 188)
            ).apply { setPadding(dp(3), dp(10), dp(3), dp(2)) })
        }
        // Keep the assistant inside the usable display area and make its full
        // contents vertically scrollable. MATCH_PARENT height follows rotation,
        // so the chat input and screenshot action remain reachable in landscape.
        val panelScroller = android.widget.ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            overScrollMode = android.view.View.OVER_SCROLL_IF_CONTENT_SCROLLS
            clipToPadding = false
            setPadding(0, dp(12), 0, dp(12))
            addView(panel, android.widget.FrameLayout.LayoutParams(-1, -2))
        }
        val panelParams = WindowManager.LayoutParams(
            dp(270),
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            // Keep the assistant interactive inside its own bounds, but let
            // touches outside the panel pass through to Hay Day underneath.
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(8)
            y = 0
                    }
        try {
            wm.addView(button, params)
            wm.addView(panelScroller, panelParams)
            panelScroller.visibility = android.view.View.GONE
            floatingButton = button
            floatingParams = params
            floatingPanel = panelScroller
            floatingStatusText = statusText
        } catch (error: Exception) {
            try { wm.removeView(button) } catch (_: Exception) { }
            try { wm.removeView(panelScroller) } catch (_: Exception) { }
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
        aiObservationMode = true
        lastAiObservationElapsed = 0L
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
        val safeLabel = label.replace("\r", " ").replace("\n", " ").replace(",", ";")
        val row = listOf(
            teachingMarkerCount.toString(),
            phase,
            safeLabel,
            elapsed.toString(),
            System.currentTimeMillis().toString(),
            teachingFrameIndex.toString()
        ).joinToString(",")
        try {
            File(sessionDirectory, "action_markers.csv").appendText(row + "\n")
            teachingMarkerCount++
            updateFloatingStatus(
                "TEACHING: " + teachingSkillName + "\n" +
                    "Marked " + phase.lowercase(Locale.US) + ": " + safeLabel +
                    "\nAction boundaries are user labels, not inferred causes."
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

    private fun buildTeachingReview(
        sessionDirectory: File?,
        skillName: String,
        frameCount: Int,
        markerCount: Int
    ): String {
        val notesFile = sessionDirectory?.let { File(it, "teaching_notes.csv") }
        val notes = try {
            if (notesFile?.isFile == true) TeachingSessionReview.parseNotes(notesFile.readText())
            else emptyList()
        } catch (error: Exception) {
            Log.w(TAG, "Could not read teaching notes for review", error)
            emptyList()
        }
        val markersFile = sessionDirectory?.let { File(it, "action_markers.csv") }
        val markers = try {
            if (markersFile?.isFile == true) TeachingSessionReview.parseActionMarkers(markersFile.readText())
            else emptyList()
        } catch (error: Exception) {
            Log.w(TAG, "Could not read teaching action markers for review", error)
            emptyList()
        }
        return TeachingSessionReview.format(skillName, frameCount, markerCount, notes, markers)
    }

    private fun finishTeachingSession() {
        aiObservationMode = false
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
        lastTeachingSessionReview = buildTeachingReview(
            directory?.parentFile, name, count, markerCount
        )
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

    private fun isGameRelatedMessage(message: String): Boolean {
        val text = message.lowercase(Locale.ROOT)
        val gameTerms = listOf(
            "hay day", "هايداي", "هاي داي", "المزرعة", "المزرعه", "الحقل", "الحقول",
            "قمح", "wheat", "farm", "field", "plant", "harvest", "ازرع", "احصد",
            "حصاد", "اللعبة", "اللعبه", "ماذا ترى", "ما الذي تراه", "ماذا تشاهد",
            "ما الذي يظهر", "الشاشة", "screen", "game", "what do you see",
            "what is on screen", "what's on screen", "describe the screen"
        )
        return gameTerms.any { text.contains(it) }
    }

    private fun isExplicitGameActionRequest(raw: String): Boolean {
        val value = raw.trim().lowercase()
        val explicitPrefixes = listOf(
            "ازرع", "إزرع", "احصد", "إحصد", "نفذ", "نفّذ", "ابدأ التنفيذ",
            "كرر العملية", "أعد العملية", "بع ", "بيع الآن",
            "أريدك أن تزرع", "اريدك ان تزرع", "أريدك أن تحصد", "اريدك ان تحصد",
            "قم بزراعة", "قم بحصاد", "plant ", "plant wheat", "harvest ", "execute ", "sell ", "repeat the process"
        )
        return explicitPrefixes.any { value.startsWith(it) }
    }

    private fun executeSuggestedAction(
        action: ProposedGameGesture,
        frameCapturedAtMillis: Long,
        onFinished: (String) -> Unit
    ) {
        if (pendingActionVerification != null) {
            mainHandler.post { onFinished("أنتظر التحقق من الحركة السابقة قبل تنفيذ حركة جديدة.") }
            return
        }
        val age = System.currentTimeMillis() - frameCapturedAtMillis
        if (!GameActionSafetyGate.canDispatch(
                action,
                explicitlyRequested = true,
                executionArmed = FarmAccessibilityService.isExecutionArmed(),
                frameAgeMillis = age
            )) {
            mainHandler.post {
                onFinished("لم أنفذ الحركة: شروط الأمان غير مكتملة (تأكد من تسليح التحكم وحداثة اللقطة ووضوح الهدف).")
            }
            return
        }

        val buttonWasVisible = floatingButton?.visibility == android.view.View.VISIBLE
        val panelWasVisible = floatingPanel?.visibility == android.view.View.VISIBLE
        mainHandler.post {
            floatingButton?.visibility = android.view.View.GONE
            floatingPanel?.visibility = android.view.View.GONE
            mainHandler.postDelayed({
                val accepted = when (action.type) {
                    ProposedGestureType.TAP -> FarmAccessibilityService.tapNormalized(action.x, action.y)
                    ProposedGestureType.SWIPE -> FarmAccessibilityService.swipeNormalized(
                        action.x, action.y, action.endX ?: -1, action.endY ?: -1,
                        action.durationMillis
                    )
                }
                if (accepted) {
                    pendingActionVerification = action.expectedOutcome
                    pendingActionAtElapsed = SystemClock.elapsedRealtime()
                }
                mainHandler.postDelayed({
                    if (buttonWasVisible) floatingButton?.visibility = android.view.View.VISIBLE
                    if (panelWasVisible) floatingPanel?.visibility = android.view.View.VISIBLE
                    onFinished(
                        if (accepted) "أرسلت حركة ${action.type.name} للعبة. النتيجة لم تُعتبر ناجحة بعد؛ أتحقق من أثرها على الشاشة."
                        else "لم يقبل Android تنفيذ الحركة. لم أعتبر الإجراء ناجحاً."
                    )
                }, action.durationMillis + 250L)
            }, 180L)
        }
    }

    private fun maybeVerifyPendingAction() {
        val expected = pendingActionVerification ?: return
        if (SystemClock.elapsedRealtime() - pendingActionAtElapsed < 1_500L) return
        if (!verificationInFlight.compareAndSet(false, true)) return
        val bytes = latestAiFrameBytes?.copyOf()
        val capturedAt = latestAiFrameCapturedAtMillis
        val frameId = latestAiFrameId
        if (bytes == null || capturedAt <= pendingActionAtElapsed) {
            verificationInFlight.set(false)
            return
        }
        aiExecutor.execute {
            try {
                val provider = chatGptVisionProvider
                    ?: ChatGptVisionProvider(this).also { chatGptVisionProvider = it }
                val result = provider.analyze(
                    MultimodalAnalysisRequest(
                        userMessage = "تحقق من نتيجة الحركة التي أرسلتها للتو. النتيجة المتوقعة: $expected. افحص لقطة الشاشة الحالية فقط، وحدد هل ظهر الأثر المتوقع بوضوح. إذا لم يكن الدليل كافياً، اجعل outcome_verified=null.",
                        frame = MultimodalFrame(
                            frameId = frameId,
                            capturedAtMillis = capturedAt,
                            mimeType = "image/jpeg",
                            imageBytes = bytes,
                            width = latestAiFrameWidth,
                            height = latestAiFrameHeight
                        ),
                        knownSkills = skillMemoryStore.loadAll().map { "${it.name}: ${it.summary}" }
                    )
                )
                val verification = when (result.outcomeVerified) {
                    true -> "تم التحقق: الأثر المتوقع ظاهر في الشاشة. ${result.interpretation}"
                    false -> "لم يظهر الأثر المتوقع؛ الحركة لم تنجح أو تحتاج خطوة أخرى. ${result.interpretation}"
                    null -> "لم أتمكن من تأكيد النتيجة بصرياً. ${result.interpretation}"
                }
                pendingActionVerification = null
                updateFloatingStatus(verification)
            } catch (error: Exception) {
                Log.w(TAG, "Action outcome verification failed", error)
                pendingActionVerification = null
                updateFloatingStatus("تعذر التحقق من نتيجة الحركة: ${error.message ?: "request failed"}")
            } finally {
                verificationInFlight.set(false)
            }
        }
    }

    private fun isSkillConfirmation(raw: String): Boolean {
        val value = raw.trim().lowercase().trimEnd('.', '!', '؟', '?', '،', ',')
        return value in setOf("نعم", "نعم احفظ", "نعم احفظ المهارة", "صحيح", "هذا صحيح", "موافق", "احفظ المهارة", "yes", "confirm", "save skill")
    }

    private fun isSkillCorrection(raw: String): Boolean {
        val value = raw.trim().lowercase()
        return value.startsWith("لا") || value.contains("ليس تماما") ||
            value.contains("غير صحيح") || value.contains("صحح")
    }

    /**
     * Observe the game with ChatGPT only during an explicitly started teaching
     * session. Requests are throttled and serialized; no game action is issued.
     */
    private fun maybeObserveWithChatGpt() {
        if (!teachingActive || !aiObservationMode) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastAiObservationElapsed < AI_OBSERVATION_INTERVAL_MS) return
        if (!aiObservationInFlight.compareAndSet(false, true)) return

        val bytes = latestAiFrameBytes?.copyOf()
        val capturedAt = latestAiFrameCapturedAtMillis
        val frameId = latestAiFrameId
        val connected = try {
            ChatGptPlanAuth(this).currentSession()?.canUseChatGptPlan == true
        } catch (_: Exception) {
            false
        }
        if (bytes == null || capturedAt <= 0L || !connected) {
            aiObservationInFlight.set(false)
            return
        }
        lastAiObservationElapsed = now
        aiExecutor.execute {
            try {
                val provider = chatGptVisionProvider
                    ?: ChatGptVisionProvider(this).also { chatGptVisionProvider = it }
                val result = provider.analyze(
                    MultimodalAnalysisRequest(
                        userMessage = "راقب العرض التعليمي الجاري. صف فقط التغيرات المرئية في هذه اللقطة مقارنة بسياق المراقبة السابق. لا تفترض أن أي نقرة أو فعل حدث ما لم يظهر أثره.",
                        frame = MultimodalFrame(
                            frameId = frameId,
                            capturedAtMillis = capturedAt,
                            mimeType = "image/jpeg",
                            imageBytes = bytes,
                            width = latestAiFrameWidth,
                            height = latestAiFrameHeight
                        ),
                        knownSkills = skillMemoryStore.loadAll().map {
                            "${it.name}: ${it.summary}"
                        }
                    )
                )
                updateFloatingStatus(
                    "ChatGPT live observation\n${result.interpretation}" +
                        (result.clarificationQuestion?.let { "\nسؤال: $it" } ?: "")
                )
            } catch (error: Exception) {
                Log.w(TAG, "Live ChatGPT observation failed", error)
                updateFloatingStatus("ChatGPT monitoring paused: ${error.message ?: "request failed"}")
            } finally {
                aiObservationInFlight.set(false)
            }
        }
    }

    private fun updateFloatingStatus(details: String) {
        mainHandler.post {
            floatingStatusText?.text = listOf("Capture: active", details.replace("\n", "\n")).joinToString(separator = "\n")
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
        aiObservationMode = false
        pendingActionVerification = null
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
        aiExecutor.shutdownNow()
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
        private const val AI_OBSERVATION_INTERVAL_MS = 3_000L
        private const val RESULT_CANCELED = 0
        private const val RESULT_OK = -1
    }
}