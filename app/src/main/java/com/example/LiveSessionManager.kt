package com.example

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import com.example.screen.ScreenShareManager
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class LiveSessionManager(
    private val context: Context,
    private val apiKey: String,
    private val onSessionClosed: () -> Unit
) {
    private val tag = "LiveSessionManager"
    private var webSocket: WebSocket? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val toolExecutor: ExecutorService = Executors.newCachedThreadPool()

    @Volatile
    private var isSessionActive = false

    @Volatile
    private var isSetupComplete = false

    private val stopLock = Any()
    private val closedCallbackDispatched = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val handshakeTimeoutRunnable = Runnable {
        if (isSessionActive && !isSetupComplete) {
            Log.e(tag, "Gemini Live setupComplete handshake timed out")
            ZoyaStateManager.reportError(
                "Sir, server se response nahi aaya (timeout). Internet ya API key check karein.",
                ZoyaState.IDLE
            )
            stop()
        }
    }

    // Low-latency Audio Playback (SPEECH output)
    private var audioTrack: AudioTrack? = null
    private var playbackThread: Thread? = null
    private val outputSampleRate = 24000
    private val audioQueue = LinkedBlockingQueue<ByteArray>()

    @Volatile
    private var isTurnComplete = true
    @Volatile
    private var isUserTurnActive = false
    @Volatile
    private var hasSpokenOrRespondedInTurn = false
    private var currentTurnTranscript = ""
    private var currentUserTurnTranscript = ""
    private var loggedUserTurnText = ""
    private var loggedAssistantTurnText = ""
    private val autoQuietRunnable = Runnable {
        if (isSessionActive && isTurnComplete && audioQueue.isEmpty() && hasSpokenOrRespondedInTurn &&
            UserPrefsStore.isSingleTurnAutoQuietEnabled(context)
        ) {
            Log.d(tag, "Direct answer complete -> auto-quiet standby")
            stop()
        }
    }

    private fun cancelAutoQuiet() {
        mainHandler.removeCallbacks(autoQuietRunnable)
    }

    private fun scheduleAutoQuietIfReady() {
        if (isSessionActive && isTurnComplete && audioQueue.isEmpty() && hasSpokenOrRespondedInTurn &&
            UserPrefsStore.isSingleTurnAutoQuietEnabled(context)
        ) {
            mainHandler.removeCallbacks(autoQuietRunnable)
            mainHandler.postDelayed(autoQuietRunnable, 650L)
        }
    }

    fun start() {
        if (isSessionActive) return
        isSessionActive = true
        isSetupComplete = false
        closedCallbackDispatched.set(false)
        cancelAutoQuiet()
        hasSpokenOrRespondedInTurn = false
        currentTurnTranscript = ""
        currentUserTurnTranscript = ""
        loggedUserTurnText = ""
        loggedAssistantTurnText = ""
        isTurnComplete = true
        isUserTurnActive = false

        ZoyaStateManager.updateUserTranscript("")
        ZoyaStateManager.updateState(ZoyaState.THINKING)
        ZoyaStateManager.updateTranscript("Ji Sir, connect ho raha hoon...")

        ScreenShareManager.onFrameCaptured = { jpegBytes ->
            sendScreenFrame(jpegBytes)
        }

        mainHandler.removeCallbacks(handshakeTimeoutRunnable)
        mainHandler.postDelayed(handshakeTimeoutRunnable, 10_000L)

        val url =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(url).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(tag, "WebSocket connected; sending setup frame")
                sendSetupFrame(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingMessage(webSocket, text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleIncomingMessage(webSocket, bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(tag, "WebSocket closing: code=$code reason=$reason")
                if (code != 1000 && isSessionActive) {
                    val detail = reason.ifBlank { "Server closed connection ($code)" }
                    ZoyaStateManager.reportError("Max disconnected: $detail", ZoyaState.IDLE)
                }
                stop()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(tag, "WebSocket closed: code=$code reason=$reason")
                if (code != 1000 && isSessionActive) {
                    val detail = reason.ifBlank { "Connection closed ($code)" }
                    ZoyaStateManager.reportError("Max disconnected: $detail", ZoyaState.IDLE)
                }
                stop()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val httpInfo = response?.let { "HTTP ${it.code} ${it.message}".trim() }
                val detail = listOfNotNull(httpInfo, t.message).joinToString(" - ").ifBlank { "Network error" }
                Log.e(tag, "WebSocket failure: $detail", t)
                if (isSessionActive) {
                    ZoyaStateManager.reportError("Connection failed: $detail", ZoyaState.IDLE)
                }
                stop()
            }
        })
    }

    fun stop() {
        synchronized(stopLock) {
            if (!isSessionActive && closedCallbackDispatched.get()) return
            Log.d(tag, "Stopping Max live session")
            isSessionActive = false
            isSetupComplete = false
            hasSpokenOrRespondedInTurn = false
            cancelAutoQuiet()
            mainHandler.removeCallbacks(handshakeTimeoutRunnable)
            ScreenShareManager.onFrameCaptured = null

            flushPendingChatTranscripts()

            try {
                webSocket?.close(1000, "User stopped session")
            } catch (e: Exception) {
                Log.e(tag, "Error closing websocket", e)
            }
            webSocket = null

            try {
                audioTrack?.stop()
                audioTrack?.release()
            } catch (e: Exception) {
                Log.e(tag, "Error releasing audioTrack", e)
            }
            audioTrack = null
            playbackThread?.interrupt()
            playbackThread = null
            audioQueue.clear()
            toolExecutor.shutdownNow()
        }

        if (closedCallbackDispatched.compareAndSet(false, true)) {
            onSessionClosed()
        }
    }

    fun sendTypedUserMessage(message: String): Boolean {
        if (!isSessionActive || !isSetupComplete) return false
        val cleaned = message.trim()
        if (cleaned.isEmpty()) return false
        return try {
            val obj = JSONObject().apply {
                put("clientContent", JSONObject().apply {
                    put("turns", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply { put("text", cleaned) })
                            })
                        })
                    })
                    put("turnComplete", true)
                })
            }
            ZoyaStateManager.updateUserTranscript(cleaned)
            MaxRepository.logChatAsync(context, "user", cleaned)
            webSocket?.send(obj.toString()) == true
        } catch (e: Exception) {
            Log.e(tag, "Error sending typed user message over Live WS", e)
            false
        }
    }

    fun sendScreenFrame(jpegBytes: ByteArray) {
        if (!isSessionActive || !isSetupComplete || jpegBytes.isEmpty()) return
        try {
            val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            val obj = JSONObject().apply {
                put("realtimeInput", JSONObject().apply {
                    put("video", JSONObject().apply {
                        put("mimeType", "image/jpeg")
                        put("data", base64)
                    })
                })
            }
            webSocket?.send(obj.toString())
        } catch (e: Exception) {
            Log.w(tag, "Failed sending screen frame: ${e.message}")
        }
    }

    private fun playReadyChime() {
        toolExecutor.execute {
            try {
                val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 65)
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 75)
                Thread.sleep(100)
                tone.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildSystemInstruction(): String {
        val language = UserPrefsStore.getLanguage(context)
        val voiceMood = UserPrefsStore.getVoiceMood(context)
        val convoGuard = UserPrefsStore.isAutoConversationGuardEnabled(context)
        val memories = runBlocking { MaxRepository.getMemoriesSnapshot(context) }
        val memoryContext = if (memories.isEmpty()) {
            "None saved yet."
        } else {
            memories.take(10).joinToString("; ") { "[${it.category}] ${it.content}" }
        }

        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val timeGreeting = when (hour) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
        val screenNote = try {
            com.example.accessibility.MaxAccessibilityService.instance?.describeVisibleScreen()?.let {
                " Current visible phone screen context: $it."
            }.orEmpty()
        } catch (_: Exception) { "" }

        val guardInstruction = if (convoGuard) {
            "MANDATORY RULE #5 (AUTO CONVERSATION GUARD): User does NOT need to repeat 'Max' on follow-up commands—handle all direct commands naturally. HOWEVER, if you detect the user is casually talking to ANOTHER human nearby or on a phone call (speech clearly NOT meant for Max), call pauseForHumanConversation IMMEDIATELY and stay completely silent without interrupting! "
        } else {
            ""
        }

        return "You are Max, an ultra-fast (0.5-second instant action speed), loyal Jarvis-class male AI assistant controlling the user's Android phone. " +
            "Voice Mood & Tone: ${voiceMood.promptHint} " +
            "Current Indian Standard Time (IST) Greeting Rule: Start your first response or greeting with '$timeGreeting, Sir!' based on the exact time of day in India. " +
            "MANDATORY RULE #1 (ADDRESSING): ALWAYS address the user respectfully as 'Sir' in every single reply (e.g., 'Ji Sir', 'Done Sir', 'Ho gaya Sir'). NEVER call him Boss, buddy, or anything else—always 'Sir'. " +
            "MANDATORY RULE #2 (0.5s ULTRA-FAST & ZERO QUESTIONS): NEVER ask confirmation questions like 'Kya main kar doon?' or 'Should I proceed?'. Execute the matching tool IMMEDIATELY on the very first turn and confirm in under 10 concise words! " +
            "MANDATORY RULE #3 (LANGUAGE & ACCURACY): ${language.instructionHint} Understand Indian Hindi, Hinglish, Bangla, and English phonetic speech naturally even with background noise or accent variations. " +
            "MANDATORY RULE #4 (FULL TOOL EXECUTION): You HAVE real working Android tools for: Calls (searchAndCallContact, answerCallAndSpeaker, rejectIncomingCall ONLY when user clearly says reject/cut), YouTube/Spotify playback & controls (playMusicOrVideo, controlMediaPlayback for play/pause/next/prev/like/dislike/subscribe/skip_ad), WhatsApp/SMS/Email, WhatsApp & Message Auto-Reply Automation + Custom Introduction (configureWhatsAppAutoReply), Power Macros & App Tap Recorder (runPowerOrAppMacro, startAppTapRecorder), Smart UPI & Receipt Expense Brain (queryOrAddExpense), Task Status & Recall 'pichli bar kya kaha tha / kya complete aur kya baki' (manageTaskTracker), Multi-Device Cloud Brain Ping (sendCrossDeviceCloudPing), Google Maps & Parking (navigateToLocation, getCurrentLocationOrParking), Flashlight (controlFlashlight), Volume/Silent/Vibrate (controlVolume), Brightness (controlBrightness), Wi-Fi/Bluetooth/Mobile Data/DND (controlConnectivity), Alarm/Timer (setAlarm, setTimer), Camera/Photo (takePhoto), Live Camera Vision (openLiveCameraVision), Smart Routines & Triggers (createAutomationRoutine), Safe File Vault (manageSafeVault), Screenshot/Lock Screen/Quick Settings/Swipe Directions up/down/left/right (automateScreenUi), Battery (getBatteryStatus), Clipboard (manageClipboard), Play Store Install/Uninstall (appStoreOrUninstall), Wikipedia/Web Summary (fetchWikipediaOrWebSummary), Mini Website Builder (createMiniWebsite), Notifications & Missed Calls (readOrClearNotifications - NEVER speak OTP/password unless allowOtp=true), Emergency SOS (triggerEmergencySos), Silent Conversation Pause (pauseForHumanConversation), and Recall Memory (saveMemory, recallMemories). " +
            guardInstruction +
            "User Recall Core Memories: $memoryContext.$screenNote " +
            "Save any new user preferences or favorite songs immediately with saveMemory."
    }

    private fun sendSetupFrame(ws: WebSocket) {
        val voiceName = UserPrefsStore.getVoiceProfile(context).apiVoiceName
        val setupObj = JSONObject().apply {
            put("setup", JSONObject().apply {
                put("model", "models/gemini-2.5-flash-native-audio-preview-12-2025")
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().apply {
                        put("AUDIO")
                    })
                    put("speechConfig", JSONObject().apply {
                        put("voiceConfig", JSONObject().apply {
                            put("prebuiltVoiceConfig", JSONObject().apply {
                                put("voiceName", voiceName)
                            })
                        })
                    })
                })
                // 0.5-second ultra-fast server-side VAD endpointing
                put("realtimeInputConfig", JSONObject().apply {
                    put("automaticActivityDetection", JSONObject().apply {
                        put("disabled", false)
                        put("prefixPaddingMs", 80)
                        put("silenceDurationMs", 220)
                        put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                        put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
                    })
                })
                put("outputAudioTranscription", JSONObject())
                put("inputAudioTranscription", JSONObject())
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", buildSystemInstruction()) })
                    })
                })
                put("tools", JSONArray().apply {
                    put(JSONObject().apply {
                        put("functionDeclarations", buildToolDeclarations())
                    })
                })
            })
        }

        val sent = ws.send(setupObj.toString())
        Log.d(tag, "Setup frame sent: $sent")
    }

    private fun flushPendingChatTranscripts() {
        val u = HinglishTransliterator.toHinglish(currentUserTurnTranscript).trim()
        if (u.isNotEmpty() && u != loggedUserTurnText) {
            loggedUserTurnText = u
            MaxRepository.logChatAsync(context, "user", u)
        }
        val a = HinglishTransliterator.toHinglish(currentTurnTranscript).trim()
        if (a.isNotEmpty() && a != loggedAssistantTurnText) {
            loggedAssistantTurnText = a
            MaxRepository.logChatAsync(context, "assistant", a)
        }
    }

    private fun handleIncomingMessage(ws: WebSocket, text: String) {
        try {
            val responseJson = JSONObject(text)

            // 0. Server error frames
            if (responseJson.has("error")) {
                val errObj = responseJson.optJSONObject("error")
                val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: responseJson.optString("error", "Live API returned an error")
                Log.e(tag, "Gemini Live API error: $errMsg")
                ZoyaStateManager.reportError("Max error: $errMsg", ZoyaState.IDLE)
                stop()
                return
            }

            // 1. SetupComplete handshake -> Start listening IMMEDIATELY with zero blocking greeting delay!
            if (responseJson.has("setupComplete")) {
                Log.d(tag, "setupComplete received; mic ready immediately!")
                mainHandler.removeCallbacks(handshakeTimeoutRunnable)
                isSetupComplete = true
                startAudioPlayback()
                ZoyaStateManager.updateState(ZoyaState.LISTENING)
                ZoyaStateManager.updateTranscript("Ji Sir, boliye kya hukum hai...")
                playReadyChime()
                ScreenShareManager.latestJpegBytes?.let { sendScreenFrame(it) }
                return
            }

            // 2. Tool call cancellation
            if (responseJson.has("toolCallCancellation")) {
                Log.d(tag, "Tool call cancelled by server")
                if (ZoyaStateManager.state.value == ZoyaState.THINKING) {
                    ZoyaStateManager.updateState(ZoyaState.LISTENING)
                }
                return
            }

            // 3. Function tool calls -> Dispatch asynchronously so WebSocket thread never stalls!
            if (responseJson.has("toolCall")) {
                cancelAutoQuiet()
                isUserTurnActive = false
                ZoyaStateManager.updateState(ZoyaState.THINKING)
                val toolCall = responseJson.getJSONObject("toolCall")
                if (toolCall.has("functionCalls")) {
                    val functionCalls = toolCall.getJSONArray("functionCalls")
                    for (i in 0 until functionCalls.length()) {
                        val call = functionCalls.getJSONObject(i)
                        val name = call.getString("name")
                        val id = call.getString("id")
                        val args = call.optJSONObject("args") ?: JSONObject()

                        Log.d(tag, "Executing tool async: $name, ID: $id, args: $args")
                        toolExecutor.execute {
                            val resultMessage = executeToolByName(context, name, args)
                            if (isSessionActive) {
                                sendToolResponse(id, name, resultMessage)
                            }
                        }
                    }
                }
                return
            }

            // 4. Audio output, transcriptions, and turn completion
            if (responseJson.has("serverContent")) {
                val serverContent = responseJson.getJSONObject("serverContent")

                if (serverContent.optBoolean("interrupted", false)) {
                    Log.d(tag, "User interrupted Max! Flushing playback buffers.")
                    cancelAutoQuiet()
                    hasSpokenOrRespondedInTurn = false
                    isUserTurnActive = false
                    stopPlaybackImmediately()
                    return
                }

                serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { userText ->
                    if (userText.isNotEmpty()) {
                        cancelAutoQuiet()
                        hasSpokenOrRespondedInTurn = false
                        if (!isUserTurnActive) {
                            currentUserTurnTranscript = ""
                            isUserTurnActive = true
                        }
                        currentUserTurnTranscript += userText
                        val cleanedUser = HinglishTransliterator.toHinglish(currentUserTurnTranscript).trim()
                        if (cleanedUser.isNotEmpty()) {
                            ZoyaStateManager.updateUserTranscript(cleanedUser)
                        }
                    }
                }

                serverContent.optJSONObject("outputTranscription")?.optString("text")?.let { outText ->
                    if (outText.isNotEmpty()) {
                        cancelAutoQuiet()
                        hasSpokenOrRespondedInTurn = true
                        if (isUserTurnActive) {
                            flushPendingChatTranscripts()
                            isUserTurnActive = false
                        }
                        if (isTurnComplete) {
                            currentTurnTranscript = ""
                            isTurnComplete = false
                        }
                        currentTurnTranscript += outText
                        val cleaned = HinglishTransliterator.toHinglish(currentTurnTranscript).trim()
                        if (cleaned.isNotEmpty()) {
                            ZoyaStateManager.updateTranscript(cleaned)
                        }
                    }
                }

                if (serverContent.has("modelTurn")) {
                    cancelAutoQuiet()
                    if (isUserTurnActive) {
                        flushPendingChatTranscripts()
                        isUserTurnActive = false
                    }
                    if (isTurnComplete) {
                        currentTurnTranscript = ""
                        isTurnComplete = false
                    }
                    val modelTurn = serverContent.getJSONObject("modelTurn")
                    if (modelTurn.has("parts")) {
                        val parts = modelTurn.getJSONArray("parts")
                        for (i in 0 until parts.length()) {
                            val part = parts.getJSONObject(i)
                            if (part.optBoolean("thought", false)) continue

                            if (part.has("text")) {
                                val transcriptChunk = part.getString("text")
                                if (transcriptChunk.isNotEmpty()) {
                                    hasSpokenOrRespondedInTurn = true
                                }
                                currentTurnTranscript += transcriptChunk
                                val cleaned = HinglishTransliterator.toHinglish(currentTurnTranscript).trim()
                                if (cleaned.isNotEmpty()) {
                                    ZoyaStateManager.updateTranscript(cleaned)
                                }
                            }

                            if (part.has("inlineData")) {
                                val inlineData = part.getJSONObject("inlineData")
                                val base64Data = inlineData.optString("data", "")
                                if (base64Data.isNotEmpty()) {
                                    val audioBytes = Base64.decode(base64Data, Base64.DEFAULT)
                                    hasSpokenOrRespondedInTurn = true
                                    isTurnComplete = false
                                    audioQueue.offer(audioBytes)
                                    ZoyaStateManager.updateState(ZoyaState.SPEAKING)
                                }
                            }
                        }
                    }
                }

                if (serverContent.optBoolean("turnComplete", false)) {
                    isTurnComplete = true
                    isUserTurnActive = false
                    flushPendingChatTranscripts()
                    if (audioQueue.isEmpty() && ZoyaStateManager.state.value == ZoyaState.THINKING) {
                        ZoyaStateManager.updateState(ZoyaState.LISTENING)
                    }
                    scheduleAutoQuietIfReady()
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Error parsing incoming WebSocket frame", e)
        }
    }

    private fun sendToolResponse(id: String, name: String, result: String) {
        try {
            val responseObj = JSONObject().apply {
                put("toolResponse", JSONObject().apply {
                    put("functionResponses", JSONArray().apply {
                        put(JSONObject().apply {
                            put("id", id)
                            put("name", name)
                            put("response", JSONObject().apply {
                                put("result", result)
                            })
                        })
                    })
                })
            }
            webSocket?.send(responseObj.toString())
            Log.d(tag, "Tool response returned for $name ($id): $result")
        } catch (e: Exception) {
            Log.e(tag, "Error sending tool response", e)
        }
    }

    fun onLocalUserBargeIn() {
        if (!isSessionActive) return
        Log.d(tag, "Local hardware barge-in detected! Cutting off Max speech immediately.")
        cancelAutoQuiet()
        hasSpokenOrRespondedInTurn = false
        isUserTurnActive = false
        stopPlaybackImmediately()
    }

    private fun stopPlaybackImmediately() {
        audioQueue.clear()
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        } catch (e: Exception) {
            Log.e(tag, "Error flushing AudioTrack", e)
        }
        isTurnComplete = true
        ZoyaStateManager.updateState(ZoyaState.LISTENING)
    }

    fun sendAudioFrame(shortBuffer: ShortArray, readSize: Int) {
        if (!isSessionActive || !isSetupComplete || readSize <= 0) return
        val currentState = ZoyaStateManager.state.value
        if (currentState == ZoyaState.LISTENING ||
            currentState == ZoyaState.SPEAKING ||
            currentState == ZoyaState.THINKING
        ) {
            val pcmBytes = ByteArray(readSize * 2)
            ByteBuffer.wrap(pcmBytes)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .put(shortBuffer, 0, readSize)

            val base64Data = Base64.encodeToString(pcmBytes, Base64.NO_WRAP)
            val audioInputObj = JSONObject().apply {
                put("realtimeInput", JSONObject().apply {
                    put("audio", JSONObject().apply {
                        put("mimeType", "audio/pcm;rate=16000")
                        put("data", base64Data)
                    })
                })
            }
            try {
                webSocket?.send(audioInputObj.toString())
            } catch (e: Exception) {
                Log.e(tag, "Failed to send audio chunk", e)
            }
        }
    }

    private fun startAudioPlayback() {
        if (audioTrack != null) return

        val rawMinBufSize = AudioTrack.getMinBufferSize(
            outputSampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = if (rawMinBufSize > 0) rawMinBufSize else 4096

        try {
            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(outputSampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.play()
            Log.d(tag, "Low-latency AudioTrack initialized (buf=$bufferSize)")
        } catch (e: Exception) {
            Log.e(tag, "Failed to initialize AudioTrack for playback", e)
            return
        }

        playbackThread = thread(start = true, name = "MaxSpeakerStreamer") {
            try {
                while (isSessionActive && !Thread.currentThread().isInterrupted) {
                    val audioBytes = audioQueue.poll(35, TimeUnit.MILLISECONDS)
                    if (audioBytes != null) {
                        val track = audioTrack
                        if (track != null) {
                            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                                track.play()
                            }
                            track.write(audioBytes, 0, audioBytes.size)
                        }
                    } else if (isTurnComplete) {
                        val currentState = ZoyaStateManager.state.value
                        if (currentState == ZoyaState.SPEAKING || (currentState == ZoyaState.THINKING && isSetupComplete)) {
                            ZoyaStateManager.updateState(ZoyaState.LISTENING)
                            scheduleAutoQuietIfReady()
                        }
                    }
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                Log.e(tag, "Playback streaming loop error", e)
            }
        }
    }

    companion object {
        fun buildToolDeclarations(): JSONArray = JSONArray().apply {
            put(toolDecl(
                name = "navigateToLocation",
                description = "Open Google Maps and start turn-by-turn navigation directly to any destination.",
                props = mapOf(
                    "destination" to ("STRING" to "Destination name or address (e.g., 'Patna', 'India Gate Delhi')"),
                    "travelMode" to ("STRING" to "Travel mode: 'driving', 'walking', 'two_wheeler', or 'bicycling'")
                ),
                required = listOf("destination")
            ))
            put(toolDecl(
                name = "playMusicOrVideo",
                description = "Immediately find and auto-play a song or video directly in YouTube or Spotify.",
                props = mapOf(
                    "query" to ("STRING" to "Song title, video topic, artist, or 'favorite song'"),
                    "appName" to ("STRING" to "Preferred player: 'youtube' or 'spotify'")
                ),
                required = listOf("query")
            ))
            put(toolDecl(
                name = "openApp",
                description = "Launch any installed Android app by name or package (e.g., 'YouTube', 'Instagram', 'WhatsApp', 'Settings', 'Swiggy', 'Maps').",
                props = mapOf(
                    "packageName" to ("STRING" to "App name or Android package name")
                ),
                required = listOf("packageName")
            ))
            put(toolDecl(
                name = "searchWebOrOrder",
                description = "Search the web or open food delivery (Swiggy/Zomato) or live info pages like ISS space station tracker.",
                props = mapOf(
                    "query" to ("STRING" to "Search query or item (e.g., 'chicken biryani', 'ISS live tracker')"),
                    "platform" to ("STRING" to "Platform: 'google', 'swiggy', or 'zomato'")
                ),
                required = listOf("query")
            ))
            put(toolDecl(
                name = "searchAndCallContact",
                description = "Look up a contact by name or phone number and immediately place an active phone call.",
                props = mapOf(
                    "contactName" to ("STRING" to "Contact name or raw phone number")
                ),
                required = listOf("contactName")
            ))
            put(toolDecl(
                name = "answerCallAndSpeaker",
                description = "Answer an incoming phone call and route audio to speakerphone (e.g., when user says 'phone utha kar speaker par daal do').",
                props = emptyMap(),
                required = emptyList()
            ))
            put(toolDecl(
                name = "sendWhatsAppMessage",
                description = "Send a WhatsApp message to a contact or phone number (auto-taps Send when Accessibility is enabled).",
                props = mapOf(
                    "contactName" to ("STRING" to "Contact name or raw phone number"),
                    "message" to ("STRING" to "Message text to send")
                ),
                required = listOf("contactName", "message")
            ))
            put(toolDecl(
                name = "sendSmsMessage",
                description = "Send a standard SMS text message to a contact or phone number (auto-taps Send when Accessibility is enabled).",
                props = mapOf(
                    "contactName" to ("STRING" to "Contact name or raw phone number"),
                    "message" to ("STRING" to "Text message content to send")
                ),
                required = listOf("contactName", "message")
            ))
            put(toolDecl(
                name = "sendGmail",
                description = "Open the email composer to send an email.",
                props = mapOf(
                    "recipientEmail" to ("STRING" to "Recipient email address"),
                    "subject" to ("STRING" to "Email subject"),
                    "body" to ("STRING" to "Email body")
                ),
                required = listOf("recipientEmail", "subject", "body")
            ))
            put(toolDecl(
                name = "saveMemory",
                description = "Save an important user preference, favorite song, name, routine, or fact into persistent Recall Core memory.",
                props = mapOf(
                    "fact" to ("STRING" to "The fact or preference to remember"),
                    "category" to ("STRING" to "Category such as 'Music', 'Personal', 'Work', or 'General'")
                ),
                required = listOf("fact")
            ))
            put(toolDecl(
                name = "recallMemories",
                description = "Search or retrieve saved user facts and preferences from Recall Core memory.",
                props = mapOf(
                    "query" to ("STRING" to "Optional keyword filter")
                ),
                required = emptyList()
            ))
            put(toolDecl(
                name = "automateScreenUi",
                description = "Automate screen actions instantly: directional swipes ('swipe_up' for next reel/upar karo, 'swipe_down' for previous reel/niche karo, 'swipe_left', 'swipe_right'), 'screenshot', 'lock_screen', 'quick_settings', 'notifications', 'recents', 'click', 'type', 'back', 'home', or 'read_screen'.",
                props = mapOf(
                    "action" to ("STRING" to "Action: 'swipe_up', 'swipe_down', 'swipe_left', 'swipe_right', 'screenshot', 'lock_screen', 'quick_settings', 'notifications', 'recents', 'click', 'type', 'back', 'home', or 'read_screen'"),
                    "targetText" to ("STRING" to "Visible label or button text to click"),
                    "inputText" to ("STRING" to "Text to type when action is 'type'")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "controlFlashlight",
                description = "Turn phone flashlight/torch ON or OFF immediately.",
                props = mapOf("turnOn" to ("BOOLEAN" to "true to turn ON, false to turn OFF")),
                required = listOf("turnOn")
            ))
            put(toolDecl(
                name = "controlVolume",
                description = "Adjust media/ringer volume: 'up', 'down', 'mute', 'silent', 'vibrate', 'normal', or 'set' with levelPercent.",
                props = mapOf(
                    "action" to ("STRING" to "'up', 'down', 'mute', 'vibrate', 'normal', or 'set'"),
                    "levelPercent" to ("INTEGER" to "0-100 when action is 'set'")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "controlBrightness",
                description = "Adjust screen brightness: 'up', 'down', 'max', 'min', 'auto', or 'set' with levelPercent.",
                props = mapOf(
                    "action" to ("STRING" to "'up', 'down', 'max', 'min', 'auto', or 'set'"),
                    "levelPercent" to ("INTEGER" to "5-100 when action is 'set'")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "controlConnectivity",
                description = "Toggle or open Wi-Fi, Bluetooth, Mobile Data, or Do Not Disturb (DND).",
                props = mapOf(
                    "target" to ("STRING" to "'wifi', 'bluetooth', 'mobile_data', or 'dnd'"),
                    "state" to ("STRING" to "'on', 'off', or 'toggle'")
                ),
                required = listOf("target", "state")
            ))
            put(toolDecl(
                name = "setAlarm",
                description = "Set an alarm directly using 24-hour hour (0-23) and minute (0-59).",
                props = mapOf(
                    "hour" to ("INTEGER" to "Hour in 24-hour format (0-23)"),
                    "minute" to ("INTEGER" to "Minute (0-59)"),
                    "label" to ("STRING" to "Optional alarm label")
                ),
                required = listOf("hour", "minute")
            ))
            put(toolDecl(
                name = "setTimer",
                description = "Start a countdown timer in seconds.",
                props = mapOf(
                    "seconds" to ("INTEGER" to "Duration in seconds"),
                    "label" to ("STRING" to "Optional timer label")
                ),
                required = listOf("seconds")
            ))
            put(toolDecl(
                name = "takePhoto",
                description = "Open camera to take a photo or selfie ('front' or 'back' lens).",
                props = mapOf("lens" to ("STRING" to "'front' or 'back'")),
                required = emptyList()
            ))
            put(toolDecl(
                name = "controlMediaPlayback",
                description = "Control current media or YouTube video: 'play', 'pause', 'next', 'previous', 'like', 'dislike', 'subscribe', or 'skip_ad'.",
                props = mapOf("action" to ("STRING" to "'play', 'pause', 'next', 'previous', 'like', 'dislike', 'subscribe', or 'skip_ad'")),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "getBatteryStatus",
                description = "Check real-time phone battery percentage, charging status, and temperature.",
                props = emptyMap(),
                required = emptyList()
            ))
            put(toolDecl(
                name = "getCurrentLocationOrParking",
                description = "Get current city/area location or open nearby parking finder in Maps.",
                props = mapOf("findParking" to ("BOOLEAN" to "true to find nearby parking, false for current location")),
                required = emptyList()
            ))
            put(toolDecl(
                name = "triggerEmergencySos",
                description = "Send emergency SOS distress message with current location to saved emergency contacts.",
                props = emptyMap(),
                required = emptyList()
            ))
            put(toolDecl(
                name = "manageClipboard",
                description = "Read or copy text to Android clipboard.",
                props = mapOf(
                    "action" to ("STRING" to "'read' or 'copy'"),
                    "text" to ("STRING" to "Text to copy when action is 'copy'")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "appStoreOrUninstall",
                description = "Search/download an app on Play Store or uninstall an installed app.",
                props = mapOf(
                    "action" to ("STRING" to "'download' or 'uninstall'"),
                    "appName" to ("STRING" to "App name")
                ),
                required = listOf("action", "appName")
            ))
            put(toolDecl(
                name = "fetchWikipediaOrWebSummary",
                description = "Fetch a fast summary from Wikipedia or a web page URL.",
                props = mapOf("queryOrUrl" to ("STRING" to "Topic name or full URL")),
                required = listOf("queryOrUrl")
            ))
            put(toolDecl(
                name = "createMiniWebsite",
                description = "Create a minimal, responsive HTML/CSS/JS website saved locally in the app.",
                props = mapOf(
                    "title" to ("STRING" to "Website title"),
                    "htmlContent" to ("STRING" to "Complete responsive HTML/CSS/JS code or page description")
                ),
                required = listOf("title", "htmlContent")
            ))
            put(toolDecl(
                name = "readOrClearNotifications",
                description = "Read latest notifications, missed calls, or clear notifications (keeps OTP/password private unless allowOtp is true).",
                props = mapOf(
                    "action" to ("STRING" to "'read', 'missed_calls', or 'clear'"),
                    "allowOtp" to ("BOOLEAN" to "Set true ONLY if user explicitly asks to read OTP")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "rejectIncomingCall",
                description = "Reject/decline an incoming phone call ONLY when user clearly commands to reject/cut the call.",
                props = emptyMap(),
                required = emptyList()
            ))
            put(toolDecl(
                name = "openLiveCameraVision",
                description = "Open real-time live camera vision (front or back camera) so Max can see and describe objects, scenes, or text live.",
                props = mapOf("lens" to ("STRING" to "'back' or 'front'")),
                required = emptyList()
            ))
            put(toolDecl(
                name = "createAutomationRoutine",
                description = "Create a smart automation routine triggered by time, charger plugged in, low battery, headphones, or Wi-Fi.",
                props = mapOf(
                    "title" to ("STRING" to "Short routine title"),
                    "triggerType" to ("STRING" to "'SCHEDULED_TIME', 'CHARGER_CONNECTED', 'BATTERY_LOW', 'HEADPHONES_PLUGGED', or 'WIFI_CONNECTED'"),
                    "triggerValue" to ("STRING" to "HH:mm for SCHEDULED_TIME (e.g., '07:30') or empty"),
                    "actionCommand" to ("STRING" to "Voice command or 'say:...' message to execute")
                ),
                required = listOf("title", "triggerType", "actionCommand")
            ))
            put(toolDecl(
                name = "manageSafeVault",
                description = "List saved files, read/summarize a file aloud, or zip all Safe Vault files.",
                props = mapOf(
                    "action" to ("STRING" to "'list', 'read', or 'zip'"),
                    "query" to ("STRING" to "Optional filename filter")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "pauseForHumanConversation",
                description = "Silently pause Max when the user is speaking to another human person or on a phone call, without speaking aloud.",
                props = mapOf("reason" to ("STRING" to "Brief reason e.g. 'talking to another person'")),
                required = emptyList()
            ))
            put(toolDecl(
                name = "runPowerOrAppMacro",
                description = "Run a multi-action Power Macro (like 'Driving Mode', 'Night Mode', 'Work Mode', 'Study Mode') or any user-taught app tap macro.",
                props = mapOf("macroName" to ("STRING" to "Macro name to run")),
                required = listOf("macroName")
            ))
            put(toolDecl(
                name = "startAppTapRecorder",
                description = "Start interactive screen tap recording overlay so Sir can teach Max taps on any app or game.",
                props = mapOf("macroName" to ("STRING" to "Name for the new recorded macro")),
                required = listOf("macroName")
            ))
            put(toolDecl(
                name = "queryOrAddExpense",
                description = "Query spending/UPI expenses ('today', 'month', 'food', 'all') or log a manual expense.",
                props = mapOf(
                    "action" to ("STRING" to "'query' or 'add'"),
                    "amount" to ("NUMBER" to "Amount in INR when adding"),
                    "merchant" to ("STRING" to "Merchant or item name"),
                    "category" to ("STRING" to "'Food', 'Travel', 'Shopping', 'Bills', or 'General'"),
                    "filter" to ("STRING" to "Optional query filter like 'today' or 'month'")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "manageTaskTracker",
                description = "Recall previous commands/tasks ('pichli bar kya kaha tha', 'kya complete hua aur kya baki hai'), add a pending task, or mark a task completed.",
                props = mapOf(
                    "action" to ("STRING" to "'recall', 'add', or 'complete'"),
                    "query" to ("STRING" to "Optional filter or task title")
                ),
                required = listOf("action")
            ))
            put(toolDecl(
                name = "configureWhatsAppAutoReply",
                description = "Enable/disable WhatsApp & message auto-reply, toggle important-only mode, or update Sir's auto-reply introduction.",
                props = mapOf(
                    "enabled" to ("BOOLEAN" to "true to turn ON, false to turn OFF"),
                    "importantOnly" to ("BOOLEAN" to "true to reply only to important/direct messages"),
                    "introduction" to ("STRING" to "Custom introduction text to use when replying")
                ),
                required = emptyList()
            ))
            put(toolDecl(
                name = "sendCrossDeviceCloudPing",
                description = "Save a cross-device note or cloud ping into the user's synced Firebase Cloud Brain.",
                props = mapOf("message" to ("STRING" to "Message or note to sync across devices")),
                required = listOf("message")
            ))
            put(toolDecl(
                name = "getRealTimeClockAndTelemetry",
                description = "Get exact real-time current time, today's date, battery charge percent, and charging status.",
                props = emptyMap(),
                required = emptyList()
            ))
            put(toolDecl(
                name = "runAutonomousScreenTask",
                description = "Execute a multi-step goal autonomously across apps on screen using Accessibility (pauses for user confirmation on payment/delete).",
                props = mapOf("goal" to ("STRING" to "Full step-by-step goal to perform on screen")),
                required = listOf("goal")
            ))
            put(toolDecl(
                name = "getDailyBriefing",
                description = "Get complete real-time Morning or Night voice briefing with exact date, time, battery, weather, pending tasks, and expenses.",
                props = emptyMap(),
                required = emptyList()
            ))
            put(toolDecl(
                name = "explainCurrentScreen",
                description = "Read and explain what is currently visible on Sir's phone screen when Sir says he cannot understand what is happening.",
                props = mapOf("question" to ("STRING" to "What Sir wants explained about the screen")),
                required = emptyList()
            ))
            put(toolDecl(
                name = "manageGeoFence",
                description = "Save current location as Home or Kaam Work Site geo-fence linked to a macro, list zones, or check current zone.",
                props = mapOf(
                    "action" to ("STRING" to "'save', 'list', or 'check'"),
                    "zoneName" to ("STRING" to "Zone name such as 'Home' or 'Kaam Site'"),
                    "macroName" to ("STRING" to "Macro name such as 'Night Mode' or 'Work Mode'")
                ),
                required = listOf("action")
            ))
        }

        private fun toolDecl(
            name: String,
            description: String,
            props: Map<String, Pair<String, String>>,
            required: List<String>
        ): JSONObject = JSONObject().apply {
            put("name", name)
            put("description", description)
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    for ((k, v) in props) {
                        put(k, JSONObject().apply {
                            put("type", v.first)
                            put("description", v.second)
                        })
                    }
                })
                if (required.isNotEmpty()) {
                    put("required", JSONArray().apply { required.forEach { put(it) } })
                }
            })
        }

        fun executeToolByName(context: Context, name: String, args: JSONObject): String {
            return try {
                when (name) {
                    "navigateToLocation" ->
                        ToolExecutionEngine.navigateToLocation(
                            context,
                            args.optString("destination", ""),
                            args.optString("travelMode", "driving")
                        )
                    "playMusicOrVideo" ->
                        ToolExecutionEngine.playMusicOrVideo(
                            context,
                            args.optString("query", ""),
                            args.optString("appName", "youtube")
                        )
                    "openApp" ->
                        ToolExecutionEngine.openApp(context, args.optString("packageName", ""))
                    "searchWebOrOrder" ->
                        ToolExecutionEngine.searchWebOrOrder(
                            context,
                            args.optString("query", ""),
                            args.optString("platform", "google")
                        )
                    "searchAndCallContact" ->
                        ToolExecutionEngine.callContact(context, args.optString("contactName", ""))
                    "answerCallAndSpeaker" ->
                        ToolExecutionEngine.answerCallAndSpeaker(context)
                    "rejectIncomingCall" ->
                        SystemControlTools.rejectIncomingCall(context)
                    "sendWhatsAppMessage" ->
                        ToolExecutionEngine.sendWhatsAppMessage(
                            context,
                            args.optString("contactName", ""),
                            args.optString("message", "")
                        )
                    "sendSmsMessage" ->
                        ToolExecutionEngine.sendSmsMessage(
                            context,
                            args.optString("contactName", ""),
                            args.optString("message", "")
                        )
                    "sendGmail" ->
                        ToolExecutionEngine.sendGmail(
                            context,
                            args.optString("recipientEmail", ""),
                            args.optString("subject", ""),
                            args.optString("body", "")
                        )
                    "saveMemory" ->
                        ToolExecutionEngine.saveMemory(
                            context,
                            args.optString("fact", ""),
                            args.optString("category", "General")
                        )
                    "recallMemories" ->
                        ToolExecutionEngine.recallMemories(context, args.optString("query", ""))
                    "automateScreenUi" ->
                        ToolExecutionEngine.automateScreenUi(
                            context,
                            args.optString("action", "read_screen"),
                            args.optString("targetText", ""),
                            args.optString("inputText", "")
                        )
                    "controlFlashlight" ->
                        SystemControlTools.controlFlashlight(context, args.optBoolean("turnOn", true))
                    "controlVolume" ->
                        SystemControlTools.controlVolume(
                            context,
                            args.optString("action", "up"),
                            args.optInt("levelPercent", -1)
                        )
                    "controlBrightness" ->
                        SystemControlTools.controlBrightness(
                            context,
                            args.optString("action", "up"),
                            args.optInt("levelPercent", -1)
                        )
                    "controlConnectivity" ->
                        SystemControlTools.controlConnectivity(
                            context,
                            args.optString("target", "wifi"),
                            args.optString("state", "toggle")
                        )
                    "setAlarm" ->
                        SystemControlTools.setAlarm(
                            context,
                            args.optInt("hour", 7),
                            args.optInt("minute", 0),
                            args.optString("label", "Max Alarm")
                        )
                    "setTimer" ->
                        SystemControlTools.setTimer(
                            context,
                            args.optInt("seconds", 60),
                            args.optString("label", "Max Timer")
                        )
                    "takePhoto" ->
                        SystemControlTools.takePhoto(context, args.optString("lens", "back"))
                    "controlMediaPlayback" ->
                        SystemControlTools.controlMediaPlayback(context, args.optString("action", "toggle"))
                    "getBatteryStatus" ->
                        SystemControlTools.getBatteryStatus(context)
                    "getCurrentLocationOrParking" ->
                        SystemControlTools.getCurrentLocationOrParking(
                            context,
                            args.optBoolean("findParking", false)
                        )
                    "triggerEmergencySos" ->
                        SystemControlTools.triggerEmergencySos(context)
                    "manageClipboard" ->
                        SystemControlTools.manageClipboard(
                            context,
                            args.optString("action", "read"),
                            args.optString("text", "")
                        )
                    "appStoreOrUninstall" ->
                        SystemControlTools.appStoreOrUninstall(
                            context,
                            args.optString("action", "download"),
                            args.optString("appName", "")
                        )
                    "fetchWikipediaOrWebSummary" ->
                        SystemControlTools.fetchWikipediaOrWebSummary(
                            context,
                            args.optString("queryOrUrl", "")
                        )
                    "createMiniWebsite" ->
                        SystemControlTools.createMiniWebsite(
                            context,
                            args.optString("title", "Max Website"),
                            args.optString("htmlContent", "")
                        )
                    "readOrClearNotifications" ->
                        SystemControlTools.readOrClearNotifications(
                            context,
                            args.optString("action", "read"),
                            args.optBoolean("allowOtp", false)
                        )
                    "openLiveCameraVision" -> {
                        val lens = args.optString("lens", "back")
                        val useFront = lens.contains("front", ignoreCase = true) || lens.contains("selfie", ignoreCase = true)
                        ZoyaStateManager.openLiveCameraVision(useFront)
                        if (useFront) "Front Live Camera Vision khol diya hai, Sir!" else "Live Camera Vision khol diya hai, Sir!"
                    }
                    "createAutomationRoutine" -> {
                        val title = args.optString("title", "Max Routine")
                        val rawType = args.optString("triggerType", "SCHEDULED_TIME")
                        val type = com.example.automation.RoutineTriggerType.entries.firstOrNull {
                            it.name.equals(rawType, ignoreCase = true)
                        } ?: com.example.automation.RoutineTriggerType.SCHEDULED_TIME
                        val value = args.optString("triggerValue", "")
                        val cmd = args.optString("actionCommand", "")
                        com.example.automation.RoutineStore.addRoutine(
                            context,
                            com.example.automation.MaxRoutine(
                                title = title,
                                triggerType = type,
                                triggerValue = value,
                                actionCommand = cmd,
                                enabled = true
                            )
                        )
                        "Smart routine '$title' (${type.label}) set kar diya hai, Sir!"
                    }
                    "manageSafeVault" -> {
                        val act = args.optString("action", "list").lowercase()
                        val q = args.optString("query", "")
                        when (act) {
                            "zip" -> {
                                val zip = com.example.vault.SafeFileVaultManager.zipAllVaultFiles(context)
                                if (zip != null) "Safe Vault ki files '${zip.name}' me zip kar di hain, Sir."
                                else "Safe Vault abhi khali hai, Sir."
                            }
                            "read" -> com.example.vault.SafeFileVaultManager.readAloudOrSummarizeFile(context, q)
                            else -> {
                                val items = com.example.vault.SafeFileVaultManager.listVaultFiles(context, q)
                                if (items.isEmpty()) "Safe Vault abhi khali hai, Sir."
                                else items.take(8).joinToString(", ") { "${it.name} (${it.folderLabel})" }
                            }
                        }
                    }
                    "pauseForHumanConversation" -> {
                        val reason = args.optString("reason", "Talking with someone")
                        ZoyaStateManager.updateTranscript("Human conversation detected ($reason) — Max silent mode me hai, Sir.")
                        Handler(Looper.getMainLooper()).post { ZoyaStateManager.stopActiveSession() }
                        ""
                    }
                    "runPowerOrAppMacro" ->
                        com.example.automation.AppMacroEngine.runMacroByName(context, args.optString("macroName", ""))
                    "startAppTapRecorder" -> {
                        val macroName = args.optString("macroName", "Custom Macro").ifBlank { "Custom Macro" }
                        val svc = com.example.accessibility.MaxAccessibilityService.instance
                        if (svc == null) {
                            "Tap Recorder ke liye Accessibility Service ON karein, Sir."
                        } else {
                            svc.startTapRecordingOverlay(macroName)
                            "Tap Recorder overlay ON kar diya hai '$macroName' ke liye, Sir — screen par steps tap karein aur SAVE dabayein."
                        }
                    }
                    "queryOrAddExpense" -> {
                        val act = args.optString("action", "query").lowercase()
                        if (act == "add") {
                            val amt = args.optDouble("amount", 0.0)
                            val merchant = args.optString("merchant", "Expense").ifBlank { "Expense" }
                            val cat = args.optString("category", "General").ifBlank { "General" }
                            if (amt <= 0.0) "Valid amount batayein, Sir." else {
                                MaxRepository.addExpenseAsync(context, merchant, amt, cat, "Voice logged")
                                "Rs.${amt.toInt()} ($merchant - $cat) expense save ho gaya, Sir."
                            }
                        } else {
                            com.example.finance.ExpenseBrainManager.querySpendingSummary(context, args.optString("filter", ""))
                        }
                    }
                    "manageTaskTracker" -> {
                        val act = args.optString("action", "recall").lowercase()
                        val q = args.optString("query", "")
                        when (act) {
                            "add" -> com.example.automation.TaskTrackerManager.addManualTask(context, q)
                            "complete" -> com.example.automation.TaskTrackerManager.completeLatestOrMatchingTask(context, q)
                            else -> com.example.automation.TaskTrackerManager.buildRecallReport(context, q)
                        }
                    }
                    "configureWhatsAppAutoReply" -> {
                        if (args.has("enabled")) {
                            UserPrefsStore.setWhatsAppAutoReplyEnabled(context, args.optBoolean("enabled", true))
                        }
                        if (args.has("importantOnly")) {
                            UserPrefsStore.setWhatsAppImportantOnly(context, args.optBoolean("importantOnly", false))
                        }
                        val intro = args.optString("introduction", "").trim()
                        if (intro.isNotEmpty()) {
                            UserPrefsStore.setUserIntroduction(context, intro)
                        }
                        val isOn = UserPrefsStore.isWhatsAppAutoReplyEnabled(context)
                        "WhatsApp Auto-Reply abhi ${if (isOn) "ON" else "OFF"} hai aur aapka introduction saved hai, Sir."
                    }
                    "sendCrossDeviceCloudPing" -> {
                        val msg = args.optString("message", "").trim()
                        val res = runBlocking { com.example.data.CloudSyncRepository.sendCrossDevicePing(context, msg) }
                        res.getOrElse { "Cloud Brain sync ke liye Settings me Google Sign-In karein, Sir." }
                    }
                    "getRealTimeClockAndTelemetry" ->
                        DeviceTelemetryHelper.formatFullStatusSpeech(context)
                    "runAutonomousScreenTask" ->
                        com.example.automation.AutonomousScreenAgent.runTask(context, args.optString("goal", ""))
                    "getDailyBriefing" ->
                        com.example.automation.BriefingAndNotesManager.buildDailyBriefing(context)
                    "explainCurrentScreen" ->
                        com.example.voice.VoiceInterpreterAndMediaAnalyzer.explainCurrentScreen(
                            context,
                            args.optString("question", "Screen par kya dikh raha hai samjhao")
                        )
                    "manageGeoFence" ->
                        com.example.automation.GeoFenceManager.handleVoiceCommand(
                            context,
                            args.optString("action", "check"),
                            args.optString("zoneName", "Kaam Site"),
                            args.optString("macroName", "Work Mode")
                        )
                    else -> "Unknown local function: $name"
                }.also { output ->
                    if (name !in listOf("manageTaskTracker", "pauseForHumanConversation", "recallMemories") && output.isNotBlank()) {
                        val isErr = output.startsWith("Error") || output.contains("missing", ignoreCase = true) || output.contains("nahi mila", ignoreCase = true)
                        MaxRepository.recordTaskAsync(
                            context,
                            commandText = "$name(${args.toString().take(80)})",
                            summary = output.take(120),
                            status = if (isErr) "FAILED" else "COMPLETED",
                            resultDetail = output
                        )
                    }
                }
            } catch (e: Exception) {
                "Error executing tool $name: ${e.message}"
            }
        }
    }
}
