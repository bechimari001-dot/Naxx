package com.example

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.example.automation.AutomationEngine
import com.example.data.UserPrefsStore
import com.example.wakeword.HeyZoyaWakeWordEngine
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.sqrt

class BackgroundAudioService : Service() {

    private val tag = "BackgroundAudioService"
    private val channelId = "zoya_foreground_channel"
    private val notificationId = 1337

    @Volatile
    private var isLiveSessionRunning = false
    private var liveSession: LiveSessionManager? = null

    // Wake-word Audio Record & Local Engine
    private var wakeRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var wakeThread: Thread? = null
    private var wakeWordEngine: HeyZoyaWakeWordEngine? = null

    @Volatile
    private var isAppInForeground = false

    private var fallbackTts: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false
    private var pendingTtsMessage: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaSession: MediaSession? = null
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                com.example.automation.BriefingAndNotesManager.maybeTriggerUnlockBriefing(applicationContext)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(tag, "Foreground Service onCreate")
        ZoyaStateManager.backgroundService = this
        ZoyaStateManager.refreshApiKeyStatus(this)
        createNotificationChannel()
        AutomationEngine.start(this)
        com.example.automation.PostCallAndHabitEngine.start(this)
        setupEarbudsMediaSession()
        try {
            registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
        } catch (e: Exception) {
            Log.w(tag, "Failed registering unlock receiver: ${e.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(tag, "Foreground Service onStartCommand action=${intent?.action}")

        val notification = createNotification("Say 'Max' anytime — ready for instant voice actions...")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(notificationId, notification)
            }
        } catch (e: Exception) {
            Log.e(tag, "Unable to enter microphone foreground state from background", e)
            ZoyaStateManager.updateServiceStatus(false)
            postTileActivationFallbackNotification(applicationContext)
            stopSelf()
            return START_NOT_STICKY
        }

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager?.cancel(FALLBACK_NOTIFICATION_ID)

        ZoyaStateManager.updateServiceStatus(true)

        // Sync app foreground state from manager
        isAppInForeground = ZoyaStateManager.isAppInForeground()

        // Start continuous microphone recording loop (runs continuously across backgrounds)
        startContinuousRecording()

        if (intent?.action == ACTION_START_AND_LISTEN && wakeThread != null) {
            startLiveSession()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        Log.d(tag, "Foreground Service onDestroy")
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Exception) {}
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {}
        mediaSession = null
        com.example.automation.PostCallAndHabitEngine.stop()
        AutomationEngine.stop()
        com.example.voice.GeminiNaturalVoicePlayer.stop()
        ZoyaStateManager.backgroundService = null
        ZoyaStateManager.updateServiceStatus(false)
        stopLiveSession()
        stopContinuousRecording()
        wakeWordEngine?.release()
        wakeWordEngine = null
        mainHandler.post {
            try {
                fallbackTts?.stop()
                fallbackTts?.shutdown()
            } catch (e: Exception) {
                Log.e(tag, "Error shutting down fallback TTS", e)
            }
            fallbackTts = null
            isTtsReady = false
        }
        super.onDestroy()
    }

    private fun setupEarbudsMediaSession() {
        try {
            val session = MediaSession(this, "MaxEarbudsSession")
            @Suppress("DEPRECATION")
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY_PAUSE or
                            PlaybackState.ACTION_PLAY or
                            PlaybackState.ACTION_PAUSE
                    )
                    .setState(PlaybackState.STATE_PAUSED, 0L, 1f)
                    .build()
            )
            session.setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    if (!UserPrefsStore.isEarbudsWakeEnabled(applicationContext)) {
                        return super.onMediaButtonEvent(mediaButtonIntent)
                    }
                    val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                    }
                    if (event?.action == KeyEvent.ACTION_DOWN) {
                        when (event.keyCode) {
                            KeyEvent.KEYCODE_HEADSETHOOK,
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                handleEarbudsButtonTrigger()
                                return true
                            }
                        }
                    }
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }

                override fun onPlay() {
                    if (UserPrefsStore.isEarbudsWakeEnabled(applicationContext)) {
                        handleEarbudsButtonTrigger()
                    }
                }
            })
            session.isActive = true
            mediaSession = session
        } catch (e: Exception) {
            Log.w(tag, "MediaSession setup skipped: ${e.message}")
        }
    }

    private fun handleEarbudsButtonTrigger() {
        if (isLiveSessionRunning) {
            stopLiveSession()
        } else {
            startLiveSession()
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    fun onAppForegroundStateChanged(inForeground: Boolean) {
        Log.d(tag, "onAppForegroundStateChanged: inForeground=$inForeground")
        isAppInForeground = inForeground
        // Maintain listening state continuously in background as requested
    }

    fun retryWakeWordModelSetup() {
        wakeWordEngine?.retryModelSetup()
    }

    fun startLiveSession() {
        if (isLiveSessionRunning) return
        Log.d(tag, "Waking up Max Live Session!")
        isLiveSessionRunning = true
        wakeWordEngine?.reset()

        // Update status and notification text
        updateNotificationText("Max is actively listening...")

        // Spawn the live websocket audio-to-audio session using user-entered key or BuildConfig fallback
        val apiKey = ApiKeyStore.getEffectiveApiKey(this)
        if (apiKey.isBlank()) {
            Log.e(tag, "API Key is empty! Please add a Gemini API Key in app settings or AI Studio Secrets.")
            val errorMsg = "Gemini API Key missing hai! Upar 'API Key' button ya neeche 'API KEY' par tap karke key dalein."
            ZoyaStateManager.reportError(errorMsg, ZoyaState.IDLE)
            speakFallbackNotice("Max ko chalane ke liye Gemini API key missing hai. Screen par API Key button par tap karke apni key dalein.")
            updateNotificationForApiKeySetup()
            isLiveSessionRunning = false
            return
        }

        liveSession = LiveSessionManager(this, apiKey) {
            // Callback when Live WebSocket closes
            Log.d(tag, "Live session closed callback received")
            isLiveSessionRunning = false
            liveSession = null
            wakeWordEngine?.reset()
            ZoyaStateManager.updateState(ZoyaState.IDLE)
            
            // Go back to passive wake word mode
            updateNotificationText("Listening for 'Hey Max'...")
        }
        liveSession?.start()
    }

    fun speakAloud(message: String) {
        val cleaned = message.trim()
        if (cleaned.isEmpty()) return
        com.example.voice.GeminiNaturalVoicePlayer.speak(applicationContext, cleaned) { offlineText ->
            speakAndroidOfflineFallback(offlineText)
        }
    }

    private fun speakAndroidOfflineFallback(cleaned: String) {
        mainHandler.post {
            val profile = UserPrefsStore.getVoiceProfile(applicationContext)
            val mood = UserPrefsStore.getVoiceMood(applicationContext)
            if (fallbackTts == null) {
                pendingTtsMessage = cleaned
                fallbackTts = TextToSpeech(applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        isTtsReady = true
                        fallbackTts?.language = Locale("hi", "IN")
                        fallbackTts?.setPitch(profile.ttsPitch)
                        fallbackTts?.setSpeechRate(mood.ttsRate)
                        pendingTtsMessage?.let { queued ->
                            pendingTtsMessage = null
                            fallbackTts?.speak(queued, TextToSpeech.QUEUE_FLUSH, null, "max_speak")
                        }
                    } else {
                        Log.w(tag, "Offline TTS fallback failed: $status")
                    }
                }
            } else if (isTtsReady) {
                fallbackTts?.setPitch(profile.ttsPitch)
                fallbackTts?.setSpeechRate(mood.ttsRate)
                fallbackTts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "max_speak")
            } else {
                pendingTtsMessage = cleaned
            }
        }
    }

    private fun speakFallbackNotice(message: String) {
        speakAloud(message)
    }

    fun stopLiveSession() {
        liveSession?.stop()
    }

    fun stopAllVoiceOutput() {
        com.example.voice.GeminiNaturalVoicePlayer.stop()
        mainHandler.post {
            try { fallbackTts?.stop() } catch (_: Exception) {}
        }
        liveSession?.onLocalUserBargeIn()
    }

    fun sendTextToLiveSession(message: String): Boolean {
        return liveSession?.sendTypedUserMessage(message) == true
    }

    fun sendVideoFrameToLiveSession(jpegBytes: ByteArray) {
        liveSession?.sendScreenFrame(jpegBytes)
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(source: Int, sampleRate: Int, minBufSize: Int): AudioRecord? {
        return try {
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AudioRecord.Builder()
                    .setContext(this)
                    .setAudioSource(source)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBufSize * 2)
                    .build()
            } else {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBufSize * 2
                )
            }
            if (rec.state == AudioRecord.STATE_INITIALIZED) rec else {
                rec.release()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun startContinuousRecording() {
        if (wakeThread != null) return

        // Check runtime permission before starting AudioRecord
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(tag, "RECORD_AUDIO permission is not granted yet!")
            return
        }

        val sampleRate = 16000
        val minBufSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufSize == AudioRecord.ERROR_BAD_VALUE || minBufSize == AudioRecord.ERROR) {
            Log.e(tag, "Invalid AudioRecord sizes for continuous recording")
            return
        }

        try {
            val primarySource = MediaRecorder.AudioSource.VOICE_RECOGNITION
            wakeRecord = createAudioRecord(primarySource, sampleRate, minBufSize)
                ?: createAudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, minBufSize)
        } catch (e: Exception) {
            Log.e(tag, "Failed to initialize AudioRecord: ${e.message}")
            ZoyaStateManager.reportError("Microphone resource busy or permission missing.", ZoyaState.IDLE)
            return
        }
        if (wakeRecord == null) {
            ZoyaStateManager.reportError("Microphone unavailable.", ZoyaState.IDLE)
            return
        }

        wakeRecord?.audioSessionId?.let { sessionId ->
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                    Log.d(tag, "Hardware AcousticEchoCanceler attached (enabled=${echoCanceler?.enabled})")
                }
            } catch (e: Exception) {
                Log.w(tag, "AcousticEchoCanceler unavailable: ${e.message}")
            }
            try {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                    Log.d(tag, "Hardware NoiseSuppressor attached (enabled=${noiseSuppressor?.enabled})")
                }
            } catch (e: Exception) {
                Log.w(tag, "NoiseSuppressor unavailable: ${e.message}")
            }
        }

        ZoyaStateManager.updateState(ZoyaState.IDLE)

        if (wakeWordEngine == null) {
            wakeWordEngine = HeyZoyaWakeWordEngine(applicationContext) { detectedPhrase ->
                Log.d(tag, "Local wake-word detected ($detectedPhrase); checking Voice Lock...")
                if (com.example.voice.OwnerVoiceprintManager.isVoiceLockEnabled(applicationContext)) {
                    val snapshot = snapshotWakeRingBuffer()
                    val result = com.example.voice.OwnerVoiceprintManager.verifySpeaker(
                        applicationContext,
                        snapshot,
                        snapshot.size
                    )
                    if (!result.isMatch) {
                        Log.d(tag, "Wake-word rejected by Voice Lock (score=${result.score})")
                        ZoyaStateManager.updateTranscript("Voice Lock: Dusri awaaz detect hui, ignore kiya gaya (Sirf aapki awaaz active hai)")
                        return@HeyZoyaWakeWordEngine
                    }
                }

                thread(name = "MaxWakeSessionStarter") {
                    startLiveSession()
                    if (isLiveSessionRunning && detectedPhrase.isNotBlank()) {
                        ZoyaStateManager.updateUserTranscript(detectedPhrase)
                    }
                }
            }.also { it.initialize() }
        }
        val engine = wakeWordEngine

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        wakeThread = thread(start = true, name = "MaxMicReader") {
            val shortBuffer = ShortArray(512) // 32ms ultra-low latency frames at 16kHz
            val silenceBuffer = ShortArray(512)
            // 380ms speaker verification window (~6144 samples) during live calls
            val liveCheckBuf = ShortArray(6144)
            var liveCheckPos = 0
            var voicedCount = 0
            var silenceCount = 0
            var bargeInStreak = 0
            var utteranceAuthorized = true
            var utteranceRejected = false

            try {
                // Give OS system server 300ms to register Foreground Service state to prevent AppOps rejection
                Thread.sleep(300)

                wakeRecord?.startRecording()
                Log.d(tag, "Continuous microphone recording started (32ms frames)")
                while (!Thread.currentThread().isInterrupted) {
                    val read = wakeRecord?.read(shortBuffer, 0, shortBuffer.size) ?: 0
                    if (read > 0) {
                        // Forward PCM cleanly if Voice Lock enrollment UI is recording
                        ZoyaStateManager.enrollmentFrameListener?.invoke(shortBuffer, read)

                        appendToWakeRingBuffer(shortBuffer, read)

                        val audioMode = try { audioManager?.mode ?: AudioManager.MODE_NORMAL } catch (_: Exception) { AudioManager.MODE_NORMAL }
                        val inPhoneCall = audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION

                        val session = liveSession
                        if (isLiveSessionRunning && session != null) {
                            if (inPhoneCall && UserPrefsStore.isAutoConversationGuardEnabled(applicationContext)) {
                                // Phone call active -> stay silent and don't interrupt human call conversation
                                session.sendAudioFrame(silenceBuffer, read)
                                continue
                            }

                            val rms = computeChunkRms(shortBuffer, read)
                            val zcr = computeChunkZcr(shortBuffer, read)

                            // Instant hardware Barge-In: If Max is speaking and Sir starts talking, stop Max immediately (<100ms)!
                            if (ZoyaStateManager.state.value == ZoyaState.SPEAKING &&
                                UserPrefsStore.isInstantBargeInEnabled(applicationContext)
                            ) {
                                val bargeThreshold = if (echoCanceler?.enabled == true) 340f else 620f
                                if (rms > bargeThreshold && zcr in 0.018f..0.30f) {
                                    bargeInStreak++
                                    if (bargeInStreak >= 3) {
                                        bargeInStreak = 0
                                        stopAllVoiceOutput()
                                        session.onLocalUserBargeIn()
                                    }
                                } else {
                                    bargeInStreak = 0
                                }
                            } else {
                                bargeInStreak = 0
                            }

                            val voiceLockOn = com.example.voice.OwnerVoiceprintManager.isVoiceLockEnabled(applicationContext)
                            if (voiceLockOn) {
                                val isVoiced = rms > 140f
                                if (isVoiced) {
                                    silenceCount = 0
                                    voicedCount++
                                    val copyLen = read.coerceAtMost(liveCheckBuf.size - liveCheckPos)
                                    if (copyLen > 0) {
                                        System.arraycopy(shortBuffer, 0, liveCheckBuf, liveCheckPos, copyLen)
                                        liveCheckPos += copyLen
                                    }
                                    // Once ~250ms of voiced speech collected, verify against Owner Voiceprint
                                    if (voicedCount == 8 && liveCheckPos >= 2400) {
                                        val res = com.example.voice.OwnerVoiceprintManager.verifySpeaker(
                                            applicationContext,
                                            liveCheckBuf,
                                            liveCheckPos
                                        )
                                        utteranceAuthorized = res.isMatch
                                        utteranceRejected = !res.isMatch
                                        if (utteranceRejected) {
                                            ZoyaStateManager.updateUserTranscript("[Dusre bande ki baat — Max silent hai]")
                                        }
                                    }
                                } else {
                                    silenceCount++
                                    if (silenceCount > 20) { // ~640ms silence resets utterance state
                                        voicedCount = 0
                                        liveCheckPos = 0
                                        utteranceAuthorized = true
                                        utteranceRejected = false
                                    }
                                }
                            } else {
                                utteranceAuthorized = true
                                utteranceRejected = false
                            }

                            if (utteranceRejected) {
                                ZoyaStateManager.updateMicLevel(0f)
                                session.sendAudioFrame(silenceBuffer, read)
                            } else {
                                ZoyaStateManager.updateMicLevelFromPcm(shortBuffer, read)
                                session.sendAudioFrame(shortBuffer, read)
                            }
                        } else {
                            voicedCount = 0
                            silenceCount = 0
                            bargeInStreak = 0
                            liveCheckPos = 0
                            utteranceAuthorized = true
                            utteranceRejected = false
                            if (!inPhoneCall) {
                                engine?.addFrame(shortBuffer, read)
                            }
                        }
                    } else if (read < 0) {
                        // Error or resources busy, delay to prevent tight spin
                        Thread.sleep(150)
                    }
                }
            } catch (e: InterruptedException) {
                // Graceful thread exit
            } catch (e: Exception) {
                Log.e(tag, "Error in continuous recording loop", e)
            } finally {
                releaseAudioEffects()
                try {
                    wakeRecord?.stop()
                    wakeRecord?.release()
                } catch (e: Exception) {}
                wakeRecord = null
            }
        }
    }

    // Rolling 1.5-second ring buffer (24,000 samples @ 16kHz) for wake-word Voice Lock verification
    private val wakeRingLock = Any()
    private val wakeRingBuffer = ShortArray(24000)
    private var wakeRingWritePos = 0

    private fun appendToWakeRingBuffer(samples: ShortArray, count: Int) {
        synchronized(wakeRingLock) {
            for (i in 0 until count) {
                wakeRingBuffer[wakeRingWritePos] = samples[i]
                wakeRingWritePos = (wakeRingWritePos + 1) % wakeRingBuffer.size
            }
        }
    }

    private fun snapshotWakeRingBuffer(): ShortArray {
        synchronized(wakeRingLock) {
            val out = ShortArray(wakeRingBuffer.size)
            val tailLen = wakeRingBuffer.size - wakeRingWritePos
            System.arraycopy(wakeRingBuffer, wakeRingWritePos, out, 0, tailLen)
            System.arraycopy(wakeRingBuffer, 0, out, tailLen, wakeRingWritePos)
            return out
        }
    }

    private fun computeChunkRms(samples: ShortArray, count: Int): Float {
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        return kotlin.math.sqrt(sumSq / count.coerceAtLeast(1)).toFloat()
    }

    private fun computeChunkZcr(samples: ShortArray, count: Int): Float {
        if (count <= 1) return 0f
        var crossings = 0
        var prev = samples[0].toInt()
        for (i in 1 until count) {
            val cur = samples[i].toInt()
            if ((cur >= 0 && prev < 0) || (cur < 0 && prev >= 0)) crossings++
            prev = cur
        }
        return crossings.toFloat() / count.toFloat()
    }

    private fun releaseAudioEffects() {
        try {
            echoCanceler?.release()
        } catch (_: Exception) {}
        echoCanceler = null
        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {}
        noiseSuppressor = null
    }

    private fun stopContinuousRecording() {
        val t = wakeThread
        wakeThread = null
        t?.interrupt()
        try {
            t?.join(800)
        } catch (e: Exception) {
            Log.e(tag, "Error joining wakeThread", e)
        }
        releaseAudioEffects()
        try {
            wakeRecord?.stop()
            wakeRecord?.release()
        } catch (e: Exception) {}
        wakeRecord = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Max Voice Assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Max background voice assistant running continuously"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(contentText: String): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Max Voice Assistant")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now) // Default speaking voice mic icon
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotificationText(newText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId, createNotification(newText))
    }

    private fun updateNotificationForApiKeySetup() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openKeyIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_API_KEY_DIALOG, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            99,
            openKeyIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Max: Gemini API Key Missing")
            .setContentText("Tap karke Gemini API Key enter karein")
            .setSmallIcon(R.drawable.ic_zoya_tile)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
        manager.notify(notificationId, notification)
    }

    companion object {
        const val ACTION_START_FROM_TILE = "com.example.action.START_FROM_TILE"
        const val ACTION_START_AND_LISTEN = "com.example.action.START_AND_LISTEN"
        private const val TILE_FALLBACK_CHANNEL_ID = "zoya_tile_fallback_channel"
        private const val FALLBACK_NOTIFICATION_ID = 1338

        fun postTileActivationFallbackNotification(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    TILE_FALLBACK_CHANNEL_ID,
                    "Max Quick Activation",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "One-tap notification to activate Max microphone when Android restricts background mic start"
                }
                manager.createNotificationChannel(channel)
            }

            val startServiceIntent = Intent(context, BackgroundAudioService::class.java).apply {
                action = ACTION_START_FROM_TILE
            }
            val pendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    context,
                    FALLBACK_NOTIFICATION_ID,
                    startServiceIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            } else {
                PendingIntent.getService(
                    context,
                    FALLBACK_NOTIFICATION_ID,
                    startServiceIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            }

            val notification = NotificationCompat.Builder(context, TILE_FALLBACK_CHANNEL_ID)
                .setContentTitle("Tap to activate Max Mic")
                .setContentText("Android requires a notification tap to enable background microphone listening.")
                .setSmallIcon(R.drawable.ic_zoya_tile)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            manager.notify(FALLBACK_NOTIFICATION_ID, notification)
        }
    }
}
