package com.dynamsoft.ocrlab.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import java.io.IOException

/**
 * Decodes user-selected images into a software bitmap that both engines can read.
 *
 * Large camera photos are downscaled to [MAX_EDGE_PX] on the long edge. This keeps
 * memory use predictable and avoids paying for pixels that no OCR engine needs.
 */
object BitmapLoader {

    private const val MAX_EDGE_PX = 2000

    fun load(context: Context, uri: Uri): Bitmap =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(context, uri)
        } else {
            decodeLegacy(context, uri)
        }

    /**
     * ImageDecoder applies the EXIF orientation and lets us pick a sample size
     * while decoding. ALLOCATOR_SOFTWARE is required because Tesseract reads the
     * bitmap pixels through JNI, which fails on hardware bitmaps.
     */
    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(context: Context, uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            decoder.setTargetSampleSize(sampleSizeFor(info.size.width, info.size.height))
        }
    }

    /** API 24-27 fallback: bounds pass, sampled decode, then a manual EXIF rotation. */
    private fun decodeLegacy(context: Context, uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IOException("Unable to decode $uri")

        val degrees = context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).rotationDegrees
        } ?: 0
        if (degrees == 0) return decoded

        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    /** Returns the smallest power-of-two sample size that keeps the long edge under the cap. */
    private fun sampleSizeFor(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        while (maxOf(width, height) / sample > MAX_EDGE_PX) {
            sample *= 2
        }
        return sample
    }
}
