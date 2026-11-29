package com.dynamsoft.ocrlab

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dynamsoft.ocrlab.databinding.ActivityMainBinding
import com.dynamsoft.ocrlab.databinding.ItemResultBinding
import com.dynamsoft.ocrlab.engine.EngineId
import com.dynamsoft.ocrlab.engine.EngineSelection
import com.dynamsoft.ocrlab.engine.OcrResult
import com.dynamsoft.ocrlab.util.BitmapLoader
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Single-screen OCR workbench: pick an image, choose an engine, compare results.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val viewModel: OcrViewModel by viewModels()

    private var pendingCameraUri: Uri? = null
    private var boundBitmap: Bitmap? = null
    private var renderedSignature: String? = null
    private var shownError: String? = null
    private var scrolledToResults = false

    /** Modern photo picker: no storage permission required on any supported version. */
    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) loadImage(uri, getString(R.string.source_gallery))
    }

    /** Full-resolution capture written to a FileProvider URI in the cache directory. */
    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (saved && uri != null) loadImage(uri, getString(R.string.source_camera))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The header paints behind the status bar, so its icons stay light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // The camera app can push this activity out of memory. Restoring the target
        // URI lets the pending capture result still land in the right place.
        pendingCameraUri = savedInstanceState
            ?.getString(KEY_PENDING_CAMERA_URI)
            ?.let(Uri::parse)

        applyInsets()
        bindEngineToggle()
        bindActions()
        observeState()

        if (savedInstanceState == null) {
            // A shared image wins over the bundled sample.
            if (!handleShareIntent(intent)) viewModel.loadSampleImage()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_CAMERA_URI, pendingCameraUri?.toString())
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.header) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                top = bars.top + resources.getDimensionPixelSize(R.dimen.header_padding_top)
            )
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.scroll) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(bottom = bars.bottom)
            insets
        }
    }

    private fun bindEngineToggle() {
        binding.engineToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            viewModel.select(
                when (checkedId) {
                    R.id.btn_tesseract -> EngineSelection.TESSERACT
                    R.id.btn_mlkit -> EngineSelection.MLKIT
                    else -> EngineSelection.COMPARE
                }
            )
            // Filtering can leave the scroll offset past the new content height,
            // so bring the result section back to the top of the viewport.
            if (viewModel.uiState.value.results.isNotEmpty()) {
                binding.scroll.post {
                    if (binding.resultsLabel.isVisible) {
                        binding.scroll.smoothScrollTo(0, (binding.resultsLabel.top - dp(12)).coerceAtLeast(0))
                    }
                }
            }
        }
    }

    private fun bindActions() {
        binding.btnGallery.setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnCamera.setOnClickListener { openCamera() }
        binding.btnSample.setOnClickListener { viewModel.loadSampleImage() }
        binding.runButton.setOnClickListener {
            if (viewModel.uiState.value.image == null) {
                Snackbar.make(binding.root, R.string.status_no_image, Snackbar.LENGTH_SHORT).show()
            } else {
                viewModel.run()
            }
        }
        binding.aboutButton.setOnClickListener { showAboutDialog() }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: UiState) {
        if (state.image !== boundBitmap) {
            boundBitmap = state.image
            binding.imageView.setImageBitmap(state.image)
        }
        binding.imageView.isVisible = state.image != null
        binding.emptyState.isVisible = state.image == null
        binding.sourceChip.isVisible = state.image != null && state.imageSource != null
        binding.sourceChip.text = state.imageSource.orEmpty()
        binding.sizeChip.isVisible = state.image != null
        state.image?.let { binding.sizeChip.text = "${it.width} × ${it.height}" }

        binding.runButton.isEnabled = !state.running
        binding.runButton.setText(if (state.running) R.string.status_working else R.string.action_extract)
        binding.btnGallery.isEnabled = !state.running
        binding.btnCamera.isEnabled = !state.running
        binding.btnSample.isEnabled = !state.running
        binding.btnTesseract.isEnabled = !state.running
        binding.btnMlkit.isEnabled = !state.running
        binding.btnCompare.isEnabled = !state.running

        renderStatus(state)
        renderResults(state.results.filter { it.engineId in state.selection.engines })

        if (!state.running && state.error != null && state.error != shownError) {
            shownError = state.error
            Snackbar.make(binding.root, state.error, Snackbar.LENGTH_LONG).show()
        }
        if (state.error == null) shownError = null

        // Bring the first result into view once per run, without stealing the scroll
        // position while the user is already reading.
        if (state.running) {
            scrolledToResults = false
        } else if (state.results.isNotEmpty() && !scrolledToResults) {
            scrolledToResults = true
            binding.scroll.post {
                val anchor = if (binding.summaryCard.isVisible) binding.summaryCard else binding.resultsLabel
                binding.scroll.smoothScrollTo(0, (anchor.top - dp(12)).coerceAtLeast(0))
            }
        }
    }

    private fun renderStatus(state: UiState) {
        val visibleResults = state.results.filter { it.engineId in state.selection.engines }

        binding.progress.isVisible = state.running
        binding.statusTime.isVisible = state.running
        binding.statusTime.text = String.format(Locale.US, "%.1f s", state.elapsedMs / 1000f)

        binding.statusText.text = when {
            state.running -> state.activeEngine?.let { getString(R.string.status_running, it.displayName) }
                ?: getString(R.string.status_working)

            state.error != null -> state.error
            visibleResults.isNotEmpty() -> getString(
                R.string.status_done,
                formatDuration(visibleResults.sumOf { it.elapsedMs })
            )

            else -> getString(R.string.status_idle)
        }

        val hasError = !state.running && state.error != null
        binding.statusText.setTextColor(
            ContextCompat.getColor(this, if (hasError) R.color.error else R.color.ink_500)
        )
    }

    /**
     * Rebuilds the result cards only when the payload changed. The live timer ticks
     * every 80 ms and must not force a layout pass on the whole list.
     */
    private fun renderResults(results: List<OcrResult>) {
        val signature = results.joinToString("|") {
            "${it.engineId}:${it.elapsedMs}:${it.text.length}:${it.meanConfidence}"
        }
        if (signature == renderedSignature) return
        renderedSignature = signature

        binding.resultsContainer.removeAllViews()
        binding.resultsLabel.isVisible = results.isNotEmpty()

        val fastest = results.minByOrNull { it.elapsedMs }?.engineId
        results.forEach { result ->
            val item = ItemResultBinding.inflate(layoutInflater, binding.resultsContainer, false)

            item.engineName.text = result.engineId.displayName
            item.engineVersion.text = result.engineDetail
            item.timeValue.text = formatDuration(result.elapsedMs)
            item.statChars.text = getString(R.string.result_chars, result.charCount)
            item.statWords.text = getString(R.string.result_words, result.wordCount)
            item.statLines.text = getString(R.string.result_lines, result.lineCount)
            item.statConfidence.text = result.meanConfidence
                ?.let { getString(R.string.result_confidence, it) }
                ?: getString(R.string.result_confidence_na)
            item.fastestChip.isVisible = results.size > 1 && result.engineId == fastest

            val text = result.text.trim()
            item.resultText.text = text.ifEmpty { getString(R.string.result_empty) }
            item.btnCopy.setOnClickListener { copyText(text) }
            item.btnShare.setOnClickListener { shareText(text) }

            binding.resultsContainer.addView(item.root)
        }

        renderSummary(results)
    }

    private fun renderSummary(results: List<OcrResult>) {
        val tesseract = results.firstOrNull { it.engineId == EngineId.TESSERACT }
        val mlkit = results.firstOrNull { it.engineId == EngineId.MLKIT }
        if (tesseract == null || mlkit == null) {
            binding.summaryCard.isVisible = false
            return
        }

        binding.summaryCard.isVisible = true
        val tesseractLine = "${tesseract.engineId.displayName}  ${formatDuration(tesseract.elapsedMs)} · ${tesseract.charCount} chars"
        val mlkitLine = "${mlkit.engineId.displayName}  ${formatDuration(mlkit.elapsedMs)} · ${mlkit.charCount} chars"

        val slower = max(tesseract.elapsedMs, mlkit.elapsedMs)
        val faster = min(tesseract.elapsedMs, mlkit.elapsedMs)
        val fasterName = if (tesseract.elapsedMs <= mlkit.elapsedMs) {
            tesseract.engineId.displayName
        } else {
            mlkit.engineId.displayName
        }
        val ratio = if (faster > 0) slower.toFloat() / faster else 1f

        binding.summaryBody.text = if (ratio >= 1.05f) {
            getString(
                R.string.summary_body,
                tesseractLine,
                mlkitLine,
                fasterName,
                String.format(Locale.US, "%.1f", ratio)
            )
        } else {
            getString(R.string.summary_same, tesseractLine, mlkitLine)
        }
    }

    private fun openCamera() {
        val captureDir = File(cacheDir, "captures").apply { mkdirs() }
        val fileName = "IMG_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val uri = FileProvider.getUriForFile(
            this,
            "$packageName.fileprovider",
            File(captureDir, fileName)
        )
        pendingCameraUri = uri
        try {
            takePicture.launch(uri)
        } catch (error: Exception) {
            pendingCameraUri = null
            Snackbar.make(binding.root, R.string.status_camera_missing, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun loadImage(uri: Uri, sourceLabel: String) {
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { BitmapLoader.load(this@MainActivity, uri) } }
                .onSuccess { viewModel.setImage(it, sourceLabel) }
                .onFailure {
                    Snackbar.make(binding.root, R.string.status_load_failed, Snackbar.LENGTH_LONG).show()
                }
        }
    }

    private fun handleShareIntent(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND) return false
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?: return false
        loadImage(uri, getString(R.string.source_shared))
        return true
    }

    private fun copyText(text: String) {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        Snackbar.make(binding.root, R.string.status_copied, Snackbar.LENGTH_SHORT).show()
    }

    private fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, getString(R.string.action_share)))
    }

    private fun showAboutDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.about_title)
            .setMessage(R.string.about_body)
            .setPositiveButton(R.string.action_close, null)
            .show()
    }

    private fun formatDuration(ms: Long): String =
        if (ms >= 1000) String.format(Locale.US, "%.2f s", ms / 1000f) else "$ms ms"

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val KEY_PENDING_CAMERA_URI = "pending_camera_uri"
    }
}
