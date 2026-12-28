package com.hayday.aifarmer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.hayday.aifarmer.capture.ScreenCaptureService

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val captureRequestCode = 4101
    private val notificationRequestCode = 4102
    private val overlayRequestCode = 4104

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (20 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        val title = TextView(this).apply {
            text = "HayDay AI Farmer"
            textSize = 24f
        }
        status = TextView(this).apply {
            text = "Ready. Screen observation is currently stopped."
            textSize = 16f
            setPadding(0, padding, 0, padding)
        }
        val startButton = Button(this).apply {
            text = "Start screen observation"
            setOnClickListener { checkNotificationPermissionThenCapture() }
        }
        val saveButton = Button(this).apply {
            text = "Save dataset frame"
            setOnClickListener {
                startService(Intent(this@MainActivity, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_SAVE_FRAME
                })
                status.text = "Save requested. The next captured frame will be saved to Pictures/HayDayAIFarmer."
            }
        }
        val annotateButton = Button(this).apply {\n            text = "Annotate training screenshots"\n            setOnClickListener { startActivity(Intent(this@MainActivity, com.hayday.aifarmer.training.AnnotationActivity::class.java)) }\n        }\n        val stopButton = Button(this).apply {
            text = "Stop screen observation"
            setOnClickListener {
                startService(Intent(this@MainActivity, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_STOP
                })
                status.text = "Screen observation stopped."
            }
        }
        val note = TextView(this).apply {
            text = "Dataset capture is manual: tap Save dataset frame to save one screenshot. No game controls are sent."
            textSize = 14f
            setPadding(0, padding, 0, 0)
        }
        layout.addView(title)
        layout.addView(status)
        layout.addView(startButton)
        layout.addView(saveButton)
        layout.addView(annotateButton)\n        layout.addView(stopButton)
        layout.addView(note)
        setContentView(layout)
    }

    private fun checkNotificationPermissionThenCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivityForResult(overlayIntent, overlayRequestCode)
            status.text = "Allow HayDay AI Farmer to display over other apps, then return here."
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationRequestCode)
        } else {
            requestScreenCapture()
        }
    }

    @Deprecated("Kept for compatibility with this initial permission milestone")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == notificationRequestCode) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                requestScreenCapture()
            } else {
                status.text = "Notification permission was denied. The status notification may be hidden."
                requestScreenCapture()
            }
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
            } else {
                status.text = "Floating button permission was not granted. Enable it to continue."
            }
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
                status.text = "Capture service requested. Start Hay Day, then tap Save dataset frame when the farm is visible."
            } catch (error: Exception) {
                status.text = "Could not start screen observation: ${error.localizedMessage ?: "unknown error"}"
            }
        } else {
            status.text = "Screen-capture permission was not granted. You can try again."
        }
    }
}
