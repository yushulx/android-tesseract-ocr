package com.dynamsoft.ocrlab.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * Provides the receipt photo bundled with the app, so the first run needs no
 * gallery access and every reader of the sample sees the same input image.
 */
object SampleImages {

    private const val RECEIPT_ASSET = "samples/receipt_sample.jpg"

    fun loadReceipt(context: Context): Bitmap =
        context.assets.open(RECEIPT_ASSET).use { BitmapFactory.decodeStream(it) }
}
