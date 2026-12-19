package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.download.DownloadOutcome
import com.example.data.download.LinkKind
import com.example.data.download.LinkValidator
import com.example.data.download.StorageStats
import com.example.data.download.TikTokPostMetadata
import com.example.data.download.ValidatedLink
import com.example.data.local.AppPreferences
import com.example.data.local.SettingsDataStore
import com.example.data.model.DownloadedVideo
import com.example.data.repository.DownloadRepository
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface HomeDownloadState {
    data object Idle : HomeDownloadState
    data object CheckingLink : HomeDownloadState
    data class Downloading(
        val url: String,
        val bytesDownloaded: Long = 0L,
        val totalBytes: Long = -1L
    ) : HomeDownloadState {
        val fraction: Float?
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data class Saved(val video: DownloadedVideo) : HomeDownloadState
    data class TikTokPreview(val metadata: TikTokPostMetadata) : HomeDownloadState
    data class Cancelled(val url: String) : HomeDownloadState
    data class Error(
        val messageRes: Int,
        val formatArg: Int? = null,
        val detail: String? = null
    ) : HomeDownloadState
}

data class HomeUiState(
    val linkInput: String = "",
    val validatedLink: ValidatedLink = LinkValidator.validate(""),
    val isFromShareIntent: Boolean = false,
    val downloadState: HomeDownloadState = HomeDownloadState.Idle,
    val detectedClipboardLink: String? = null
)

class MainViewModel(
    private val repository: DownloadRepository,
    private val settingsDataStore: SettingsDataStore
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = settingsDataStore.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppPreferences()
        )

    val downloads: StateFlow<List<DownloadedVideo>> = repository.allDownloads
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val latestDownload: StateFlow<DownloadedVideo?> = repository.latestDownload
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _missingFileIds = MutableStateFlow<Set<Long>>(emptySet())
    val missingFileIds: StateFlow<Set<Long>> = _missingFileIds.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _navigateToHomeTrigger = MutableStateFlow(0L)
    val navigateToHomeTrigger: StateFlow<Long> = _navigateToHomeTrigger.asStateFlow()

    private var downloadJob: Job? = null
    private var lastSuggestedClip: String? = null

    init {
        viewModelScope.launch {
            downloads.collect { list ->
                val missing = mutableSetOf<Long>()
                for (video in list) {
                    if (!repository.verifyFileExists(video)) {
                        missing.add(video.id)
                    }
                }
                _missingFileIds.value = missing
                refreshStorageStats()
            }
        }
    }

    fun onLinkChanged(input: String, fromShare: Boolean = false) {
        val validated = LinkValidator.validate(input)
        _homeState.update { current ->
            val resetState = if (current.downloadState is HomeDownloadState.Downloading ||
                current.downloadState is HomeDownloadState.CheckingLink
            ) {
                current.downloadState
            } else {
                HomeDownloadState.Idle
            }
            current.copy(
                linkInput = input,
                validatedLink = validated,
                isFromShareIntent = fromShare,
                downloadState = resetState,
                detectedClipboardLink = if (input.isNotBlank()) null else current.detectedClipboardLink
            )
        }
    }

    fun handleIncomingShareText(sharedText: String) {
        val extracted = LinkValidator.extractFirstUrl(sharedText) ?: sharedText.trim()
        if (extracted.isBlank()) return
        onLinkChanged(extracted, fromShare = true)
        _navigateToHomeTrigger.value = System.currentTimeMillis()
        val validated = LinkValidator.validate(extracted)
        if (validated.isTikTokPage) {
            // Automatically check public oEmbed metadata for a shared TikTok link
            startPrimaryAction()
        }
    }

    fun onClipboardChecked(clipText: String?) {
        val prefs = preferences.value
        if (!prefs.autoPasteLink || clipText.isNullOrBlank()) {
            _homeState.update { it.copy(detectedClipboardLink = null) }
            return
        }
        val currentInput = _homeState.value.linkInput
        if (currentInput.isNotBlank()) return

        val extracted = LinkValidator.extractFirstUrl(clipText) ?: return
        val validated = LinkValidator.validate(extracted)
        if (!validated.isSupported) return
        if (extracted == lastSuggestedClip) return
        lastSuggestedClip = extracted
        _homeState.update { it.copy(detectedClipboardLink = extracted) }
    }

    fun applyDetectedClipboardLink() {
        val link = _homeState.value.detectedClipboardLink ?: return
        onLinkChanged(link, fromShare = false)
    }

    fun dismissDetectedClipboardLink() {
        _homeState.update { it.copy(detectedClipboardLink = null) }
    }

    fun clearLink() {
        cancelDownload()
        _homeState.update {
            HomeUiState(
                linkInput = "",
                validatedLink = LinkValidator.validate(""),
                isFromShareIntent = false,
                downloadState = HomeDownloadState.Idle
            )
        }
    }

    fun startPrimaryAction() {
        val state = _homeState.value
        val validated = state.validatedLink

        when (validated.kind) {
            LinkKind.EMPTY -> return
            LinkKind.INVALID -> {
                _homeState.update {
                    it.copy(downloadState = HomeDownloadState.Error(R.string.error_invalid_url))
                }
                return
            }
            LinkKind.INSECURE_HTTP -> {
                _homeState.update {
                    it.copy(downloadState = HomeDownloadState.Error(R.string.error_insecure_url))
                }
                return
            }
            LinkKind.TIKTOK_PAGE -> {
                val url = validated.normalizedUrl ?: return
                checkTikTokLink(url)
            }
            LinkKind.DIRECT_VIDEO, LinkKind.HTTPS_OTHER -> {
                val url = validated.normalizedUrl ?: return
                downloadDirectVideo(url)
            }
        }
    }

    private fun checkTikTokLink(url: String) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _homeState.update { it.copy(downloadState = HomeDownloadState.CheckingLink) }
            val outcome = repository.checkTikTokLink(
                url = url,
                wifiOnly = preferences.value.wifiOnly
            )
            _homeState.update { current ->
                when (outcome) {
                    is DownloadOutcome.TikTokInfo -> current.copy(
                        downloadState = HomeDownloadState.TikTokPreview(outcome.metadata)
                    )
                    is DownloadOutcome.Error -> current.copy(
                        downloadState = HomeDownloadState.Error(
                            messageRes = outcome.messageRes,
                            formatArg = outcome.formatArg,
                            detail = outcome.detail
                        )
                    )
                    DownloadOutcome.Cancelled -> current.copy(
                        downloadState = HomeDownloadState.Idle
                    )
                    is DownloadOutcome.Saved -> current.copy(
                        downloadState = HomeDownloadState.Saved(outcome.video)
                    )
                }
            }
        }
    }

    private fun downloadDirectVideo(url: String) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            val prefs = preferences.value
            _homeState.update {
                it.copy(
                    downloadState = HomeDownloadState.Downloading(
                        url = url,
                        bytesDownloaded = 0L,
                        totalBytes = -1L
                    )
                )
            }
            val outcome = repository.downloadVideo(
                url = url,
                wifiOnly = prefs.wifiOnly,
                extractMetadata = prefs.extractMetadata,
                onProgress = { progress ->
                    _homeState.update { current ->
                        if (current.downloadState is HomeDownloadState.Downloading) {
                            current.copy(
                                downloadState = HomeDownloadState.Downloading(
                                    url = url,
                                    bytesDownloaded = progress.bytesDownloaded,
                                    totalBytes = progress.totalBytes
                                )
                            )
                        } else {
                            current
                        }
                    }
                }
            )
            _homeState.update { current ->
                when (outcome) {
                    is DownloadOutcome.Saved -> current.copy(
                        downloadState = HomeDownloadState.Saved(outcome.video),
                        isFromShareIntent = false
                    )
                    is DownloadOutcome.Error -> current.copy(
                        downloadState = HomeDownloadState.Error(
                            messageRes = outcome.messageRes,
                            formatArg = outcome.formatArg,
                            detail = outcome.detail
                        )
                    )
                    DownloadOutcome.Cancelled -> current.copy(
                        downloadState = HomeDownloadState.Cancelled(url)
                    )
                    is DownloadOutcome.TikTokInfo -> current.copy(
                        downloadState = HomeDownloadState.TikTokPreview(outcome.metadata)
                    )
                }
            }
            refreshStorageStats()
        }
    }

    fun cancelDownload() {
        repository.cancelActiveDownload()
        downloadJob?.cancel()
        downloadJob = null
        val url = _homeState.value.validatedLink.normalizedUrl.orEmpty()
        _homeState.update { current ->
            if (current.downloadState is HomeDownloadState.Downloading ||
                current.downloadState is HomeDownloadState.CheckingLink
            ) {
                current.copy(downloadState = HomeDownloadState.Cancelled(url))
            } else {
                current
            }
        }
    }

    fun deleteDownload(video: DownloadedVideo) {
        viewModelScope.launch {
            repository.deleteDownload(video, deleteFile = true)
            refreshStorageStats()
        }
    }

    fun clearHistory(deleteFiles: Boolean) {
        viewModelScope.launch {
            repository.clearHistory(deleteFiles = deleteFiles)
            refreshStorageStats()
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = repository.computeStorageStats()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsDataStore.setThemeMode(mode) }
    }

    fun setAccentColor(accent: AccentColorOption) {
        viewModelScope.launch { settingsDataStore.setAccentColor(accent) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setDynamicColor(enabled) }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setWifiOnly(enabled) }
    }

    fun setAutoPasteLink(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setAutoPasteLink(enabled)
            if (!enabled) {
                _homeState.update { it.copy(detectedClipboardLink = null) }
            }
        }
    }

    fun setExtractMetadata(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setExtractMetadata(enabled) }
    }

    class Factory(
        private val repository: DownloadRepository,
        private val settingsDataStore: SettingsDataStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository, settingsDataStore) as T
        }
    }
}
