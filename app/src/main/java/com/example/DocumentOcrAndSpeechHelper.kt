package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.util.Log
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object DocumentOcrHelper {
    private const val TAG = "DocumentOcrHelper"
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    fun analyzeUri(context: Context, uri: Uri, customPrompt: String? = null): String {
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            return "API Key missing hai, Sir! Settings mein Gemini API Key daalein."
        }

        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.lowercase().orEmpty()
        val displayName = queryDisplayName(context, uri) ?: "Selected File"
        val language = UserPrefsStore.getLanguage(context)

        MaxRepository.logChatAsync(context, "user", "Analyze: $displayName")
        ZoyaStateManager.updateUserTranscript("File scan: $displayName")
        ZoyaStateManager.updateTranscript("Sir, $displayName scan aur read kar raha hoon...")

        return try {
            val parts = JSONArray()
            val prompt = customPrompt?.takeIf { it.isNotBlank() }
                ?: "Extract all readable text (OCR) and summarize key details concisely in ${language.instructionHint}. Always address the user respectfully as 'Sir'."
            parts.put(JSONObject().apply { put("text", prompt) })

            if (mime.startsWith("image/") || displayName.endsWith(".jpg", true) || displayName.endsWith(".png", true) || displayName.endsWith(".webp", true)) {
                val compressedJpeg = compressImageToJpeg(context, uri)
                    ?: return "Image read nahi ho paayi, Sir."
                parts.put(JSONObject().apply {
                    put("inlineData", JSONObject().apply {
                        put("mimeType", "image/jpeg")
                        put("data", Base64.encodeToString(compressedJpeg, Base64.NO_WRAP))
                    })
                })
            } else if (mime.startsWith("text/") || displayName.endsWith(".txt", true) || displayName.endsWith(".md", true) || displayName.endsWith(".csv", true) || displayName.endsWith(".json", true) || displayName.endsWith(".html", true)) {
                val textContent = resolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val buf = CharArray(24000)
                    val read = reader.read(buf)
                    if (read > 0) String(buf, 0, read) else ""
                }.orEmpty()
                if (textContent.isBlank()) {
                    return "File khali lag rahi hai, Sir."
                }
                parts.put(JSONObject().apply {
                    put("text", "\n\nDocument ($displayName):\n$textContent")
                })
            } else {
                // PDF or other document via inlineData (capped at 4MB)
                val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return "Document read nahi ho paaya, Sir."
                if (rawBytes.size > 4 * 1024 * 1024) {
                    return "File 4MB se badi hai, Sir — chhota PDF ya screenshot select karein."
                }
                val docMime = when {
                    mime.isNotBlank() -> mime
                    displayName.endsWith(".pdf", true) -> "application/pdf"
                    else -> "application/octet-stream"
                }
                parts.put(JSONObject().apply {
                    put("inlineData", JSONObject().apply {
                        put("mimeType", docMime)
                        put("data", Base64.encodeToString(rawBytes, Base64.NO_WRAP))
                    })
                })
            }

            val body = JSONObject().apply {
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.25)
                    put("maxOutputTokens", 450)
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
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = try {
                        JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) { "" }
                    val msg = err.ifBlank { "OCR error (${resp.code}), Sir." }
                    ZoyaStateManager.updateTranscript(msg)
                    return msg
                }
                val out = JSONObject(raw)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                    ?.optJSONObject(0)?.optString("text")
                    ?.trim()
                    .orEmpty()
                val formatted = HinglishTransliterator.toHinglish(out)
                    .ifBlank { "Document scan complete, Sir, par readable text nahi mila." }
                ZoyaStateManager.updateTranscript(formatted)
                MaxRepository.logChatAsync(context, "assistant", formatted)
                MaxRepository.logActivityAsync(context, "OCR / Document Scan", displayName, "UI")
                formatted
            }
        } catch (e: Exception) {
            Log.e(TAG, "OCR error", e)
            val err = "Scan error: ${e.message ?: "failed"}, Sir."
            ZoyaStateManager.updateTranscript(err)
            err
        }
    }

    private fun compressImageToJpeg(context: Context, uri: Uri): ByteArray? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 1280) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            bmp.recycle()
            out.toByteArray()
        } catch (e: Exception) {
            Log.w(TAG, "Image decode failed", e)
            null
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * High-accuracy multi-language Android Google SpeechRecognizer dictation wrapper
 * for instant (<0.5s) command entry without mic contention.
 */
class AndroidSpeechDictationHelper(
    private val context: Context,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onStateChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isListening = false

    fun startDictation() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onError("Google Speech Recognition is device par available nahi hai, Sir.")
                return@post
            }
            if (isListening) {
                stopDictation()
                return@post
            }

            // Ensure background live AudioRecord isn't holding the mic hardware simultaneously
            val current = ZoyaStateManager.state.value
            if (current == ZoyaState.LISTENING || current == ZoyaState.THINKING || current == ZoyaState.SPEAKING) {
                ZoyaStateManager.stopActiveSession()
            }

            destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    onStateChanged(true)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    isListening = false
                    onStateChanged(false)
                }

                override fun onError(error: Int) {
                    isListening = false
                    onStateChanged(false)
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Kuch sunai nahi diya, Sir — dubara bolein."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Voice timeout, Sir."
                        SpeechRecognizer.ERROR_AUDIO -> "Mic busy hai, Sir."
                        else -> "Speech recognition error ($error)"
                    }
                    onError(msg)
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    onStateChanged(false)
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = list?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        onFinalResult(best)
                    } else {
                        onError("Voice clear nahi samjha, Sir.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = list?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        onPartialResult(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val locale = UserPrefsStore.getLanguage(context).speechLocale
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            }
            sr.startListening(intent)
        }
    }

    fun stopDictation() {
        mainHandler.post {
            isListening = false
            onStateChanged(false)
            try {
                recognizer?.stopListening()
            } catch (_: Exception) {}
        }
    }

    fun destroy() {
        mainHandler.post {
            isListening = false
            try {
                recognizer?.destroy()
            } catch (_: Exception) {}
            recognizer = null
        }
    }
}
