package com.dynamsoft.ocrlab

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dynamsoft.ocrlab.engine.EngineId
import com.dynamsoft.ocrlab.engine.EngineSelection
import com.dynamsoft.ocrlab.engine.MlKitEngine
import com.dynamsoft.ocrlab.engine.OcrEngine
import com.dynamsoft.ocrlab.engine.OcrResult
import com.dynamsoft.ocrlab.engine.TesseractEngine
import com.dynamsoft.ocrlab.util.SampleImages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Immutable screen state. [results] is filled engine by engine, so the first card
 * appears as soon as the first engine finishes.
 */
data class UiState(
    val image: Bitmap? = null,
    val imageSource: String? = null,
    val selection: EngineSelection = EngineSelection.COMPARE,
    val results: List<OcrResult> = emptyList(),
    val running: Boolean = false,
    val activeEngine: EngineId? = null,
    val elapsedMs: Long = 0L,
    val error: String? = null
)

/**
 * Owns the engines and runs them sequentially on one image.
 *
 * Sequential execution keeps the two timings comparable: running both engines at
 * once would make them compete for the same CPU cores.
 */
class OcrViewModel(application: Application) : AndroidViewModel(application) {

    private val engines: Map<EngineId, OcrEngine> = mapOf(
        EngineId.TESSERACT to TesseractEngine(application),
        EngineId.MLKIT to MlKitEngine()
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var runJob: Job? = null

    fun setImage(bitmap: Bitmap, sourceLabel: String) {
        _uiState.update {
            it.copy(image = bitmap, imageSource = sourceLabel, results = emptyList(), error = null)
        }
    }

    fun loadSampleImage() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val bitmap = withContext(Dispatchers.IO) { SampleImages.loadReceipt(context) }
            setImage(bitmap, context.getString(R.string.source_sample))
        }
    }

    fun select(selection: EngineSelection) {
        _uiState.update { it.copy(selection = selection) }
    }

    fun run() {
        val bitmap = _uiState.value.image ?: return
        if (runJob?.isActive == true) return

        runJob = viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            _uiState.update {
                it.copy(
                    running = true,
                    results = emptyList(),
                    error = null,
                    elapsedMs = 0L,
                    activeEngine = it.selection.engines.firstOrNull()
                )
            }

            val ticker = launch {
                while (isActive) {
                    _uiState.update { it.copy(elapsedMs = SystemClock.elapsedRealtime() - startedAt) }
                    delay(TICK_MS)
                }
            }

            val collected = mutableListOf<OcrResult>()
            try {
                for (engineId in _uiState.value.selection.engines) {
                    _uiState.update { it.copy(activeEngine = engineId) }
                    try {
                        val result = engines.getValue(engineId).recognize(bitmap)
                        collected += result
                        _uiState.update { it.copy(results = collected.toList()) }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        _uiState.update {
                            it.copy(error = "${engineId.displayName} failed: ${error.message ?: error.javaClass.simpleName}")
                        }
                    }
                }
            } finally {
                ticker.cancel()
                _uiState.update { it.copy(running = false, activeEngine = null) }
            }
        }
    }

    override fun onCleared() {
        runJob?.cancel()
        engines.values.forEach { it.release() }
        super.onCleared()
    }

    private companion object {
        const val TICK_MS = 80L
    }
}
