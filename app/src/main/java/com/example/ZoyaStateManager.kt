package com.example

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ZoyaState {
    OFFLINE,   // Background service is stopped, Max is asleep
    IDLE,      // Service is running, locally listening for wake word "Hey Max"
    LISTENING, // Live session connected, actively streaming mic audio to Gemini
    THINKING,  // Max is processing, executing tools, or preparing response
    SPEAKING   // Max is actively speaking back using low-latency AudioTrack
}

enum class WakeWordEngineState {
    INACTIVE,
    ACOUSTIC_FALLBACK,
    DOWNLOADING_MODEL,
    VOSK_READY
}

object ZoyaStateManager {
    private val _state = MutableStateFlow(ZoyaState.OFFLINE)
    val state: StateFlow<ZoyaState> = _state

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning

    private val _lastTranscript = MutableStateFlow("Max abhi offline hai. Start karne ke liye orb tap karein.")
    val lastTranscript: StateFlow<String> = _lastTranscript

    private val _userTranscript = MutableStateFlow("")
    val userTranscript: StateFlow<String> = _userTranscript

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel

    private val _wakeWordEngineState = MutableStateFlow(WakeWordEngineState.INACTIVE)
    val wakeWordEngineState: StateFlow<WakeWordEngineState> = _wakeWordEngineState

    private val _wakeWordDownloadProgress = MutableStateFlow(0)
    val wakeWordDownloadProgress: StateFlow<Int> = _wakeWordDownloadProgress

    private val _hasApiKey = MutableStateFlow(false)
    val hasApiKey: StateFlow<Boolean> = _hasApiKey

    private val _isUsingCustomApiKey = MutableStateFlow(false)
    val isUsingCustomApiKey: StateFlow<Boolean> = _isUsingCustomApiKey

    private val _isVoiceLockActive = MutableStateFlow(false)
    val isVoiceLockActive: StateFlow<Boolean> = _isVoiceLockActive

    data class GeneratedWebsite(val title: String, val html: String, val filePath: String)

    private val _latestGeneratedWebsite = MutableStateFlow<GeneratedWebsite?>(null)
    val latestGeneratedWebsite: StateFlow<GeneratedWebsite?> = _latestGeneratedWebsite

    private val _isLiveCameraOpen = MutableStateFlow(false)
    val isLiveCameraOpen: StateFlow<Boolean> = _isLiveCameraOpen

    private val _liveCameraUseFront = MutableStateFlow(false)
    val liveCameraUseFront: StateFlow<Boolean> = _liveCameraUseFront

    fun openLiveCameraVision(useFront: Boolean = false) {
        _liveCameraUseFront.value = useFront
        _isLiveCameraOpen.value = true
    }

    fun closeLiveCameraVision() {
        _isLiveCameraOpen.value = false
    }

    fun updateLatestGeneratedWebsite(title: String, html: String, filePath: String) {
        _latestGeneratedWebsite.value = GeneratedWebsite(title, html, filePath)
    }

    fun clearLatestGeneratedWebsite() {
        _latestGeneratedWebsite.value = null
    }

    @Volatile
    var enrollmentFrameListener: ((ShortArray, Int) -> Unit)? = null

    // Direct reference to the active service, set by BackgroundAudioService
    var backgroundService: BackgroundAudioService? = null

    @Volatile
    private var appContext: android.content.Context? = null

    @Volatile
    private var hasStickyError = false

    fun refreshApiKeyStatus(context: android.content.Context) {
        appContext = context.applicationContext
        _hasApiKey.value = ApiKeyStore.hasAnyApiKey(context)
        _isUsingCustomApiKey.value = ApiKeyStore.hasCustomApiKey(context)
        refreshVoiceLockStatus(context)
    }

    fun refreshVoiceLockStatus(context: android.content.Context) {
        _isVoiceLockActive.value = com.example.voice.OwnerVoiceprintManager.isVoiceLockEnabled(context)
    }

    fun clearStickyErrorToIdle(message: String) {
        hasStickyError = false
        if (_state.value == ZoyaState.IDLE || _state.value == ZoyaState.OFFLINE) {
            updateTranscript(message)
        }
    }

    fun reportError(message: String, targetState: ZoyaState = ZoyaState.IDLE) {
        hasStickyError = true
        _state.value = targetState
        _micLevel.value = 0f
        _lastTranscript.value = HinglishTransliterator.toHinglish(message)
        appContext?.let { ZoyaQuickSettingsTileService.requestTileSync(it) }
    }

    fun updateState(newState: ZoyaState) {
        val prevState = _state.value
        _state.value = newState
        if (newState != ZoyaState.LISTENING) {
            _micLevel.value = 0f
        }
        if (newState == ZoyaState.LISTENING || newState == ZoyaState.THINKING || newState == ZoyaState.SPEAKING) {
            hasStickyError = false
        }
        when (newState) {
            ZoyaState.OFFLINE -> {
                hasStickyError = false
                _userTranscript.value = ""
                updateTranscript("Max abhi offline hai, Sir. Start karne ke liye orb tap karein.")
            }
            ZoyaState.IDLE -> {
                if (!hasStickyError) {
                    updateTranscript("Ready hoon Sir — 'Hey Max' bolein ya orb tap karein...")
                }
            }
            ZoyaState.LISTENING -> {
                if (prevState != ZoyaState.SPEAKING) {
                    updateTranscript("Ji Sir, main sun raha hoon...")
                }
            }
            ZoyaState.THINKING -> updateTranscript("Ji Sir, abhi kar raha hoon...")
            ZoyaState.SPEAKING -> {
                // Keep the live transcript updated from incoming outputTranscription / text
            }
        }
        appContext?.let { ZoyaQuickSettingsTileService.requestTileSync(it) }
    }

    fun updateServiceStatus(running: Boolean) {
        _isServiceRunning.value = running
        if (!running) {
            _wakeWordEngineState.value = WakeWordEngineState.INACTIVE
            _wakeWordDownloadProgress.value = 0
            updateState(ZoyaState.OFFLINE)
        } else if (_state.value == ZoyaState.OFFLINE) {
            updateState(ZoyaState.IDLE)
        }
        appContext?.let { ZoyaQuickSettingsTileService.requestTileSync(it) }
    }

    fun updateWakeWordEngineState(engineState: WakeWordEngineState, progress: Int = _wakeWordDownloadProgress.value) {
        _wakeWordEngineState.value = engineState
        _wakeWordDownloadProgress.value = progress.coerceIn(0, 100)
    }

    fun retryWakeWordModelDownload() {
        backgroundService?.retryWakeWordModelSetup()
    }

    fun updateTranscript(text: String) {
        _lastTranscript.value = HinglishTransliterator.toHinglish(text)
    }

    fun updateUserTranscript(text: String) {
        _userTranscript.value = HinglishTransliterator.toHinglish(text)
    }

    fun updateMicLevelFromPcm(samples: ShortArray, readSize: Int) {
        if (readSize <= 0 || _state.value != ZoyaState.LISTENING) {
            if (_micLevel.value != 0f) {
                _micLevel.value = 0f
            }
            return
        }
        var sumSquares = 0.0
        for (i in 0 until readSize) {
            val s = samples[i].toDouble()
            sumSquares += s * s
        }
        val rms = kotlin.math.sqrt(sumSquares / readSize).toFloat()
        // Map perceptual dB range (~37 dB quiet room to ~77 dB loud speech) onto 0f..1f
        val db = 20f * kotlin.math.log10(rms.coerceAtLeast(1f))
        val normalized = ((db - 37f) / 40f).coerceIn(0f, 1f)
        updateMicLevel(normalized)
    }

    fun updateMicLevel(normalizedLevel: Float) {
        if (_state.value != ZoyaState.LISTENING) {
            _micLevel.value = 0f
            return
        }
        val clamped = normalizedLevel.coerceIn(0f, 1f)
        val prev = _micLevel.value
        val smoothed = if (clamped > prev) {
            prev * 0.25f + clamped * 0.75f
        } else {
            prev * 0.65f + clamped * 0.35f
        }
        _micLevel.value = if (smoothed < 0.01f) 0f else smoothed
    }

    @Volatile
    private var isAppInForeground = false

    fun onAppForegrounded() {
        isAppInForeground = true
        backgroundService?.onAppForegroundStateChanged(true)
    }

    fun onAppBackgrounded() {
        isAppInForeground = false
        backgroundService?.onAppForegroundStateChanged(false)
    }

    fun isAppInForeground(): Boolean = isAppInForeground

    // Trigger starting a Live session manually from UI (bypassing wake word)
    fun triggerManualWake() {
        val svc = backgroundService
        if (svc != null) {
            svc.startLiveSession()
        } else {
            appContext?.let { ctx ->
                val intent = android.content.Intent(ctx, BackgroundAudioService::class.java).apply {
                    action = BackgroundAudioService.ACTION_START_AND_LISTEN
                }
                try {
                    androidx.core.content.ContextCompat.startForegroundService(ctx, intent)
                } catch (_: Exception) {
                }
            }
        }
    }

    // Trigger stopping the active Live session (going back to idle background wake word mode)
    fun stopActiveSession() {
        backgroundService?.stopLiveSession()
    }
}
