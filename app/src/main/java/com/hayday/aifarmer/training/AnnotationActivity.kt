package com.hayday.aifarmer.training

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import org.json.JSONObject
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min

/**
 * On-device polygon annotation helper. It extracts candidate frames from a
 * user-selected gameplay video and writes YOLO segmentation labels.
 * It does not train or run a model.
 */
class AnnotationActivity : Activity() {
    private lateinit var canvasView: PolygonAnnotationView
    private lateinit var info: TextView
    private lateinit var imageBitmap: Bitmap
    private lateinit var imageFile: File
    private val labelLines = mutableListOf<String>()
    private val extractedFrames = mutableListOf<File>()
    private var extractedIndex = -1
    private var selectedClass = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(239, 245, 233)
        window.navigationBarColor = android.graphics.Color.rgb(239, 245, 233)
        if (Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val ink = Color.rgb(35, 55, 45)
        val muted = Color.rgb(103, 119, 106)
        val green = Color.rgb(49, 126, 76)
        val cream = Color.rgb(247, 249, 241)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(cream)
        }
        fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setLineSpacing(0f, 1.08f)
            }
        fun card() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(17).toFloat()
            }
            elevation = dp(1).toFloat()
        }
        fun button(value: String, primary: Boolean = false, action: () -> Unit) =
            Button(this).apply {
                text = value
                isAllCaps = false
                textSize = 12f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(if (primary) Color.WHITE else ink)
                minHeight = dp(46)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (primary) green else Color.rgb(232, 241, 228))
                    cornerRadius = dp(12).toFloat()
                }
                stateListAnimator = null
                elevation = 0f
                setOnClickListener { action() }
            }

        root.addView(text("HAYDAY AI FARMER", 10f, muted, true).apply { letterSpacing = 0.12f })
        root.addView(text("Teach Farm", 27f, ink, true).apply {
            setPadding(0, dp(3), 0, dp(2))
        })
        root.addView(text("Build reliable visual examples, one field at a time.", 13f, muted).apply {
            setPadding(0, 0, 0, dp(12))
        })

        val infoCard = card()
        info = text(
            "TEACHING WORKSPACE\nCapture or import a farm frame. Choose the field state, trace one field boundary, then save your label. Labels are dataset examples; they do not train a live model immediately.",
            12f, ink
        )
        infoCard.addView(info)
        root.addView(infoCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        root.addView(text("FIELD STATE", 10f, muted, true).apply {
            letterSpacing = 0.1f
            setPadding(dp(2), 0, 0, dp(6))
        })
        val classRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val classButtons = mutableListOf<Button>()
        val classes = listOf("Empty plot" to 0, "Growing wheat" to 1, "Ripe wheat" to 2)
        classes.forEach { (classLabel, id) ->
            val classButton = button(classLabel) {
                selectedClass = id
                classButtons.forEachIndexed { index, item ->
                    item.background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(if (index == id) green else Color.rgb(232, 241, 228))
                        cornerRadius = dp(12).toFloat()
                    }
                    item.setTextColor(if (index == id) Color.WHITE else ink)
                }
                info.text = "Selected: $classLabel. Tap at least 3 points around ONE field, following its visible boundary. Then choose Add field."
            }
            classButtons += classButton
            classRow.addView(classButton, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (id > 0) marginStart = dp(5)
            })
        }
        classButtons.first().background = android.graphics.drawable.GradientDrawable().apply {
            setColor(green)
            cornerRadius = dp(12).toFloat()
        }
        classButtons.first().setTextColor(Color.WHITE)
        root.addView(classRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        canvasView = PolygonAnnotationView(this).apply {
            contentDescription = "Farm screenshot annotation canvas. Tap around one field to mark its boundary."
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(226, 232, 220))
                cornerRadius = dp(15).toFloat()
            }
        }
        root.addView(canvasView, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            bottomMargin = dp(10)
        })

        val importRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        importRow.addView(button("Import video") { openVideo() }, LinearLayout.LayoutParams(0, -2, 1f))
        importRow.addView(button("Next frame") { showNextExtractedFrame() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        root.addView(importRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        root.addView(button("Open captured farm screenshots") { openCapturedFrames() },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        root.addView(button("Review live teaching sessions") { openTeachingSessions() },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        root.addView(button("Open image from device") { openScreenshot() },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val editRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        editRow.addView(button("Undo point") { canvasView.undoPoint(); updateInfo() },
            LinearLayout.LayoutParams(0, -2, 1f))
        editRow.addView(button("Add field") { addPolygon() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        editRow.addView(button("Save labels", true) { saveLabels() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        root.addView(editRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        root.addView(button("Export training dataset") { exportDataset() },
            LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

        private fun openVideo() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(intent, OPEN_VIDEO)
    }

    private fun importVideo(uri: Uri) {
        val imageDir = File(filesDir, "dataset/images/unassigned").apply { mkdirs() }
        val sourceName = queryDisplayName(uri).replace(Regex("[^A-Za-z0-9._-]"), "_")
        val sessionId = "video_" + System.currentTimeMillis()
        val retriever = MediaMetadataRetriever()
        var saved = 0
        try {
            retriever.setDataSource(this, uri)
            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: error("Could not read video duration")
            if (durationMs <= 0L) error("The selected video is empty")

            val manifest = File(imageDir, "${sessionId}_frames.csv")
            manifest.bufferedWriter().use { writer ->
                writer.appendLine("session_id,filename,source_video,timestamp_seconds,review_status")
                var timeMs = 0L
                while (timeMs < durationMs) {
                    val bitmap = retriever.getFrameAtTime(
                        timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST
                    )
                    if (bitmap != null) {
                        val filename = "${sessionId}_${timeMs.toString().padStart(8, '0')}.jpg"
                        val destination = File(imageDir, filename)
                        FileOutputStream(destination).use {
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it)
                        }
                        bitmap.recycle()
                        writer.appendLine("$sessionId,$filename,${sourceName},${timeMs / 1000.0},needs_annotation")
                        saved++
                    }
                    timeMs += FRAME_INTERVAL_MS
                }
            }
            extractedFrames.clear()
            extractedFrames.addAll(imageDir.listFiles()
                ?.filter { it.name.startsWith(sessionId) && it.extension.equals("jpg", true) }
                ?.sortedBy { it.name } ?: emptyList())
            extractedIndex = -1
            if (extractedFrames.isNotEmpty()) showNextExtractedFrame()
            Toast.makeText(this, "Extracted $saved candidate frames. Label each field separately.", Toast.LENGTH_LONG).show()
            info.text = "Imported $saved frames from $sourceName. For each frame, select a state and trace each plot separately. No model training has happened yet."
        } catch (error: Exception) {
            Toast.makeText(this, "Video import failed: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
        } finally {
            retriever.release()
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        var name = "gameplay_video"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) name = cursor.getString(column) ?: name
        }
        return name
    }

    private fun showNextExtractedFrame() {
        if (extractedFrames.isEmpty()) {
            Toast.makeText(this, "Import a gameplay video first.", Toast.LENGTH_SHORT).show()
            return
        }
        extractedIndex = (extractedIndex + 1) % extractedFrames.size
        loadImageFile(extractedFrames[extractedIndex])
        info.text = "Video frame ${extractedIndex + 1}/${extractedFrames.size}. Choose a class, then mark one field polygon."
    }

    /** Opens screenshots saved by ScreenCaptureService without requiring a manual file search. */
    private fun openCapturedFrames() {
        data class CapturedFrame(val name: String, val uri: Uri)
        val frames = mutableListOf<CapturedFrame>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.RELATIVE_PATH
            )
            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} = ?"
            contentResolver.query(
                collection,
                projection,
                selection,
                arrayOf(Environment.DIRECTORY_PICTURES + "/HayDayAIFarmer/"),
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                while (cursor.moveToNext() && frames.size < 60) {
                    val id = cursor.getLong(idColumn)
                    val name = cursor.getString(nameColumn) ?: "captured_frame_$id.jpg"
                    frames += CapturedFrame(name, Uri.withAppendedPath(collection, id.toString()))
                }
            }
        } else {
            val directory = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "HayDayAIFarmer")
            directory.listFiles()?.filter { it.isFile && it.extension.equals("jpg", true) }
                ?.sortedByDescending { it.lastModified() }
                ?.take(60)
                ?.forEach { frames += CapturedFrame(it.name, Uri.fromFile(it)) }
        }

        if (frames.isEmpty()) {
            Toast.makeText(this, "No saved farm screenshots found. Start screen observation and save a frame first.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Choose a captured farm frame")
            .setItems(frames.map { it.name }.toTypedArray()) { _, index ->
                val selected = frames[index]
                try {
                    val bitmap = if (selected.uri.scheme == "file") {
                        BitmapFactory.decodeFile(selected.uri.path)
                    } else {
                        contentResolver.openInputStream(selected.uri).use { BitmapFactory.decodeStream(it) }
                    } ?: error("Could not decode captured screenshot")
                    val safeName = selected.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    loadImage(bitmap, "capture_${System.currentTimeMillis()}_$safeName")
                    info.text = "Captured frame loaded: ${selected.name}. Choose a field state and trace each plot separately."
                } catch (error: Exception) {
                    Toast.makeText(this, "Could not open captured frame: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Loads frames recorded during a live in-game teaching demonstration. */
    private fun openTeachingSessions() {
        val sessionsRoot = File(filesDir, "dataset/teaching_sessions")
        val sessions = sessionsRoot.listFiles()
            ?.filter { it.isDirectory && File(it, "frames").isDirectory }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        if (sessions.isEmpty()) {
            Toast.makeText(this, "No live teaching sessions found. Start screen observation, teach a skill, then finish the session.", Toast.LENGTH_LONG).show()
            return
        }
        val labels = sessions.map { session ->
            val metadata = File(session, "session.txt")
            val skill = metadata.takeIf { it.isFile }?.readLines()
                ?.firstOrNull { it.startsWith("skill_name=") }
                ?.substringAfter("=") ?: "unnamed skill"
            val frameCount = File(session, "frames").listFiles()
                ?.count { it.isFile && it.extension.equals("jpg", true) } ?: 0
            val markerCount = TeachingActionTimeline.read(File(session, "action_markers.csv")).size
            skill + " • " + frameCount + " frames • " + markerCount + " markers • " + session.name
        }
        AlertDialog.Builder(this)
            .setTitle("Choose a live teaching session")
            .setItems(labels.toTypedArray()) { _, index ->
                val session = sessions[index]
                val frameDirectory = File(session, "frames")
                extractedFrames.clear()
                extractedFrames.addAll(frameDirectory.listFiles()
                    ?.filter { it.isFile && it.extension.equals("jpg", true) }
                    ?.sortedBy { it.name } ?: emptyList())
                extractedIndex = -1
                if (extractedFrames.isEmpty()) {
                    Toast.makeText(this, "This teaching session contains no saved frames.", Toast.LENGTH_LONG).show()
                } else {
                    showNextExtractedFrame()
                    val markers = TeachingActionTimeline.read(File(session, "action_markers.csv"))
                    val timeline = TeachingActionTimeline.describe(markers)
                    val frameManifest = File(session, "frames.csv")
                    val frameTimes = if (frameManifest.isFile) {
                        runCatching { TeachingEvidenceAligner.parseFrames(frameManifest.readText()) }
                            .getOrDefault(emptyList())
                    } else emptyList()
                    val alignment = TeachingEvidenceAligner.align(markers, frameTimes)
                    val alignmentSummary = TeachingEvidenceAligner.describe(alignment)
                    val notes = TeachingNotes.read(File(session, "teaching_notes.csv"))
                    val notesSummary = TeachingNotes.describe(notes)
                    val noteFrameWarnings = notes.count { note ->
                        !File(frameDirectory, note.frameFilename).isFile
                    }
                    val noteWarning = if (noteFrameWarnings > 0) {
                        "\n\nWarning: $noteFrameWarnings note(s) reference a missing frame."
                    } else ""
                    info.text = "Reviewing " + session.name + ": " + extractedFrames.size +
                        " frames.\n\nUSER FIELD NOTES (UNVERIFIED)\n" + notesSummary + noteWarning +
                        "\n\nACTION TIMELINE\n" + timeline +
                        "\n\nBEFORE / AFTER FRAME ALIGNMENT\n" + alignmentSummary +
                        "\n\nNotes are user descriptions linked to capture times, not verified image labels. " +
                        "Use Next frame to inspect the referenced images and create polygon labels manually. " +
                        "Aligned frames are candidates for manual review only; timestamps cannot prove causation. " +
                        "Use Next frame to inspect and label each visible field."
                    if (notes.isNotEmpty()) {
                        AlertDialog.Builder(this)
                            .setTitle("Open a frame from a user note")
                            .setItems(notes.map { note ->
                                note.label + " • " + note.frameFilename + " • " +
                                    "%02d:%02d".format(note.elapsedMs / 60000L, (note.elapsedMs / 1000L) % 60L)
                            }.toTypedArray()) { _, noteIndex ->
                                val note = notes[noteIndex]
                                val frame = File(frameDirectory, note.frameFilename)
                                if (frame.isFile) {
                                    val framePosition = extractedFrames.indexOf(frame)
                                    if (framePosition >= 0) extractedIndex = framePosition
                                    runCatching { loadImageFile(frame) }
                                        .onSuccess {
                                            info.text = "User note: " + note.label + " • " + note.frameFilename +
                                                "\nThis is an unverified description. Inspect the image and confirm the field boundary and state manually."
                                        }
                                        .onFailure { error ->
                                            Toast.makeText(this, "Could not open noted frame: " +
                                                error.localizedMessage, Toast.LENGTH_LONG).show()
                                        }
                                } else {
                                    Toast.makeText(this, "The frame linked to this note is missing.", Toast.LENGTH_LONG).show()
                                }
                            }
                            .setNegativeButton("Later", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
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
        when (requestCode) {
            OPEN_VIDEO -> importVideo(uri)
            EXPORT_DATASET -> exportDatasetTo(uri)
            OPEN_IMAGE -> try {
                contentResolver.openInputStream(uri).use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream) ?: error("Could not decode image")
                    loadImage(bitmap, "frame_${System.currentTimeMillis()}.jpg")
                }
            } catch (error: Exception) {
                Toast.makeText(this, "Could not open image: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun loadImageFile(file: File) {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: error("Could not decode extracted frame")
        loadImage(bitmap, file.name, file)
    }

    private fun loadImage(bitmap: Bitmap, filename: String, existingFile: File? = null) {
        imageBitmap = bitmap
        val dir = File(filesDir, "dataset/images/unassigned").apply { mkdirs() }
        imageFile = existingFile ?: File(dir, filename).also { file ->
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
        labelLines.clear()
        val liveSession = imageFile.parentFile?.takeIf { it.name == "frames" }?.parentFile
        val labelBaseName = if (liveSession != null) liveSession.name + "_" + imageFile.nameWithoutExtension else imageFile.nameWithoutExtension
        val savedLabelFile = File(filesDir, "dataset/labels/unassigned/$labelBaseName.txt")
        if (savedLabelFile.isFile) {
            labelLines += savedLabelFile.readLines().filter { it.isNotBlank() }
        }
        canvasView.setBitmap(imageBitmap)
        canvasView.setAnnotations(labelLines)
        updateInfo()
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
                Toast.makeText(this, "No dataset files found. Import a video or save a labelled screenshot first.", Toast.LENGTH_LONG).show()
                return
            }
            val allFiles = root.walkTopDown().filter { it.isFile }.toList()
            val imageFiles = allFiles.filter {
                it.extension.lowercase(Locale.US) in setOf("jpg", "jpeg", "png", "bmp")
            }
            val labelFiles = allFiles.filter {
                it.parentFile?.name == "unassigned" && it.parentFile?.parentFile?.name == "labels" &&
                    it.extension.equals("txt", true)
            }
            val manifest = File(root, "annotations.jsonl")
            val manifestRecords = if (manifest.isFile) manifest.readLines().count { it.isNotBlank() } else 0
            val splitReady = allFiles.any {
                it.parentFile?.name in setOf("train", "val", "test") &&
                    it.parentFile?.parentFile?.name in setOf("images", "labels")
            }
            val exportGuide = """
                HAY DAY AI FARMER - DATASET EXPORT

                This archive is a raw annotation export. It is NOT automatically ready for model training.

                Files found at export time:
                - Image files: ${imageFiles.size}
                - Unassigned YOLO label files: ${labelFiles.size}
                - Annotation manifest records: $manifestRecords
                - Existing train/val/test files: ${if (splitReady) "yes" else "no"}

                Class IDs:
                0 = empty_plot
                1 = growing_wheat
                2 = ripe_wheat

                Before training:
                1. Review every image and its polygon labels. Confirm each polygon follows one field boundary.
                2. Check that every labelled image has exactly one matching YOLO .txt file.
                3. Run: python -m training.validate_export_manifest <dataset-root>
                   This checks that manifest paths point to existing image/label files.
                4. Prepare images/train, images/val, images/test and matching labels folders.
                5. Run: python -m training.validate_dataset <dataset-root>
                6. Run: python -m training.validate_split_leakage <dataset-root>
                7. Split by source session, never randomly by individual frame. Keep all frames from one video or live teaching session in one split.
                8. Do not use unreviewed frames or user notes as ground-truth labels.

                The app exports collected files without moving, renaming, or automatically splitting them.
                A successful ZIP export does not mean the dataset passed validation or that a model was trained.
            """.trimIndent() + "\n"
            contentResolver.openOutputStream(uri)?.use { output ->
                ZipOutputStream(output).use { zip ->
                    allFiles.forEach { file ->
                        zip.putNextEntry(ZipEntry(file.relativeTo(root).invariantSeparatorsPath))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                    zip.putNextEntry(ZipEntry("DATASET_EXPORT_README.txt"))
                    zip.write(exportGuide.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
            } ?: error("Could not open destination")
            Toast.makeText(this, "Dataset ZIP exported. Read DATASET_EXPORT_README.txt before training.", Toast.LENGTH_LONG).show()
            info.text = "Exported ${imageFiles.size} images, ${labelFiles.size} unassigned labels, and $manifestRecords manifest records. The ZIP includes a preparation guide; no split or model training was performed."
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
        canvasView.setAnnotations(labelLines)
        updateInfo()
    }

    private fun labelFileNameFor(sourceImage: File): String {
        val liveSession = sourceImage.parentFile?.takeIf { it.name == "frames" }?.parentFile
        val baseName = if (liveSession != null) liveSession.name + "_" + sourceImage.nameWithoutExtension
            else sourceImage.nameWithoutExtension
        return "$baseName.txt"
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
        val labelFile = File(labelDir, labelFileNameFor(imageFile))
        labelFile.writeText(labelLines.joinToString("\n") + "\n")
        updateAnnotationManifest(labelFile)
        Toast.makeText(this, "Saved ${labelLines.size} field labels in app storage.", Toast.LENGTH_LONG).show()
        info.text = "Saved ${labelLines.size} field examples for ${imageFile.name}. Annotation metadata was added to the dataset manifest."
    }

    /** Keeps one up-to-date JSONL record per annotated image, including live-session provenance. */
    private fun updateAnnotationManifest(labelFile: File) {
        val datasetRoot = File(filesDir, "dataset")
        val manifest = File(datasetRoot, "annotations.jsonl")
        val parent = imageFile.parentFile
        val sessionDirectory = if (parent?.name == "frames") parent.parentFile else null
        val sourceType = when {
            sessionDirectory != null -> "live_teaching"
            imageFile.nameWithoutExtension.startsWith("video_") -> "video"
            imageFile.nameWithoutExtension.startsWith("capture_") -> "captured_screenshot"
            else -> "image_picker_or_import"
        }
        // Keep frames from one imported video together, but do not collapse
        // unrelated manually imported screenshots into a fake shared "frame" session.
        val sessionId = when {
            sessionDirectory != null -> sessionDirectory.name
            sourceType == "video" -> imageFile.nameWithoutExtension.substringBeforeLast("_", imageFile.nameWithoutExtension)
            else -> imageFile.nameWithoutExtension
        }
        val classCounts = labelLines.mapNotNull { it.trim().split(Regex("\\s+")).firstOrNull()?.toIntOrNull() }
            .groupingBy { it }.eachCount()
        val record = JSONObject()
            .put("image_filename", imageFile.name)
            .put("label_filename", labelFile.name)
            .put("image_relative_path", imageFile.relativeTo(datasetRoot).invariantSeparatorsPath)
            .put("label_relative_path", labelFile.relativeTo(datasetRoot).invariantSeparatorsPath)
            .put("session_id", sessionId)
            .put("source_type", sourceType)
            .put("annotation_status", "annotated")
            .put("polygon_count", labelLines.size)
            .put("class_counts", JSONObject().apply { classCounts.forEach { (id, count) -> put(id.toString(), count) } })
            .put("updated_at_epoch_ms", System.currentTimeMillis())
        val retained = if (manifest.isFile) manifest.readLines().filter { line ->
            runCatching { JSONObject(line).optString("image_relative_path") != record.optString("image_relative_path") }.getOrDefault(true)
        } else emptyList()
        manifest.parentFile?.mkdirs()
        manifest.writeText((retained + record.toString()).joinToString("\n", postfix = "\n"))
    }

    private fun updateInfo() {
        val className = when (selectedClass) { 0 -> "empty_plot"; 1 -> "growing_wheat"; else -> "ripe_wheat" }; info.text = "Teaching class: $className • boundary points: ${canvasView.points().size} • fields marked in this frame: ${labelLines.size}. Trace one field at a time."
    }

    companion object {
        private const val OPEN_IMAGE = 5101
        private const val EXPORT_DATASET = 5102
        private const val OPEN_VIDEO = 5103
        private const val FRAME_INTERVAL_MS = 1500L
    }
}

private class PolygonAnnotationView(context: android.content.Context) : View(context) {
    private var bitmap: Bitmap? = null
    private val vertices = mutableListOf<Pair<Float, Float>>()
    private val annotations = mutableListOf<Pair<Int, List<Pair<Float, Float>>>>()
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val annotationPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(35, 150, 75)
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }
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
        annotations.clear()
        invalidate()
    }

    /** Restores saved YOLO polygons as a visual review overlay. */
    fun setAnnotations(lines: List<String>) {
        annotations.clear()
        lines.forEach { line ->
            val values = line.trim().split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
            if (values.size >= 7 && values.size % 2 == 1) {
                val classId = values[0].toInt().coerceIn(0, 2)
                val points = values.drop(1).chunked(2).map { it[0] to it[1] }
                annotations += classId to points
            }
        }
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
        annotations.forEach { (classId, points) ->
            if (points.size >= 3) {
                val savedPath = Path()
                points.forEachIndexed { index, point ->
                    val x = left + point.first * image.width * scale
                    val y = top + point.second * image.height * scale
                    if (index == 0) savedPath.moveTo(x, y) else savedPath.lineTo(x, y)
                }
                savedPath.close()
                annotationPaint.color = when (classId) {
                    0 -> Color.rgb(35, 105, 190)
                    1 -> Color.rgb(35, 150, 75)
                    else -> Color.rgb(210, 135, 30)
                }
                canvas.drawPath(savedPath, annotationPaint)
            }
        }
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
