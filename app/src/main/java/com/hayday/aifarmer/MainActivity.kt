package com.hayday.aifarmer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.hayday.aifarmer.capture.ScreenCaptureService
import com.hayday.aifarmer.ai.ChatGptPlanAuth

/**
 * Polished, dependency-free dashboard for HayDay AI Farmer.
 * All existing capture and annotation actions remain explicit and user-driven.
 */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private val captureRequestCode = 4101
    private val notificationRequestCode = 4102
    private val overlayRequestCode = 4104

    private val ink = Color.rgb(35, 55, 45)
    private val muted = Color.rgb(105, 121, 108)
    private val green = Color.rgb(49, 126, 76)
    private val cream = Color.rgb(247, 249, 241)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(239, 245, 233)
        window.navigationBarColor = Color.rgb(239, 245, 233)
        if (Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
            setBackgroundColor(cream)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, 0, 0, dp(8))
            addView(page)
        }

        val eyebrow = label("FARM AUTOMATION COMPANION", 11f, muted, true).apply {
            letterSpacing = 0.12f
        }
        page.addView(eyebrow)
        page.addView(label("HayDay AI Farmer", 29f, ink, true).apply {
            setPadding(0, dp(5), 0, dp(3))
        })
        page.addView(label("Learn the farm. Understand each action. Grow smarter.", 14f, muted).apply {
            setPadding(0, 0, 0, dp(18))
        })

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = rounded(Color.rgb(34, 78, 54), dp(22))
        }
        hero.addView(label("YOUR FARM ASSISTANT", 11f, Color.rgb(190, 224, 194), true))
        hero.addView(label("A smarter way to teach.", 21f, Color.WHITE, true).apply {
            setPadding(0, dp(7), 0, dp(5))
        })
        hero.addView(label(
            "Show the assistant how you work in Hay Day. It records visual examples for later review and learning.",
            13f, Color.rgb(225, 239, 225)
        ))
        page.addView(hero, marginParams(bottom = 18))

        val statusCard = card()
        statusCard.addView(label("SYSTEM STATUS", 11f, muted, true))
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(4))
        }
        val statusDot = TextView(this).apply {
            text = "●"
            textSize = 15f
            setTextColor(Color.rgb(211, 151, 55))
        }
        statusRow.addView(statusDot, LinearLayout.LayoutParams(dp(22), -2))
        statusRow.addView(label("Observation not started", 16f, ink, true))
        statusCard.addView(statusRow)
        status = label(
            "Start screen observation to display the floating assistant over Hay Day.",
            13f, muted
        )
        statusCard.addView(status)
        page.addView(statusCard, marginParams(bottom = 18))

        page.addView(sectionTitle("QUICK ACTIONS"))
        val chatGptAuth = ChatGptPlanAuth(this)
        val connectedSession = chatGptAuth.currentSession()
        val connectChatGptButton = actionButton(
            if (connectedSession?.canUseChatGptPlan == true) "ChatGPT connected • ${connectedSession.email}"
            else "Connect ChatGPT plan",
            Color.rgb(255, 255, 255), green
        ) {
            setStatus("Connecting to ChatGPT", "Complete the authorization in your browser and approve ChatGPT plan usage.")
            chatGptAuth.signIn(this) { result ->
                result.onSuccess { session ->
                    setStatus("ChatGPT connected", "Authorized as ${session.email}. ChatGPT plan usage is enabled.")
                }.onFailure { error ->
                    setStatus("ChatGPT connection failed", error.message ?: "Authorization was not completed.")
                }
            }
        }
        page.addView(connectChatGptButton, marginParams(bottom = 10))

        val startButton = actionButton("Start screen observation", green, Color.WHITE) {
            checkNotificationPermissionThenCapture()
        }
        page.addView(startButton, marginParams(bottom = 10))

        val saveButton = actionButton("Save a farm screenshot", Color.rgb(231, 241, 226), ink) {
            startService(Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_SAVE_FRAME
            })
            setStatus("Screenshot request sent", "The next available captured frame will be saved to Pictures/HayDayAIFarmer.")
        }
        page.addView(saveButton, marginParams(bottom = 10))

        val teachButton = actionButton("Teach & review farm skills", Color.rgb(255, 255, 255), green) {
            startActivity(Intent(this, com.hayday.aifarmer.training.AnnotationActivity::class.java))
        }
        page.addView(teachButton, marginParams(bottom = 10))

        val stopButton = actionButton("Stop screen observation", Color.rgb(250, 235, 229), Color.rgb(151, 73, 57)) {
            startService(Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_STOP
            })
            setStatus("Observation stop requested", "The screen observation service is being stopped.")
        }
        page.addView(stopButton, marginParams(bottom = 18))

        val learningCard = card()
        learningCard.addView(label("HOW LEARNING WORKS", 11f, muted, true))
        learningCard.addView(label("01  Demonstrate", 15f, ink, true).apply { setPadding(0, dp(12), 0, dp(3)) })
        learningCard.addView(label("Perform a skill yourself while a teaching session records visual frames.", 13f, muted))
        learningCard.addView(label("02  Review & label", 15f, ink, true).apply { setPadding(0, dp(12), 0, dp(3)) })
        learningCard.addView(label("Mark farm plots and their states so examples can be used in the training dataset.", 13f, muted))
        learningCard.addView(label("03  Verify before automation", 15f, ink, true).apply { setPadding(0, dp(12), 0, dp(3)) })
        learningCard.addView(label("The app does not yet claim automatic plot recognition or autonomous gameplay.", 13f, muted))
        page.addView(learningCard, marginParams(bottom = 16))

        page.addView(label(
            "Your game remains under your control. Teaching stores visual evidence and user-labelled action markers; it does not record touch coordinates or replay gestures.",
            12f, muted
        ).apply { setPadding(dp(3), dp(2), dp(3), 0) })

        setContentView(scroll)
    }

    private fun label(textValue: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = textValue
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(0f, 1.12f)
        }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * resources.displayMetrics.density
        }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding((16 * resources.displayMetrics.density).toInt(), (15 * resources.displayMetrics.density).toInt(),
            (16 * resources.displayMetrics.density).toInt(), (15 * resources.displayMetrics.density).toInt())
        background = rounded(Color.WHITE, 18)
        elevation = 1.5f * resources.displayMetrics.density
    }

    private fun sectionTitle(value: String) = label(value, 11f, muted, true).apply {
        letterSpacing = 0.1f
        setPadding(2, 0, 0, (10 * resources.displayMetrics.density).toInt())
    }

    private fun actionButton(value: String, backgroundColor: Int, foregroundColor: Int, action: () -> Unit) =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            setTextColor(foregroundColor)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = (54 * resources.displayMetrics.density).toInt()
            setPadding(16, 8, 16, 8)
            background = rounded(backgroundColor, 15)
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { action() }
        }

    private fun marginParams(bottom: Int = 0) =
        LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = (bottom * resources.displayMetrics.density).toInt()
        }

    private fun setStatus(title: String, detail: String) {
        status.text = "$title\n$detail"
    }

    private fun checkNotificationPermissionThenCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivityForResult(overlayIntent, overlayRequestCode)
            setStatus("Permission required", "Allow HayDay AI Farmer to display over other apps, then return here.")
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationRequestCode)
        } else requestScreenCapture()
    }

    @Deprecated("Kept for compatibility with this initial permission milestone")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == notificationRequestCode) {
            if (grantResults.isEmpty() || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
                setStatus("Notification permission denied", "The status notification may be hidden. Continuing to screen-capture permission.")
            }
            requestScreenCapture()
        }
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), captureRequestCode)
    }

    @Deprecated("Kept for compatibility with the initial permission-test milestone")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == overlayRequestCode) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) {
                checkNotificationPermissionThenCapture()
            } else setStatus("Overlay permission not granted", "Enable display-over-other-apps permission to use the floating assistant.")
            return
        }
        if (requestCode != captureRequestCode) return
        if (resultCode == RESULT_OK && data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
                else startService(serviceIntent)
                setStatus("Starting screen observation", "Open Hay Day. The floating assistant will appear over the game.")
            } catch (error: Exception) {
                setStatus("Could not start observation", error.localizedMessage ?: "Unknown error")
            }
        } else setStatus("Screen-capture permission not granted", "You can try again whenever you are ready.")
    }
}
