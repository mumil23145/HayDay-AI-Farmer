package com.hayday.aifarmer.vision

import android.graphics.Bitmap
import com.hayday.aifarmer.agent.LandmarkMatch
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Multi-radius patch matcher for consecutive farm screenshots.
 *
 * Descriptors are sampled at several patch radii to tolerate moderate apparent
 * scale changes. This remains a lightweight baseline: it is not ORB/SIFT, does
 * not guarantee scale invariance, and must be validated on real gameplay frames.
 */
class BitmapPatchLandmarkMatcher(
    private val maxFeatures: Int = 180,
    private val gridColumns: Int = 8,
    private val gridRows: Int = 12,
    private val patchRadius: Int = 4,
    private val descriptorScaleFactors: List<Float> = listOf(0.7f, 1.0f, 1.4f),
    private val maxDescriptorDistance: Float = 0.42f,
    private val ratioThreshold: Float = 0.82f
) {
    init {
        require(maxFeatures > 0 && gridColumns > 0 && gridRows > 0)
        require(patchRadius >= 2)
        require(descriptorScaleFactors.isNotEmpty())
        require(descriptorScaleFactors.all { it.isFinite() && it > 0f })
        require(descriptorScaleFactors.distinct().size == descriptorScaleFactors.size)
        require(maxDescriptorDistance.isFinite() && maxDescriptorDistance > 0f)
        require(ratioThreshold.isFinite() && ratioThreshold in 0f..1f)
    }

    fun match(previous: Bitmap, current: Bitmap): List<LandmarkMatch> {
        if (previous.width != current.width || previous.height != current.height) return emptyList()
        val width = previous.width
        val height = previous.height
        val margin = maximumPatchRadius() + 2
        if (width <= margin * 2 || height <= margin * 2) return emptyList()

        val oldGray = grayscale(previous)
        val newGray = grayscale(current)
        val oldFeatures = features(oldGray, width, height)
        val newFeatures = features(newGray, width, height)
        if (oldFeatures.isEmpty() || newFeatures.isEmpty()) return emptyList()

        val forward = nearestMatches(oldFeatures, newFeatures)
        val reverse = nearestMatches(newFeatures, oldFeatures)
        val result = mutableListOf<LandmarkMatch>()
        forward.forEachIndexed { oldIndex, candidate ->
            if (candidate == null) return@forEachIndexed
            val (newIndex, distance, ratio) = candidate
            val reverseCandidate = reverse[newIndex] ?: return@forEachIndexed
            if (reverseCandidate.first != oldIndex) return@forEachIndexed
            val old = oldFeatures[oldIndex]
            val new = newFeatures[newIndex]
            val confidence = (1f - distance / maxDescriptorDistance) * (1f - ratio * 0.35f)
            result += LandmarkMatch(
                previousX = old.x.toFloat() / (width - 1),
                previousY = old.y.toFloat() / (height - 1),
                currentX = new.x.toFloat() / (width - 1),
                currentY = new.y.toFloat() / (height - 1),
                confidence = confidence.coerceIn(0f, 1f)
            )
        }
        return result
    }

    private data class Feature(val x: Int, val y: Int, val descriptors: List<FloatArray>)

    private fun maximumPatchRadius(): Int =
        ceil(patchRadius * descriptorScaleFactors.max()).toInt()

    private fun features(gray: FloatArray, width: Int, height: Int): List<Feature> {
        val margin = maximumPatchRadius() + 2
        val candidates = mutableListOf<Pair<Float, Feature>>()
        val cellWidth = max(1, (width - margin * 2) / gridColumns)
        val cellHeight = max(1, (height - margin * 2) / gridRows)
        for (gy in 0 until gridRows) {
            for (gx in 0 until gridColumns) {
                val left = margin + gx * cellWidth
                val right = minOf(width - margin, left + cellWidth)
                val top = margin + gy * cellHeight
                val bottom = minOf(height - margin, top + cellHeight)
                var best: Pair<Float, Feature>? = null
                var y = top
                while (y < bottom) {
                    var x = left
                    while (x < right) {
                        val score = cornerScore(gray, width, x, y)
                        if (score > 0.018f && (best == null || score > best!!.first)) {
                            best = score to Feature(
                                x, y,
                                descriptorScaleFactors.map { scale -> descriptor(gray, width, x, y, scale) }
                            )
                        }
                        x += 2
                    }
                    y += 2
                }
                if (best != null) candidates += best!!
            }
        }
        return candidates.sortedByDescending { it.first }.take(maxFeatures).map { it.second }
    }

    private fun cornerScore(gray: FloatArray, width: Int, x: Int, y: Int): Float {
        var xx = 0f
        var yy = 0f
        var xy = 0f
        for (dy in -1..1) for (dx in -1..1) {
            val gx = gray[(y + dy) * width + x + dx + 1] - gray[(y + dy) * width + x + dx - 1]
            val gy = gray[(y + dy + 1) * width + x + dx] - gray[(y + dy - 1) * width + x + dx]
            xx += gx * gx
            yy += gy * gy
            xy += gx * gy
        }
        val trace = xx + yy
        val determinant = xx * yy - xy * xy
        return (determinant - 0.04f * trace * trace).coerceAtLeast(0f)
    }

    /** Fixed 9x9 normalized descriptor sampled over a selectable physical radius. */
    private fun descriptor(
        gray: FloatArray,
        width: Int,
        x: Int,
        y: Int,
        scale: Float
    ): FloatArray {
        val radius = patchRadius * scale
        val side = patchRadius * 2 + 1
        val values = FloatArray(side * side)
        var index = 0
        var mean = 0f
        for (dy in -patchRadius..patchRadius) for (dx in -patchRadius..patchRadius) {
            val sx = (x + dx * radius / patchRadius).toInt()
            val sy = (y + dy * radius / patchRadius).toInt()
            val value = gray[sy * width + sx]
            values[index++] = value
            mean += value
        }
        mean /= values.size
        var variance = 0f
        for (value in values) variance += (value - mean) * (value - mean)
        val deviation = sqrt(variance / values.size).coerceAtLeast(0.025f)
        for (i in values.indices) values[i] = ((values[i] - mean) / deviation).coerceIn(-3f, 3f) / 3f
        return values
    }

    private fun nearestMatches(
        source: List<Feature>,
        target: List<Feature>
    ): List<Triple<Int, Float, Float>?> {
        return source.map { feature ->
            var bestIndex = -1
            var best = Float.POSITIVE_INFINITY
            var second = Float.POSITIVE_INFINITY
            target.forEachIndexed { index, candidate ->
                val distance = descriptorDistance(feature, candidate)
                if (distance < best) {
                    second = best
                    best = distance
                    bestIndex = index
                } else if (distance < second) {
                    second = distance
                }
            }
            if (bestIndex < 0 || best > maxDescriptorDistance) null
            else {
                val ratio = if (second.isFinite() && second > 0f) best / second else 0f
                if (ratio > ratioThreshold) null else Triple(bestIndex, best, ratio)
            }
        }
    }

    private fun descriptorDistance(first: Feature, second: Feature): Float {
        var best = Float.POSITIVE_INFINITY
        first.descriptors.forEach { a ->
            second.descriptors.forEach { b ->
                var sum = 0f
                for (i in a.indices) {
                    val difference = a[i] - b[i]
                    sum += difference * difference
                }
                best = minOf(best, sqrt(sum / a.size))
            }
        }
        return best
    }

    private fun grayscale(bitmap: Bitmap): FloatArray {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return FloatArray(pixels.size) { index ->
            val color = pixels[index]
            val red = (color shr 16) and 0xff
            val green = (color shr 8) and 0xff
            val blue = color and 0xff
            (0.299f * red + 0.587f * green + 0.114f * blue) / 255f
        }
    }
}
