package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ApiKeyStore
import com.example.HinglishTransliterator
import com.example.ZoyaStateManager
import com.example.accessibility.MaxAccessibilityService
import com.example.data.MaxRepository
import com.example.screen.ScreenShareManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

object VoiceInterpreterAndMediaAnalyzer {
    private const val TAG = "InterpreterMedia"

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun translateAndSpeak(
        context: Context,
        spokenText: String,
        sourceLang: String,
        targetLang: String
    ): String {
        val clean = spokenText.trim()
        if (clean.isBlank()) return "Kuch bol kar sunayein, Sir."

        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            return "Translator ke liye Gemini API Key dalein, Sir."
        }

        val prompt = """
            Translate the following spoken sentence accurately and naturally from $sourceLang to $targetLang.
            Rules:
            - Output ONLY the translated sentence ready to be spoken aloud to another person (no quotes, no explanations).
            - If $targetLang is Hindi or Hinglish, write clear conversational phrasing.
            Sentence: "$clean"
        """.trimIndent()

        val translated = callGeminiMultimodal(apiKey, prompt, emptyList())
            ?: return "Translation fail ho gaya, Sir — internet check karein."

        val output = if (targetLang.contains("Hindi", true) || targetLang.contains("Hinglish", true)) {
            HinglishTransliterator.toHinglish(translated).trim()
        } else {
            translated.trim()
        }

        ZoyaStateManager.updateUserTranscript("[$sourceLang]: $clean")
        ZoyaStateManager.updateTranscript("[$targetLang]: $output")
        ZoyaStateManager.backgroundService?.speakAloud(output)
        MaxRepository.logActivityAsync(context, "Interpreter ($sourceLang -> $targetLang)", "$clean -> $output", "UI")
        return output
    }

    fun explainCurrentScreen(context: Context, userQuestion: String = ""): String {
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            return "Screen samajhne ke liye Gemini API Key dalein, Sir."
        }

        val screenJpeg = ScreenShareManager.latestJpegBytes
        val uiDump = try {
            MaxAccessibilityService.instance?.describeDetailedScreenForAgent().orEmpty()
        } catch (_: Exception) {
            ""
        }

        if (screenJpeg == null && uiDump.isBlank()) {
            return "Sir, screen dekhne ke liye Home par 'Screen' share ON karein ya Settings me Accessibility ON karein."
        }

        val q = userQuestion.ifBlank { "Screen par abhi kya dikh raha hai aur kya ho raha hai, mujhe aasaan bhasha me samjhao." }
        val prompt = """
            You are Max, helping Sir understand his mobile screen clearly.
            User Question: "$q"
            Accessibility UI Context:
            $uiDump

            Explain clearly in simple conversational Hinglish (addressing Sir respectfully) what is currently on the screen, what any button/message means, and what next step Sir should take if needed. Keep it concise (2-4 crisp sentences).
        """.trimIndent()

        val parts = if (screenJpeg != null) {
            listOf("image/jpeg" to screenJpeg)
        } else {
            emptyList()
        }

        val explanation = HinglishTransliterator.toHinglish(
            callGeminiMultimodal(apiKey, prompt, parts) ?: "Screen analyze nahi ho payi, Sir."
        ).trim()

        ZoyaStateManager.updateTranscript(explanation)
        ZoyaStateManager.backgroundService?.speakAloud(explanation)
        MaxRepository.logActivityAsync(context, "Screen Vision Explained", explanation.take(150), "UI")
        return explanation
    }

    fun analyzeVideoUri(context: Context, uri: Uri, userQuestion: String = ""): String {
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) return "Video samajhne ke liye Gemini API Key dalein, Sir."

        val displayName = queryDisplayName(context, uri) ?: "Selected Video"
        val mime = context.contentResolver.getType(uri)?.lowercase()?.ifBlank { "video/mp4" } ?: "video/mp4"
        val q = userQuestion.ifBlank { "Is video me kya dikhai de raha hai aur kya ho raha hai, mujhe detail aur aasaan Hinglish me samjhao." }

        ZoyaStateManager.updateTranscript("Sir, '$displayName' video analyze kar raha hoon...")

        val rawBytes = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArrayOutputStream()
                val chunk = ByteArray(16384)
                var total = 0
                while (true) {
                    val r = stream.read(chunk)
                    if (r <= 0) break
                    total += r
                    if (total > 7_500_000) {
                        return@use null
                    }
                    buf.write(chunk, 0, r)
                }
                buf.toByteArray()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Video direct stream skipped: ${e.message}")
            null
        }

        val inlineParts: List<Pair<String, ByteArray>>
        val modeNote: String
        if (rawBytes != null && rawBytes.isNotEmpty()) {
            inlineParts = listOf(mime to rawBytes)
            modeNote = "Full video + audio clip"
        } else {
            val frames = extractVideoFrames(context, uri, count = 4)
            if (frames.isEmpty()) {
                return "Video read nahi ho paaya, Sir — koi dusra MP4 video select karein."
            }
            inlineParts = frames.map { "image/jpeg" to it }
            modeNote = "${frames.size} sampled key frames from large video"
        }

        val prompt = """
            You are Max, assisting Sir. Analyze this video ($modeNote) and answer:
            "$q"
            Always address the user as 'Sir'. Explain in clear, simple conversational Hinglish what people, objects, actions, text, or events are visible and what is happening. Keep it crisp (3-5 sentences).
        """.trimIndent()

        val result = HinglishTransliterator.toHinglish(
            callGeminiMultimodal(apiKey, prompt, inlineParts)
                ?: "Video analyze karte waqt error aaya, Sir."
        ).trim()

        ZoyaStateManager.updateTranscript(result)
        ZoyaStateManager.backgroundService?.speakAloud(result)
        MaxRepository.logActivityAsync(context, "Video Analyzed: $displayName", result.take(150), "UI")
        return result
    }

    fun captureSurroundSoundAndExplain(
        context: Context,
        userQuestion: String = "",
        durationMs: Long = 4500L
    ): String {
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) return "Sound samajhne ke liye Gemini API Key dalein, Sir."

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "Aas-paas ki awaaz sunne ke liye Microphone permission allow karein, Sir."
        }

        ZoyaStateManager.stopActiveSession()
        GeminiNaturalVoicePlayer.stop()
        ZoyaStateManager.updateTranscript("Aas-paas ki awaaz sun raha hoon, Sir (4.5 sec)...")

        val collectedSamples = mutableListOf<Short>()
        val targetSampleCount = (16000 * (durationMs / 1000.0)).toInt()
        val sampleLock = Any()

        val wavBytes: ByteArray? = if (ZoyaStateManager.isServiceRunning.value) {
            try {
                ZoyaStateManager.enrollmentFrameListener = { buf, len ->
                    synchronized(sampleLock) {
                        if (collectedSamples.size < targetSampleCount) {
                            val remain = (targetSampleCount - collectedSamples.size).coerceAtMost(len)
                            for (i in 0 until remain) {
                                collectedSamples.add(buf[i])
                            }
                        }
                    }
                }
                val start = System.currentTimeMillis()
                while (System.currentTimeMillis() - start < durationMs + 400L) {
                    val done = synchronized(sampleLock) { collectedSamples.size >= targetSampleCount }
                    if (done) break
                    Thread.sleep(60L)
                }
                val arr = synchronized(sampleLock) { collectedSamples.toShortArray() }
                if (arr.size > 4000) encodePcm16ToWav(arr, 16000) else null
            } finally {
                ZoyaStateManager.enrollmentFrameListener = null
            }
        } else {
            recordDirectWav(durationMs)
        }

        if (wavBytes == null || wavBytes.size <= 44) {
            return "Mic se awaaz capture nahi ho paayi, Sir."
        }

        val q = userQuestion.ifBlank { "Is audio me kya awaaz, gaana, shor ya baat-cheet sunai de rahi hai? Mujhe Hinglish me samjhao." }
        return analyzeRawAudioBytes(context, wavBytes, "audio/wav", "Ambient Mic Sound", q)
    }

    fun analyzeAudioUri(context: Context, uri: Uri, userQuestion: String = ""): String {
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) return "Audio analyze karne ke liye Gemini API Key dalein, Sir."

        val displayName = queryDisplayName(context, uri) ?: "Audio Clip"
        val mime = context.contentResolver.getType(uri)?.lowercase()?.ifBlank { "audio/mpeg" } ?: "audio/mpeg"
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val chunk = ByteArray(16384)
                var total = 0
                while (true) {
                    val r = stream.read(chunk)
                    if (r <= 0) break
                    total += r
                    if (total > 7_500_000) return "Audio file 7.5MB se badi hai, Sir — chhoti clip select karein."
                    out.write(chunk, 0, r)
                }
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        } ?: return "Audio file read nahi ho paayi, Sir."

        val q = userQuestion.ifBlank { "Is audio me kya kaha gaya hai aur kaunsi awaaz/sound aa rahi hai, Hinglish me samjhao." }
        return analyzeRawAudioBytes(context, bytes, mime, displayName, q)
    }

    private fun analyzeRawAudioBytes(
        context: Context,
        audioBytes: ByteArray,
        mimeType: String,
        label: String,
        question: String
    ): String {
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        val prompt = """
            You are Max, assisting Sir. Listen carefully to this audio clip ($label) and answer:
            "$question"
            Always address the user as 'Sir'. Explain in clear conversational Hinglish what speech, background noise, machine sound, alert, or music is heard and what it means.
        """.trimIndent()

        val result = HinglishTransliterator.toHinglish(
            callGeminiMultimodal(apiKey, prompt, listOf(mimeType to audioBytes))
                ?: "Sound analyze karte waqt dikkat aayi, Sir."
        ).trim()

        ZoyaStateManager.updateTranscript(result)
        ZoyaStateManager.backgroundService?.speakAloud(result)
        MaxRepository.logActivityAsync(context, "Sound Analyzed: $label", result.take(150), "UI")
        return result
    }

    private fun extractVideoFrames(context: Context, uri: Uri, count: Int): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 4000L
            val safeDur = durMs.coerceAtLeast(1000L)
            for (i in 0 until count) {
                val us = ((safeDur * (i + 1)) / (count + 1)) * 1000L
                val bmp = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                val scaled = scaleDownBitmap(bmp, 720)
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()
                out.add(baos.toByteArray())
            }
            out
        } catch (e: Exception) {
            Log.w(TAG, "Video frame extraction failed: ${e.message}")
            emptyList()
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun scaleDownBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    @SuppressLint("MissingPermission")
    private fun recordDirectWav(durationMs: Long): ByteArray? {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return null
        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return null
        }
        return try {
            val targetSamples = (sampleRate * (durationMs / 1000.0)).toInt()
            val list = ArrayList<Short>(targetSamples)
            val buf = ShortArray(1024)
            rec.startRecording()
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < durationMs && list.size < targetSamples) {
                val read = rec.read(buf, 0, buf.size)
                if (read > 0) {
                    for (i in 0 until read) {
                        if (list.size < targetSamples) list.add(buf[i])
                    }
                }
            }
            encodePcm16ToWav(list.toShortArray(), sampleRate)
        } catch (_: Exception) {
            null
        } finally {
            try { rec.stop() } catch (_: Exception) {}
            try { rec.release() } catch (_: Exception) {}
        }
    }

    private fun encodePcm16ToWav(pcm: ShortArray, sampleRate: Int): ByteArray {
        val dataBytesLen = pcm.size * 2
        val totalLen = 44 + dataBytesLen
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt(36 + dataBytesLen)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(1) // Mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray())
        buf.putInt(dataBytesLen)
        for (s in pcm) buf.putShort(s)
        return buf.array()
    }

    private fun callGeminiMultimodal(
        apiKey: String,
        prompt: String,
        inlineParts: List<Pair<String, ByteArray>>
    ): String? {
        return try {
            val parts = JSONArray().apply {
                put(JSONObject().apply { put("text", prompt) })
                inlineParts.forEach { (mime, bytes) ->
                    put(JSONObject().apply {
                        put("inlineData", JSONObject().apply {
                            put("mimeType", mime)
                            put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                        })
                    })
                }
            }
            val body = JSONObject().apply {
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.3)
                    put("maxOutputTokens", 360)
                    put("thinkingConfig", JSONObject().apply { put("thinkingBudget", 0) })
                })
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", parts)
                    })
                })
            }
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Gemini multimodal error ${resp.code}: ${resp.message}")
                    return null
                }
                JSONObject(resp.body?.string().orEmpty())
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                    ?.optJSONObject(0)?.optString("text")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Multimodal call exception: ${e.message}")
            null
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
