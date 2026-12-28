package com.hayday.aifarmer.training

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min

/**
 * On-device polygon annotation helper. It writes YOLO segmentation labels;
 * it does not run or train a model.
 */
class AnnotationActivity : Activity() {
    private lateinit var canvasView: PolygonAnnotationView
    private lateinit var info: TextView
    private lateinit var imageBitmap: Bitmap
    private lateinit var imageFile: File
    private val labelLines = mutableListOf<String>()
    private var selectedClass = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 12, 12, 12)
        }
        info = TextView(this).apply {
            text = "Choose a saved Hay Day screenshot, then tap the corners of one field."
            textSize = 14f
        }
        root.addView(info)
        val classRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val classes = listOf("Empty plot" to 0, "Growing wheat" to 1, "Ripe wheat" to 2)
        classes.forEach { (label, id) ->
            classRow.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener {
                    selectedClass = id
                    info.text = "Class: $label. Tap at least 3 boundary points around one field."
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(classRow)
        canvasView = PolygonAnnotationView(this)
        root.addView(canvasView, LinearLayout.LayoutParams(-1, 0, 1f))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "Open screenshot"
            setOnClickListener { openScreenshot() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(Button(this).apply {
            text = "Undo point"
            setOnClickListener { canvasView.undoPoint(); updateInfo() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(Button(this).apply {
            text = "Add field"
            setOnClickListener { addPolygon() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(Button(this).apply {
            text = "Save labels"
            setOnClickListener { saveLabels() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(Button(this).apply { text = "Export dataset ZIP"; setOnClickListener { exportDataset() } }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)
        setContentView(root)
        openScreenshot()
    }

    private fun openScreenshot() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, OPEN_IMAGE)
    }

    @Deprecated("Uses document picker for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == EXPORT_DATASET) { exportDatasetTo(uri); return }
        if (requestCode != OPEN_IMAGE) return
        try {
            contentResolver.openInputStream(uri).use { stream ->
                imageBitmap = BitmapFactory.decodeStream(stream) ?: error("Could not decode image")
            }
            val dir = File(filesDir, "dataset/images/unassigned").apply { mkdirs() }
            imageFile = File(dir, "frame_${System.currentTimeMillis()}.jpg")
            FileOutputStream(imageFile).use { imageBitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            labelLines.clear()
            canvasView.setBitmap(imageBitmap)
            updateInfo()
        } catch (error: Exception) {
            Toast.makeText(this, "Could not open image: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun exportDataset() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "hayday-training-dataset.zip")
        }
        startActivityForResult(intent, EXPORT_DATASET)
    }

    private fun exportDatasetTo(uri: Uri) {
        try {
            val root = File(filesDir, "dataset")
            if (!root.exists() || root.walkTopDown().none { it.isFile }) {
                Toast.makeText(this, "No dataset files found. Save a labelled screenshot first.", Toast.LENGTH_LONG).show()
                return
            }
            contentResolver.openOutputStream(uri)?.use { output ->
                ZipOutputStream(output).use { zip ->
                    root.walkTopDown().filter { it.isFile }.forEach { file ->
                        zip.putNextEntry(ZipEntry(file.relativeTo(root).invariantSeparatorsPath))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            } ?: error("Could not open destination")
            Toast.makeText(this, "Dataset ZIP exported successfully.", Toast.LENGTH_LONG).show()
            info.text = "Dataset exported with screenshots and YOLO polygon labels."
        } catch (error: Exception) {
            Toast.makeText(this, "Export failed: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }
    private fun addPolygon() {
        val points = canvasView.points()
        if (points.size < 3 || !::imageBitmap.isInitialized) {
            Toast.makeText(this, "Add at least 3 points around one field.", Toast.LENGTH_SHORT).show()
            return
        }
        val parts = mutableListOf(selectedClass.toString())
        points.forEach { point ->
            parts += String.format(Locale.US, "%.6f", (point.first / imageBitmap.width).coerceIn(0f, 1f))
            parts += String.format(Locale.US, "%.6f", (point.second / imageBitmap.height).coerceIn(0f, 1f))
        }
        labelLines += parts.joinToString(" ")
        canvasView.clearPoints()
        updateInfo()
    }

    private fun saveLabels() {
        if (!::imageBitmap.isInitialized) {
            Toast.makeText(this, "Open a screenshot first.", Toast.LENGTH_SHORT).show()
            return
        }
        if (canvasView.points().size >= 3) addPolygon()
        if (labelLines.isEmpty()) {
            Toast.makeText(this, "No field polygons to save yet.", Toast.LENGTH_SHORT).show()
            return
        }
        val labelDir = File(filesDir, "dataset/labels/unassigned").apply { mkdirs() }
        val labelFile = File(labelDir, imageFile.nameWithoutExtension + ".txt")
        labelFile.writeText(labelLines.joinToString("\n") + "\n")
        Toast.makeText(this, "Saved ${labelLines.size} field labels in app storage.", Toast.LENGTH_LONG).show()
        info.text = "Saved ${labelLines.size} polygons. Open another screenshot to continue."
    }

    private fun updateInfo() {
        info.text = "Class ID $selectedClass • current points: ${canvasView.points().size} • completed fields: ${labelLines.size}"
    }

    companion object { private const val OPEN_IMAGE = 5101; private const val EXPORT_DATASET = 5102 }
}

private class PolygonAnnotationView(context: android.content.Context) : View(context) {
    private var bitmap: Bitmap? = null
    private val vertices = mutableListOf<Pair<Float, Float>>()
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }
    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED
        style = Paint.Style.FILL
    }
    private var scale = 1f
    private var left = 0f
    private var top = 0f

    fun setBitmap(value: Bitmap) {
        bitmap = value
        vertices.clear()
        invalidate()
    }

    fun points(): List<Pair<Float, Float>> = vertices.toList()
    fun clearPoints() { vertices.clear(); invalidate() }
    fun undoPoint() { if (vertices.isNotEmpty()) vertices.removeAt(vertices.lastIndex); invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val image = bitmap ?: return
        scale = min(width.toFloat() / image.width, height.toFloat() / image.height)
        left = (width - image.width * scale) / 2f
        top = (height - image.height * scale) / 2f
        canvas.drawBitmap(image, null,
            android.graphics.RectF(left, top, left + image.width * scale, top + image.height * scale),
            imagePaint)
        if (vertices.isNotEmpty()) {
            val path = Path()
            vertices.forEachIndexed { index, p ->
                val x = left + p.first * scale
                val y = top + p.second * scale
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (vertices.size >= 3) path.close()
            canvas.drawPath(path, linePaint)
            vertices.forEach { p -> canvas.drawCircle(left + p.first * scale, top + p.second * scale, 7f, pointPaint) }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN) return true
        val image = bitmap ?: return true
        val x = (event.x - left) / scale
        val y = (event.y - top) / scale
        if (x in 0f..image.width.toFloat() && y in 0f..image.height.toFloat()) {
            vertices += x to y
            invalidate()
        }
        return true
    }
}
