package com.example.wakeword

import android.content.Context
import android.util.Log
import com.example.WakeWordEngineState
import com.example.ZoyaStateManager
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Pure helper for matching Vosk partial/final recognition text against "Hey Max"
 * and phonetic variants while rejecting explicit distractors and unknown tokens.
 */
object WakeWordPhraseMatcher {
    private val positiveTargets = setOf(
        "hey max",
        "hey macks",
        "hey mac",
        "hey mack",
        "hey marks",
        "hey mats",
        "hey mix",
        "hey match",
        "hey mass",
        "hi max",
        "ok max",
        "okay max",
        "hello max",
        "sun max",
        "max"
    )

    private val negativeDistractors = setOf(
        "hey siri",
        "hey google",
        "hey alexa",
        "hey there",
        "hello",
        "[unk]"
    )

    fun extractTranscript(jsonPayload: String): String {
        if (jsonPayload.isBlank()) return ""
        return try {
            val json = JSONObject(jsonPayload)
            when {
                json.has("partial") -> json.optString("partial", "")
                json.has("text") -> json.optString("text", "")
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun isHeyMaxMatch(rawTranscript: String, allowSingleWordMax: Boolean = true): Boolean {
        val normalized = rawTranscript
            .lowercase()
            .replace(Regex("[^a-z\\s\\[\\]]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isEmpty()) return false
        if (negativeDistractors.any { normalized == it || normalized.endsWith(" $it") }) {
            return false
        }
        return positiveTargets.any { target ->
            if (target == "max" && !allowSingleWordMax) return@any false
            normalized == target ||
                normalized.endsWith(" $target") ||
                normalized.startsWith("$target ") ||
                normalized.contains(" $target ")
        }
    }
}

/**
 * Lightweight local wake-word engine strictly focused on "Max" / "Hey Max".
 */
class HeyZoyaWakeWordEngine(
    private val context: Context,
    private val onWakeWordDetected: (phrase: String) -> Unit
) {
    private val tag = "HeyZoyaWakeWordEngine"

    companion object {
        private const val SAMPLE_RATE = 16000f
        private const val FRAME_SIZE = 1024
        private const val MODEL_DIR_NAME = "vosk-model-en-us"
        private const val MODEL_DOWNLOAD_URL =
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        private const val TRIGGER_COOLDOWN_MS = 1800L

        private const val WAKE_GRAMMAR =
            "[\"hey max\", \"max\", \"hey macks\", \"hey mac\", \"hey mack\", \"hey marks\", " +
                "\"hey mats\", \"hey mix\", \"hey match\", \"hey mass\", \"hi max\", " +
                "\"ok max\", \"okay max\", \"hello max\", \"sun max\", " +
                "\"hey siri\", \"hey google\", \"hey alexa\", \"hey there\", \"hello\", \"[unk]\"]"
    }

    private val recognizerLock = Any()
    private var voskModel: Model? = null
    private var voskRecognizer: Recognizer? = null

    private val isReleased = AtomicBoolean(false)
    private val isPreparingModel = AtomicBoolean(false)

    // Preallocated PCM conversion buffers for zero-GC audio loop processing
    private val pcmByteBuffer = ByteArray(FRAME_SIZE * 2)
    private val byteBufferWrapper = ByteBuffer.wrap(pcmByteBuffer).order(ByteOrder.LITTLE_ENDIAN)

    // 7-frame (~450ms) rolling pre-roll ring buffer so "Hey" onset is never clipped
    private val preRollFrames = Array(7) { ShortArray(FRAME_SIZE) }
    private val preRollSizes = IntArray(7)
    private var preRollIndex = 0
    private var preRollCount = 0
    private var voskHangoverFrames = 0

    @Volatile
    private var lastTriggerTimeMs = 0L

    private val acousticFallback = AcousticCadenceDetector(
        sensitivityProvider = { com.example.data.UserPrefsStore.getWakeWordSensitivity(context) },
        onTrigger = { emitTrigger("Acoustic Max") }
    )

    fun initialize() {
        isReleased.set(false)
        ZoyaStateManager.updateWakeWordEngineState(WakeWordEngineState.ACOUSTIC_FALLBACK, 0)
        prepareModelAsync()
    }

    fun retryModelSetup() {
        if (isReleased.get()) return
        synchronized(recognizerLock) {
            if (voskRecognizer != null) return
        }
        prepareModelAsync()
    }

    fun addFrame(samples: ShortArray, readSize: Int) {
        if (isReleased.get() || readSize <= 0) return

        val now = System.currentTimeMillis()
        if (now - lastTriggerTimeMs < TRIGGER_COOLDOWN_MS) return

        val activeRecognizer = synchronized(recognizerLock) { voskRecognizer }
        if (activeRecognizer != null) {
            processWithVosk(samples, readSize)
        } else {
            acousticFallback.addFrame(samples, readSize)
        }
    }

    fun reset() {
        synchronized(recognizerLock) {
            try {
                voskRecognizer?.reset()
            } catch (e: Exception) {
                Log.w(tag, "Failed to reset Vosk recognizer", e)
            }
        }
        voskHangoverFrames = 0
        preRollCount = 0
        preRollIndex = 0
        acousticFallback.reset()
    }

    fun release() {
        isReleased.set(true)
        synchronized(recognizerLock) {
            try {
                voskRecognizer?.close()
            } catch (e: Exception) {
                Log.w(tag, "Error closing Vosk recognizer", e)
            }
            voskRecognizer = null
            try {
                voskModel?.close()
            } catch (e: Exception) {
                Log.w(tag, "Error closing Vosk model", e)
            }
            voskModel = null
        }
    }

    private fun processWithVosk(samples: ShortArray, readSize: Int) {
        val energy = computeRms(samples, readSize)
        val hasVoiceActivity = energy > 50f

        if (!hasVoiceActivity && voskHangoverFrames <= 0) {
            // Store silence/pre-speech frames in ring buffer so onset isn't lost
            val copyCount = readSize.coerceAtMost(FRAME_SIZE)
            System.arraycopy(samples, 0, preRollFrames[preRollIndex], 0, copyCount)
            preRollSizes[preRollIndex] = copyCount
            preRollIndex = (preRollIndex + 1) % preRollFrames.size
            if (preRollCount < preRollFrames.size) preRollCount++
            return
        }

        if (hasVoiceActivity) {
            // Flush buffered pre-roll frames on speech onset
            if (voskHangoverFrames <= 0 && preRollCount > 0) {
                val startIdx = (preRollIndex - preRollCount + preRollFrames.size) % preRollFrames.size
                for (i in 0 until preRollCount) {
                    val slot = (startIdx + i) % preRollFrames.size
                    val len = preRollSizes[slot]
                    if (len > 0 && feedRecognizerFrame(preRollFrames[slot], len)) {
                        return
                    }
                }
                preRollCount = 0
            }
            voskHangoverFrames = 10 // ~640ms trailing hangover
        } else {
            voskHangoverFrames--
        }

        feedRecognizerFrame(samples, readSize)
    }

    private fun feedRecognizerFrame(samples: ShortArray, readSize: Int): Boolean {
        val count = readSize.coerceAtMost(FRAME_SIZE)
        byteBufferWrapper.clear()
        byteBufferWrapper.asShortBuffer().put(samples, 0, count)
        val byteLen = count * 2

        val matchedPhrase: String? = synchronized(recognizerLock) {
            val rec = voskRecognizer ?: return false
            val isFinal = rec.acceptWaveForm(pcmByteBuffer, byteLen)
            val payload = if (isFinal) rec.result else rec.partialResult
            val transcript = WakeWordPhraseMatcher.extractTranscript(payload)
            val allowSingleWordMax = com.example.data.UserPrefsStore.getWakeWordSensitivity(context) >= 0.45f
            if (WakeWordPhraseMatcher.isHeyMaxMatch(transcript, allowSingleWordMax)) {
                rec.reset()
                transcript
            } else {
                null
            }
        }

        if (matchedPhrase != null) {
            voskHangoverFrames = 0
            preRollCount = 0
            emitTrigger(matchedPhrase)
            return true
        }
        return false
    }

    private fun emitTrigger(phrase: String) {
        val now = System.currentTimeMillis()
        if (now - lastTriggerTimeMs < TRIGGER_COOLDOWN_MS) return
        lastTriggerTimeMs = now
        Log.d(tag, "Wake word 'Hey Max' triggered ($phrase)")
        onWakeWordDetected(phrase)
    }

    private fun prepareModelAsync() {
        if (!isPreparingModel.compareAndSet(false, true)) return

        thread(start = true, name = "MaxVoskModelSetup") {
            try {
                try {
                    LibVosk.setLogLevel(LogLevel.WARNINGS)
                } catch (_: Throwable) {
                }

                val modelDir = File(context.filesDir, MODEL_DIR_NAME)
                if (isValidVoskModelDir(modelDir)) {
                    loadVoskModel(modelDir)
                    return@thread
                }

                // If bundled in APK assets/model-en-us, unpack from assets first
                if (hasBundledAssetModel(MODEL_DIR_NAME)) {
                    ZoyaStateManager.updateWakeWordEngineState(WakeWordEngineState.DOWNLOADING_MODEL, 25)
                    if (copyAssetFolder(MODEL_DIR_NAME, modelDir) && isValidVoskModelDir(modelDir)) {
                        loadVoskModel(modelDir)
                        return@thread
                    }
                }

                // Otherwise download the lightweight small English Vosk model once to filesDir
                ZoyaStateManager.updateWakeWordEngineState(WakeWordEngineState.DOWNLOADING_MODEL, 0)
                if (downloadAndUnpackModel(modelDir) && isValidVoskModelDir(modelDir)) {
                    loadVoskModel(modelDir)
                } else if (!isReleased.get()) {
                    ZoyaStateManager.updateWakeWordEngineState(WakeWordEngineState.ACOUSTIC_FALLBACK, 0)
                }
            } catch (e: Exception) {
                Log.w(tag, "Offline Vosk model setup fell back to acoustic DSP: ${e.message}")
                if (!isReleased.get()) {
                    ZoyaStateManager.updateWakeWordEngineState(WakeWordEngineState.ACOUSTIC_FALLBACK, 0)
                }
            } finally {
                isPreparingModel.set(false)
            }
        }
    }

    private fun loadVoskModel(modelDir: File) {
        if (isReleased.get()) return
        val loadedModel = Model(modelDir.absolutePath)
        val loadedRecognizer = Recognizer(loadedModel, SAMPLE_RATE, WAKE_GRAMMAR)

        synchronized(recognizerLock) {
            if (isReleased.get()) {
                loadedRecognizer.close()
                loadedModel.close()
                return
            }
            voskRecognizer?.close()
            voskModel?.close()
            voskModel = loadedModel
            voskRecognizer = loadedRecognizer
        }

        ZoyaStateManager.updateWakeWordEngineState(WakeWordEngineState.VOSK_READY, 100)
        Log.d(tag, "Vosk offline 'Hey Max' wake-word model loaded successfully")
    }

    private fun isValidVoskModelDir(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val amModel = File(dir, "am/final.mdl")
        val confFile = File(dir, "conf/mfcc.conf")
        return amModel.exists() && confFile.exists()
    }

    private fun hasBundledAssetModel(assetFolder: String): Boolean {
        return try {
            val entries = context.assets.list(assetFolder)
            !entries.isNullOrEmpty()
        } catch (_: Exception) {
            false
        }
    }

    private fun copyAssetFolder(assetPath: String, destDir: File): Boolean {
        return try {
            val children = context.assets.list(assetPath) ?: return false
            if (children.isEmpty()) {
                destDir.parentFile?.mkdirs()
                context.assets.open(assetPath).use { input ->
                    FileOutputStream(destDir).use { output ->
                        input.copyTo(output)
                    }
                }
            } else {
                destDir.mkdirs()
                for (child in children) {
                    copyAssetFolder("$assetPath/$child", File(destDir, child))
                }
            }
            true
        } catch (e: Exception) {
            Log.w(tag, "Asset copy failed for $assetPath", e)
            false
        }
    }

    private fun downloadAndUnpackModel(targetDir: File): Boolean {
        val tempZip = File(context.cacheDir, "vosk_small_en_us.zip.tmp")
        val stagingDir = File(context.filesDir, "${MODEL_DIR_NAME}_staging")
        try {
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            if (tempZip.exists()) tempZip.delete()

            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder().url(MODEL_DOWNLOAD_URL).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(tag, "Model download HTTP error: ${response.code}")
                    return false
                }
                val body = response.body ?: return false
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                var lastReportedPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(tempZip).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (!isReleased.get()) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0) {
                                val pct = ((downloadedBytes * 85L) / totalBytes).toInt().coerceIn(0, 85)
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    ZoyaStateManager.updateWakeWordEngineState(
                                        WakeWordEngineState.DOWNLOADING_MODEL,
                                        pct
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isReleased.get()) return false
            ZoyaStateManager.updateWakeWordEngineState(WakeWordEngineState.DOWNLOADING_MODEL, 90)

            stagingDir.mkdirs()
            val canonicalStaging = stagingDir.canonicalPath
            ZipInputStream(FileInputStream(tempZip)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null && !isReleased.get()) {
                    // Strip top-level folder (e.g., vosk-model-small-en-us-0.15/...)
                    val cleanName = entry.name.substringAfter("/", entry.name)
                    if (cleanName.isNotEmpty()) {
                        val outFile = File(stagingDir, cleanName)
                        if (!outFile.canonicalPath.startsWith(canonicalStaging + File.separator)) {
                            throw SecurityException("Invalid zip entry path: ${entry.name}")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                zis.copyTo(fos)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (isReleased.get() || !isValidVoskModelDir(stagingDir)) {
                return false
            }

            if (targetDir.exists()) targetDir.deleteRecursively()
            return stagingDir.renameTo(targetDir)
        } catch (e: Exception) {
            Log.w(tag, "Failed downloading/unpacking Vosk model: ${e.message}")
            return false
        } finally {
            tempZip.delete()
            if (stagingDir.exists()) stagingDir.deleteRecursively()
        }
    }

    private fun computeRms(samples: ShortArray, readSize: Int): Float {
        var sum = 0.0
        for (i in 0 until readSize) {
            val s = samples[i].toDouble()
            sum += s * s
        }
        return sqrt(sum / readSize).toFloat()
    }

    /**
     * Zero-dependency acoustic fallback detector: validates voiced-speech ZCR bounds
     * and multi-frame syllable cadence rather than triggering on single sharp noises.
     */
    private class AcousticCadenceDetector(
        private val sensitivityProvider: () -> Float,
        private val onTrigger: () -> Unit
    ) {
        private val rollingNoise = FloatArray(25)
        private var noiseIdx = 0
        private var voicedStreak = 0
        private var gapFrames = 0
        private var syllablePeaks = 0
        private var inSyllable = false

        fun reset() {
            voicedStreak = 0
            gapFrames = 0
            syllablePeaks = 0
            inSyllable = false
        }

        fun addFrame(samples: ShortArray, readSize: Int) {
            var sumSq = 0.0
            var zeroCrossings = 0
            var prevSample = samples[0].toInt()
            for (i in 0 until readSize) {
                val cur = samples[i].toInt()
                sumSq += cur.toDouble() * cur.toDouble()
                if ((cur >= 0 && prevSample < 0) || (cur < 0 && prevSample >= 0)) {
                    zeroCrossings++
                }
                prevSample = cur
            }

            val rms = sqrt(sumSq / readSize).toFloat()
            val zcr = zeroCrossings.toFloat() / readSize.toFloat()

            rollingNoise[noiseIdx] = rms
            noiseIdx = (noiseIdx + 1) % rollingNoise.size

            val sorted = rollingNoise.clone()
            sorted.sort()
            var floorSum = 0f
            for (i in 0 until 6) floorSum += sorted[i]
            val noiseFloor = (floorSum / 6f).coerceIn(18f, 240f)
            val sens = sensitivityProvider().coerceIn(0.2f, 1.0f)
            // Higher sensitivity -> lower threshold multiplier (1.55x .. 3.1x)
            val multiplier = 3.1f - (sens * 1.55f)
            val threshold = (noiseFloor * multiplier).coerceIn(85f, 650f)

            // Voiced speech typically sits within 0.018..0.30 ZCR at 16kHz
            val isVoicedSpeech = rms > threshold && zcr in 0.018f..0.30f

            if (isVoicedSpeech) {
                voicedStreak++
                gapFrames = 0
                if (!inSyllable && voicedStreak >= 2) {
                    inSyllable = true
                    syllablePeaks++
                }
                // Trigger on "Hey Max" cadence: either 2 distinct voiced syllables or sustained voiced utterance
                if ((syllablePeaks >= 2 && voicedStreak >= 4) || voicedStreak >= 7) {
                    reset()
                    onTrigger()
                }
            } else {
                if (inSyllable) {
                    gapFrames++
                    inSyllable = false
                    if (gapFrames > 5) {
                        reset()
                    }
                } else if (voicedStreak > 0) {
                    gapFrames++
                    if (gapFrames > 5) {
                        reset()
                    }
                }
            }
        }
    }
}
