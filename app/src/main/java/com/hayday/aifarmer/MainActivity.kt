package com.hayday.aifarmer

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.hayday.aifarmer.capture.ScreenCaptureService

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val captureRequestCode = 4101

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
            setOnClickListener { requestScreenCapture() }
        }
        val stopButton = Button(this).apply {
            text = "Stop screen observation"
            setOnClickListener {
                startService(Intent(this@MainActivity, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_STOP
                })
                status.text = "Screen observation stopped."
            }
        }
        val note = TextView(this).apply {
            text = "Observation only: the app captures frames but does not tap, swipe, plant, harvest, or sell."
            textSize = 14f
            setPadding(0, padding, 0, 0)
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(startButton)
        layout.addView(stopButton)
        layout.addView(note)
        setContentView(layout)
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), captureRequestCode)
    }

    @Deprecated("Kept for compatibility with the initial permission-test milestone")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != captureRequestCode) return

        if (resultCode == RESULT_OK && data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
                status.text = "Screen observation started. Check the ongoing notification to confirm capture status."
            } catch (error: Exception) {
                status.text = "Could not start screen observation: ${error.localizedMessage ?: "unknown error"}"
            }
        } else {
            status.text = "Screen-capture permission was not granted. You can try again."
        }
    }
}
