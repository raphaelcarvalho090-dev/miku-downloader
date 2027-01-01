package com.mikudownloader.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.webkit.MimeTypeMap
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.mikudownloader.app.databinding.ActivityMainBinding
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var app: MikuApp

    private var audioOnly = false
    private var isDownloading = false
    private var videoQualities: List<String> = YouTubeHelper.STANDARD_QUALITIES
    private var selectedVideoQuality: String = YouTubeHelper.DEFAULT_QUALITY
    private var probeJob: Job? = null
    private var lastProbedUrl: String = ""
    private var probeSeq: Int = 0

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDownload()
        } else {
            setStatus(
                getString(R.string.status_error),
                R.color.status_error,
                "Permissão de armazenamento necessária para salvar em Downloads."
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        app = application as MikuApp

        setupModeToggle()
        setupQualitySpinner(videoQualities, selectedVideoQuality, enabled = true)
        setupUrlWatcher()

        binding.downloadButton.setOnClickListener {
            onDownloadClicked()
        }
    }

    private fun setupModeToggle() {
        updateModeStyles()
        binding.modeVideoBtn.setOnClickListener {
            if (!isDownloading && audioOnly) {
                audioOnly = false
                updateModeStyles()
                setupQualitySpinner(videoQualities, selectedVideoQuality, enabled = true)
            }
        }
        binding.modeAudioBtn.setOnClickListener {
            if (!isDownloading && !audioOnly) {
                selectedVideoQuality = binding.qualitySpinner.selectedItem?.toString()
                    ?: YouTubeHelper.DEFAULT_QUALITY
                audioOnly = true
                updateModeStyles()
                val label = if (app.isFfmpegReady) {
                    getString(R.string.quality_audio_mp3)
                } else {
                    "Melhor áudio"
                }
                setupQualitySpinner(listOf(label), label, enabled = false)
            }
        }
    }

    private fun updateModeStyles() {
        if (audioOnly) {
            binding.modeVideoBtn.background = null
            binding.modeVideoBtn.setTextColor(ContextCompat.getColor(this, R.color.text_dark))
            binding.modeAudioBtn.setBackgroundResource(R.drawable.segment_active_bg)
            binding.modeAudioBtn.setTextColor(ContextCompat.getColor(this, R.color.white))
        } else {
            binding.modeVideoBtn.setBackgroundResource(R.drawable.segment_active_bg)
            binding.modeVideoBtn.setTextColor(ContextCompat.getColor(this, R.color.white))
            binding.modeAudioBtn.background = null
            binding.modeAudioBtn.setTextColor(ContextCompat.getColor(this, R.color.text_dark))
        }
    }

    private fun setupQualitySpinner(items: List<String>, selected: String, enabled: Boolean) {
        val adapter = ArrayAdapter(this, R.layout.item_quality_selected, items).apply {
            setDropDownViewResource(R.layout.item_quality_dropdown)
        }
        binding.qualitySpinner.adapter = adapter
        val idx = items.indexOf(selected).takeIf { it >= 0 } ?: 0
        binding.qualitySpinner.setSelection(idx)
        binding.qualitySpinner.isEnabled = enabled
        binding.qualitySpinner.alpha = if (enabled) 1f else 0.72f
    }

    private fun setupUrlWatcher() {
        binding.urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                onDownloadClicked()
                true
            } else {
                false
            }
        }

        binding.urlInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (isDownloading) return
                val rawUrl = s?.toString()?.trim().orEmpty()

                if (rawUrl.isEmpty()) {
                    probeJob?.cancel()
                    lastProbedUrl = ""
                    videoQualities = YouTubeHelper.STANDARD_QUALITIES
                    selectedVideoQuality = YouTubeHelper.DEFAULT_QUALITY
                    binding.videoTitleText.text = ""
                    if (!audioOnly) {
                        setupQualitySpinner(videoQualities, selectedVideoQuality, enabled = true)
                    }
                    binding.progressBar.progress = 0
                    setStatus(
                        getString(R.string.status_waiting),
                        R.color.status_waiting,
                        getString(R.string.detail_default)
                    )
                    return
                }

                val currentStatus = binding.statusText.text.toString()
                if (rawUrl != lastProbedUrl &&
                    (currentStatus == getString(R.string.status_done) ||
                        currentStatus == getString(R.string.status_error))
                ) {
                    binding.progressBar.progress = 0
                    setStatus(
                        getString(R.string.status_waiting),
                        R.color.status_waiting,
                        getString(R.string.detail_default)
                    )
                }

                probeJob?.cancel()
                if (YouTubeHelper.isValidYouTubeUrl(rawUrl) && rawUrl != lastProbedUrl) {
                    probeJob = lifecycleScope.launch {
                        delay(600)
                        fetchAvailableQualities(rawUrl)
                    }
                }
            }
        })
    }

    private suspend fun fetchAvailableQualities(rawUrl: String) {
        if (isDownloading || rawUrl != binding.urlInput.text?.toString()?.trim()) return

        lastProbedUrl = rawUrl
        val currentSeq = ++probeSeq
        binding.videoTitleText.text = getString(R.string.detail_checking)

        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (!app.ensureInitialized()) {
                    throw IllegalStateException(app.initError ?: "Motor de download indisponível.")
                }
                val request = YoutubeDLRequest(YouTubeHelper.normalizeUrl(rawUrl)).apply {
                    addOption("--no-playlist")
                }
                val info = YoutubeDL.getInstance().getInfo(request)
                val title = info.title.orEmpty().trim()

                val hasFfmpeg = app.isFfmpegReady
                val heights = mutableSetOf<Int>()
                info.formats?.forEach { fmt ->
                    val h: Int? = fmt.height
                    val vcodec = fmt.vcodec
                    val acodec = fmt.acodec
                    if (h != null && h >= 144 && vcodec != null && vcodec != "none") {
                        if (hasFfmpeg || (acodec != null && acodec != "none")) {
                            heights.add(h)
                        }
                    }
                }

                val qualities = mutableListOf(YouTubeHelper.DEFAULT_QUALITY)
                heights.sortedDescending().forEach { h ->
                    val label = "${h}p"
                    if (label !in qualities) qualities.add(label)
                }
                Pair(title, if (qualities.size > 1) qualities else YouTubeHelper.STANDARD_QUALITIES)
            }
        }

        if (currentSeq != probeSeq || isDownloading) return

        result.onSuccess { (title, qualities) ->
            videoQualities = qualities
            binding.videoTitleText.text = if (title.isNotEmpty()) {
                YouTubeHelper.shorten(title, 58)
            } else {
                ""
            }
            if (!audioOnly) {
                val keep = if (selectedVideoQuality in qualities) {
                    selectedVideoQuality
                } else {
                    YouTubeHelper.DEFAULT_QUALITY
                }
                selectedVideoQuality = keep
                setupQualitySpinner(qualities, keep, enabled = true)
            }
        }.onFailure {
            binding.videoTitleText.text = ""
        }
    }

    private fun onDownloadClicked() {
        if (isDownloading) return

        val rawUrl = binding.urlInput.text?.toString()?.trim().orEmpty()
        if (rawUrl.isEmpty()) {
            binding.progressBar.progress = 0
            setStatus(
                getString(R.string.status_error),
                R.color.status_error,
                "Cole um link do YouTube antes de baixar."
            )
            return
        }

        if (!YouTubeHelper.isValidYouTubeUrl(rawUrl)) {
            binding.progressBar.progress = 0
            setStatus(
                getString(R.string.status_error),
                R.color.status_error,
                "Link inválido. Cole um link válido do YouTube."
            )
            return
        }

        // Android 9 (API 28) ou inferior requer permissão explícita para pasta Downloads
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }

        startDownload()
    }

    private fun startDownload() {
        val rawUrl = binding.urlInput.text?.toString()?.trim().orEmpty()
        val url = YouTubeHelper.normalizeUrl(rawUrl)
        val chosenQuality = if (!audioOnly) {
            (binding.qualitySpinner.selectedItem?.toString() ?: YouTubeHelper.DEFAULT_QUALITY).also {
                selectedVideoQuality = it
            }
        } else {
            YouTubeHelper.DEFAULT_QUALITY
        }

        isDownloading = true
        setControlsEnabled(false)
        binding.progressBar.progress = 2
        setStatus("Baixando…", R.color.status_downloading, "Preparando download…")

        lifecycleScope.launch {
            var lastProgress = 2
            val tempDir = File(cacheDir, "miku_dl_${System.currentTimeMillis()}")

            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    if (!app.ensureInitialized()) {
                        throw IllegalStateException(app.initError ?: "Falha ao inicializar yt-dlp.")
                    }

                    tempDir.mkdirs()
                    val hasFfmpeg = app.isFfmpegReady

                    val request = YoutubeDLRequest(url).apply {
                        addOption("--no-playlist")
                        addOption("--restrict-filenames")
                        addOption("-f", YouTubeHelper.buildFormatSelector(audioOnly, chosenQuality, hasFfmpeg))
                        addOption("-o", "${tempDir.absolutePath}/%(title).100s.%(ext)s")

                        if (audioOnly && hasFfmpeg) {
                            addOption("-x")
                            addOption("--audio-format", "mp3")
                            addOption("--audio-quality", "192K")
                        } else if (!audioOnly && hasFfmpeg) {
                            addOption("--merge-output-format", "mp4")
                        }
                    }

                    YoutubeDL.getInstance().execute(request) { progress, _, line ->
                        val p = progress.toInt().coerceIn(0, 97)
                        if (p > lastProgress) {
                            lastProgress = p
                        }
                        val detail = when {
                            line.contains("[ExtractAudio]", ignoreCase = true) ->
                                "Convertendo para MP3…"
                            line.contains("[Merger]", ignoreCase = true) ->
                                "Unindo vídeo e áudio…"
                            else -> ""
                        }
                        val displayProgress = lastProgress
                        runOnUiThread {
                            if (isDownloading && !isFinishing && !isDestroyed) {
                                binding.progressBar.progress = displayProgress
                                setStatus("Baixando… $displayProgress%", R.color.status_downloading, detail)
                            }
                        }
                    }

                    val downloadedFile = tempDir.listFiles()
                        ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                        ?.maxByOrNull { it.lastModified() }
                        ?: throw IllegalStateException("Nenhum arquivo foi gerado pelo download.")

                    val savedName = saveToPublicDownloads(downloadedFile)
                    savedName
                }.also {
                    tempDir.deleteRecursively()
                }
            }

            isDownloading = false
            setControlsEnabled(true)

            outcome.onSuccess { savedName ->
                binding.progressBar.progress = 100
                setStatus(
                    getString(R.string.status_done),
                    R.color.status_done,
                    "Salvo em Downloads: ${YouTubeHelper.shorten(savedName, 48)}"
                )
            }.onFailure { err ->
                binding.progressBar.progress = 0
                setStatus(
                    getString(R.string.status_error),
                    R.color.status_error,
                    YouTubeHelper.friendlyErrorMessage(err)
                )
            }
        }
    }

    private fun saveToPublicDownloads(source: File): String {
        val ext = source.extension.lowercase()
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: if (ext == "mp3") "audio/mpeg" else "video/mp4"
        val fileName = source.name

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Não foi possível criar o arquivo em Downloads.")

            contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(source).use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Falha ao gravar arquivo em Downloads.")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            return fileName
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()

            var dest = File(downloadsDir, fileName)
            if (dest.exists()) {
                val base = source.nameWithoutExtension
                var counter = 1
                while (dest.exists()) {
                    dest = File(downloadsDir, "${base}_$counter.$ext")
                    counter++
                }
            }
            FileInputStream(source).use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out)
                }
            }
            MediaScannerConnection.scanFile(this, arrayOf(dest.absolutePath), arrayOf(mimeType), null)
            return dest.name
        }
    }

    private fun setControlsEnabled(enabled: Boolean) {
        binding.urlInput.isEnabled = enabled
        binding.modeVideoBtn.isEnabled = enabled
        binding.modeAudioBtn.isEnabled = enabled
        binding.downloadButton.isEnabled = enabled
        binding.downloadButton.text = if (enabled) {
            getString(R.string.btn_download)
        } else {
            getString(R.string.btn_downloading)
        }
        binding.qualitySpinner.isEnabled = enabled && !audioOnly
        binding.qualitySpinner.alpha = if (enabled && !audioOnly) 1f else 0.72f
    }

    private fun setStatus(text: String, colorRes: Int, detail: String) {
        binding.statusText.text = text
        binding.statusText.setTextColor(ContextCompat.getColor(this, colorRes))
        binding.detailText.text = detail
    }
}
