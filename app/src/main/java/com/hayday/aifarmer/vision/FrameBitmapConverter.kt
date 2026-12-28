package com.hayday.aifarmer.vision

import android.graphics.Bitmap
import android.media.Image
import java.nio.ByteBuffer

/**
 * Converts an RGBA_8888 ImageReader frame to an independent Bitmap.
 * The caller owns the returned bitmap and must recycle it after processing.
 */
object FrameBitmapConverter {
    fun toBitmap(image: Image): Bitmap {
        require(image.format == android.graphics.PixelFormat.RGBA_8888) {
            "Expected RGBA_8888 image, received format ${image.format}"
        }
        val plane = image.planes[0]
        val buffer = plane.buffer.duplicate()
        val width = image.width
        val height = image.height
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val pixels = IntArray(width * height)

        for (y in 0 until height) {
            val rowStart = y * rowStride
            for (x in 0 until width) {
                val offset = rowStart + x * pixelStride
                val red = buffer.get(offset).toInt() and 0xff
                val green = buffer.get(offset + 1).toInt() and 0xff
                val blue = buffer.get(offset + 2).toInt() and 0xff
                val alpha = buffer.get(offset + 3).toInt() and 0xff
                pixels[y * width + x] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}
