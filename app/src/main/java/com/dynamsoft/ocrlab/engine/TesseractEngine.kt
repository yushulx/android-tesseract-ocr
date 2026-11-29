package com.dynamsoft.ocrlab.engine

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Tesseract 5 engine backed by Tesseract4Android.
 *
 * The traineddata model ships inside the APK (assets/tessdata) and is copied to
 * the app's private storage on first use, because Tesseract needs a real file
 * path and Android 10+ blocks reads from the old external storage location.
 */
class TesseractEngine(private val context: Context) : OcrEngine {

    override val id: EngineId = EngineId.TESSERACT

    override val detail: String = "Tesseract 5.5.1 · tessdata_fast eng"

    private val mutex = Mutex()

    @Volatile
    private var api: TessBaseAPI? = null

    /** True while a native call is in flight; recycling then would crash the process. */
    @Volatile
    private var recognizing = false

    override suspend fun recognize(bitmap: Bitmap): OcrResult = mutex.withLock {
        withContext(Dispatchers.Default) {
            val tess = ensureApi()

            recognizing = true
            try {
                val startedAt = SystemClock.elapsedRealtime()
                tess.setImage(bitmap)
                val text = tess.getUTF8Text().orEmpty()
                val elapsedMs = SystemClock.elapsedRealtime() - startedAt

                OcrResult(
                    engineId = id,
                    engineDetail = detail,
                    text = text,
                    elapsedMs = elapsedMs,
                    meanConfidence = tess.meanConfidence()
                )
            } finally {
                recognizing = false
            }
        }
    }

    override fun release() {
        // If the user leaves mid-recognition, let the process reclaim the native
        // instance instead of pulling it out from under the running call.
        if (recognizing) return
        api?.recycle()
        api = null
    }

    /**
     * Creates and initializes the native engine once. Tesseract initialization is
     * expensive, so it is kept outside the measured region.
     */
    private fun ensureApi(): TessBaseAPI {
        api?.let { return it }

        val dataDir = File(context.filesDir, DATA_DIR)
        val tessdataDir = File(dataDir, TESSDATA_DIR)
        if (!tessdataDir.exists() && !tessdataDir.mkdirs()) {
            throw IOException("Cannot create ${tessdataDir.absolutePath}")
        }

        val model = File(tessdataDir, "$LANGUAGE.traineddata")
        if (!model.exists() || model.length() == 0L) {
            copyAsset("$TESSDATA_DIR/$LANGUAGE.traineddata", model)
        }

        val created = TessBaseAPI()
        if (!created.init(dataDir.absolutePath, LANGUAGE)) {
            created.recycle()
            throw IllegalStateException("Tesseract failed to load the $LANGUAGE model")
        }
        created.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)

        api = created
        return created
    }

    /** Copies a bundled model next to its final name, then renames atomically. */
    private fun copyAsset(assetPath: String, target: File) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        context.assets.open(assetPath).use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        }
        if (!temp.renameTo(target)) {
            target.delete()
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    companion object {
        private const val DATA_DIR = "tesseract"
        private const val TESSDATA_DIR = "tessdata"
        private const val LANGUAGE = "eng"
    }
}
