package com.hayday.aifarmer

import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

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
            text = "Project foundation ready. Screen capture has not been started."
            textSize = 16f
            setPadding(0, padding, 0, padding)
        }
        val captureButton = Button(this).apply {
            text = "Test screen-capture permission"
            setOnClickListener { requestScreenCapture() }
        }
        val note = TextView(this).apply {
            text = "This first build is observation-only. It does not tap, swipe, plant, harvest, or sell."
            textSize = 14f
            setPadding(0, padding, 0, 0)
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(captureButton)
        layout.addView(note)
        setContentView(layout)
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), captureRequestCode)
    }

    @Deprecated("Kept for compatibility with the initial permission-test milestone")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequestCode) {
            status.text = if (resultCode == RESULT_OK && data != null) {
                "Screen-capture permission granted for this session. Capture pipeline is the next milestone."
            } else {
                "Screen-capture permission was not granted. You can try again."
            }
        }
    }
}
