package com.dynamsoft.ocrlab.engine

import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

/**
 * ML Kit Text Recognition v2 engine with the bundled Latin model.
 *
 * The bundled dependency works offline; ML Kit also offers an unbundled variant
 * that downloads the model from Play Services on first use.
 */
class MlKitEngine : OcrEngine {

    override val id: EngineId = EngineId.MLKIT

    override val detail: String = "ML Kit Text Recognition v2 · bundled Latin model"

    private val recognizerDelegate = lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val recognizer: TextRecognizer by recognizerDelegate

    override suspend fun recognize(bitmap: Bitmap): OcrResult {
        val startedAt = SystemClock.elapsedRealtime()
        val image = InputImage.fromBitmap(bitmap, 0)
        val text = recognizer.process(image).await()
        val elapsedMs = SystemClock.elapsedRealtime() - startedAt

        return OcrResult(
            engineId = id,
            engineDetail = detail,
            text = flatten(text),
            elapsedMs = elapsedMs,
            meanConfidence = meanConfidence(text)
        )
    }

    override fun release() {
        if (recognizerDelegate.isInitialized()) {
            recognizer.close()
        }
    }

    /**
     * Rebuilds plain text in reading order.
     *
     * ML Kit returns blocks in detection order, which is not always top-to-bottom
     * (a receipt with a centered header and right-aligned prices comes out
     * scrambled). Sorting the line boxes by geometry produces a stable layout that
     * can be compared line by line with Tesseract's output.
     */
    private fun flatten(result: Text): String {
        val lines = result.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                if (line.text.isBlank()) null else LineBox(box.top, box.bottom, box.left, line.text)
            }
            .sortedWith(compareBy({ it.top }, { it.left }))

        if (lines.isEmpty()) return result.text.orEmpty()

        val rows = mutableListOf<MutableList<LineBox>>()
        for (line in lines) {
            val row = rows.lastOrNull()
            val sameRow = row != null && kotlin.math.abs(line.centerY - row.map { it.centerY }.average()) <
                maxOf(line.height, row.maxOf { it.height }) * 0.6f
            if (sameRow) row!!.add(line) else rows.add(mutableListOf(line))
        }

        return rows.joinToString("\n") { row ->
            row.sortedBy { it.left }.joinToString("  ") { it.text }
        }
    }

    private data class LineBox(val top: Int, val bottom: Int, val left: Int, val text: String) {
        val height: Int get() = (bottom - top).coerceAtLeast(1)
        val centerY: Float get() = (top + bottom) / 2f
    }

    /**
     * ML Kit only reports element confidence for some models and scripts; when it
     * is absent the UI shows "n/a" instead of inventing a number.
     */
    private fun meanConfidence(result: Text): Int? {
        val values = result.textBlocks
            .flatMap { it.lines }
            .flatMap { it.elements }
            .mapNotNull { it.confidence }
        if (values.isEmpty()) return null
        return (values.average() * 100).roundToInt()
    }
}
