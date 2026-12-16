package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import android.util.Log
import com.example.ApiKeyStore
import com.example.data.UserPrefsStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Synthesizes 100% natural human-like speech via Gemini Natural TTS (gemini-2.5-flash-preview-tts)
 * using the user's configured Gemini API key and selected voice profile (Puck/Charon/Fenrir/Aoede/Kore).
 */
object GeminiNaturalVoicePlayer {
    private const val TAG = "GeminiNaturalVoice"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val generationToken = AtomicInteger(0)

    @Volatile
    private var activeTrack: AudioTrack? = null

    fun speak(
        context: Context,
        text: String,
        onFallbackNeeded: (String) -> Unit
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return

        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            onFallbackNeeded(cleaned)
            return
        }

        val myToken = generationToken.incrementAndGet()
        stopActivePlaybackOnly()

        executor.execute {
            if (generationToken.get() != myToken) return@execute
            val played = trySynthesizeAndPlay(context, apiKey, cleaned, myToken)
            if (!played && generationToken.get() == myToken) {
                onFallbackNeeded(cleaned)
            }
        }
    }

    fun stop() {
        generationToken.incrementAndGet()
        stopActivePlaybackOnly()
    }

    private fun stopActivePlaybackOnly() {
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            try {
                track.pause()
                track.flush()
                track.stop()
            } catch (_: Exception) {
            }
            try {
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun trySynthesizeAndPlay(
        context: Context,
        apiKey: String,
        text: String,
        token: Int
    ): Boolean {
        return try {
            val voiceName = UserPrefsStore.getVoiceProfile(context).apiVoiceName
            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", text) })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().apply { put("AUDIO") })
                    put("speechConfig", JSONObject().apply {
                        put("voiceConfig", JSONObject().apply {
                            put("prebuiltVoiceConfig", JSONObject().apply {
                                put("voiceName", voiceName)
                            })
                        })
                    })
                })
            }

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-preview-tts:generateContent?key=$apiKey")
                .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Gemini TTS HTTP ${resp.code}: ${resp.message}")
                    return false
                }
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val parts = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts") ?: return false

                var b64Audio = ""
                var mimeType = "audio/pcm;rate=24000"
                for (i in 0 until parts.length()) {
                    val inline = parts.getJSONObject(i).optJSONObject("inlineData")
                    if (inline != null && inline.optString("data").isNotBlank()) {
                        b64Audio = inline.getString("data")
                        mimeType = inline.optString("mimeType", mimeType)
                        break
                    }
                }
                if (b64Audio.isBlank() || generationToken.get() != token) return false

                var pcmBytes = Base64.decode(b64Audio, Base64.DEFAULT)
                if (pcmBytes.size > 44 &&
                    pcmBytes[0] == 'R'.code.toByte() &&
                    pcmBytes[1] == 'I'.code.toByte() &&
                    pcmBytes[2] == 'F'.code.toByte() &&
                    pcmBytes[3] == 'F'.code.toByte()
                ) {
                    pcmBytes = pcmBytes.copyOfRange(44, pcmBytes.size)
                }

                val sampleRate = Regex("rate=(\\d+)").find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 24000
                playPcmBytes(pcmBytes, sampleRate, token)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gemini natural TTS fallback triggered: ${e.message}")
            false
        }
    }

    private fun playPcmBytes(pcmBytes: ByteArray, sampleRate: Int, token: Int): Boolean {
        if (pcmBytes.isEmpty() || generationToken.get() != token) return false
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeTrack = track
        return try {
            track.play()
            var offset = 0
            val chunk = 4096
            while (offset < pcmBytes.size && generationToken.get() == token) {
                val len = minOf(chunk, pcmBytes.size - offset)
                val written = track.write(pcmBytes, offset, len)
                if (written <= 0) break
                offset += written
            }
            // Allow small tail drain if not interrupted
            if (generationToken.get() == token) {
                Thread.sleep(160)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack write error: ${e.message}")
            false
        } finally {
            if (activeTrack === track) {
                activeTrack = null
            }
            try {
                track.stop()
                track.release()
            } catch (_: Exception) {}
        }
    }
}
