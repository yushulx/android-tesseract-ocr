package com.dynamsoft.ocrlab.engine

import android.graphics.Bitmap

/**
 * Identifiers for the OCR engines that can run on the same image.
 */
enum class EngineId(val displayName: String) {
    TESSERACT("Tesseract 5"),
    MLKIT("ML Kit")
}

/**
 * Which engine(s) the next run should use.
 */
enum class EngineSelection(val engines: List<EngineId>) {
    TESSERACT(listOf(EngineId.TESSERACT)),
    MLKIT(listOf(EngineId.MLKIT)),
    COMPARE(listOf(EngineId.TESSERACT, EngineId.MLKIT))
}

/**
 * Common contract for an on-device OCR engine.
 */
interface OcrEngine {

    val id: EngineId

    /** Short version line shown under the engine name in the result card. */
    val detail: String

    /**
     * Recognizes text in [bitmap]. Implementations may switch threads, but the
     * call is always made from a coroutine, never from the UI thread.
     */
    suspend fun recognize(bitmap: Bitmap): OcrResult

    /** Frees native or model resources. Safe to call more than once. */
    fun release()
}

/**
 * Result of a single recognition pass.
 *
 * [elapsedMs] measures only the recognition call so repeated runs stay comparable.
 */
data class OcrResult(
    val engineId: EngineId,
    val engineDetail: String,
    val text: String,
    val elapsedMs: Long,
    val meanConfidence: Int?
) {
    val charCount: Int = text.count { !it.isWhitespace() }

    val wordCount: Int = text.split(WHITESPACE).count { it.isNotBlank() }

    val lineCount: Int = text.lineSequence().count { it.isNotBlank() }

    companion object {
        private val WHITESPACE = Regex("\\s+")
    }
}
