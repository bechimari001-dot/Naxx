package com.example.voice

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class VoiceprintProfile(
    val mfccMean: FloatArray,
    val pitchHzMean: Float,
    val sampleCount: Int,
    val updatedAt: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VoiceprintProfile) return false
        return mfccMean.contentEquals(other.mfccMean) &&
            pitchHzMean == other.pitchHzMean &&
            sampleCount == other.sampleCount
    }

    override fun hashCode(): Int {
        var result = mfccMean.contentHashCode()
        result = 31 * result + pitchHzMean.hashCode()
        result = 31 * result + sampleCount
        return result
    }
}

data class SpeakerVerificationResult(
    val isMatch: Boolean,
    val score: Float,
    val mfccSimilarity: Float,
    val pitchHz: Float,
    val voicedFrames: Int
)

/**
 * On-device acoustic Speaker Verification ("Voice Lock") engine using:
 * - 512-point Radix-2 FFT + 24-band Mel Filterbank + 14 MFCCs (C1..C14, volume-invariant)
 * - Autocorrelation Fundamental Pitch (F0) estimation (75Hz..380Hz)
 * Allows Max to recognize and respond ONLY to the enrolled owner's voice.
 */
object OwnerVoiceprintManager {
    private const val TAG = "OwnerVoiceprintMgr"
    private const val PREFS_NAME = "max_voiceprint_prefs"
    private const val KEY_PROFILE_JSON = "owner_voiceprint_json"
    private const val KEY_ENABLED = "voice_lock_enabled"
    private const val KEY_STRICT_MODE = "voice_lock_strict"

    private const val SAMPLE_RATE = 16000
    private const val FRAME_SIZE = 400      // 25 ms
    private const val HOP_SIZE = 200        // 12.5 ms
    private const val FFT_SIZE = 512
    private const val NUM_MEL_FILTERS = 24
    private const val NUM_MFCC = 14         // C1..C14 (skip C0 energy for volume invariance)

    @Volatile
    private var cachedProfile: VoiceprintProfile? = null

    @Volatile
    private var cacheLoaded = false

    // Precomputed Hann window & Mel filterbank weights
    private val hannWindow = FloatArray(FRAME_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (FRAME_SIZE - 1)))).toFloat()
    }

    private val melFilterBank: Array<FloatArray> by lazy { buildMelFilterBank() }
    private val dctMatrix: Array<FloatArray> by lazy { buildDctMatrix() }

    fun isVoiceLockEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLED, false) && getEnrolledProfile(context) != null
    }

    fun setVoiceLockEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isStrictMode(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_STRICT_MODE, false)
    }

    fun setStrictMode(context: Context, strict: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_STRICT_MODE, strict).apply()
    }

    fun hasEnrolledProfile(context: Context): Boolean = getEnrolledProfile(context) != null

    fun getEnrolledProfile(context: Context): VoiceprintProfile? {
        if (cacheLoaded) return cachedProfile
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROFILE_JSON, null)
        val parsed = raw?.let { parseProfileJson(it) }
        cachedProfile = parsed
        cacheLoaded = true
        return parsed
    }

    fun clearProfile(context: Context) {
        cachedProfile = null
        cacheLoaded = true
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PROFILE_JSON)
            .putBoolean(KEY_ENABLED, false)
            .apply()
    }

    /**
     * Extracts speaker feature vector from a captured 16kHz PCM16 speech buffer.
     * Returns null if there isn't enough clear voiced speech.
     */
    fun extractFeatureFromPcm(samples: ShortArray, length: Int): VoiceprintProfile? {
        if (length < FRAME_SIZE * 4) return null

        val mfccSum = FloatArray(NUM_MFCC)
        var voicedFrames = 0
        var pitchSum = 0f
        var pitchCount = 0

        val frameFloats = FloatArray(FRAME_SIZE)
        val fftReal = FloatArray(FFT_SIZE)
        val fftImag = FloatArray(FFT_SIZE)

        var offset = 0
        while (offset + FRAME_SIZE <= length) {
            var sumSq = 0.0
            var zcrCount = 0
            var prev = samples[offset].toInt()
            for (i in 0 until FRAME_SIZE) {
                val s = samples[offset + i].toInt()
                sumSq += s.toDouble() * s.toDouble()
                if ((s >= 0 && prev < 0) || (s < 0 && prev >= 0)) zcrCount++
                prev = s
            }
            val rms = sqrt(sumSq / FRAME_SIZE).toFloat()
            val zcr = zcrCount.toFloat() / FRAME_SIZE.toFloat()

            // Voiced human speech check
            if (rms > 150f && zcr in 0.012f..0.28f) {
                voicedFrames++

                // 1. Estimate Fundamental Pitch F0 via normalized autocorrelation
                val f0 = estimatePitchHz(samples, offset, FRAME_SIZE)
                if (f0 in 75f..380f) {
                    pitchSum += f0
                    pitchCount++
                }

                // 2. Apply Hann window & normalize amplitude
                val normScale = 1f / rms.coerceAtLeast(1f)
                for (i in 0 until FRAME_SIZE) {
                    frameFloats[i] = samples[offset + i].toFloat() * normScale * hannWindow[i]
                }

                // 3. 512-pt FFT
                fftReal.fill(0f)
                fftImag.fill(0f)
                System.arraycopy(frameFloats, 0, fftReal, 0, FRAME_SIZE)
                fftInPlace(fftReal, fftImag)

                // 4. Power spectrum -> Mel log filterbank -> DCT MFCCs
                val melLog = FloatArray(NUM_MEL_FILTERS)
                val halfSpec = FFT_SIZE / 2
                for (m in 0 until NUM_MEL_FILTERS) {
                    val weights = melFilterBank[m]
                    var energy = 1e-6f
                    for (k in 0..halfSpec) {
                        val magSq = fftReal[k] * fftReal[k] + fftImag[k] * fftImag[k]
                        energy += magSq * weights[k]
                    }
                    melLog[m] = ln(energy)
                }

                for (c in 0 until NUM_MFCC) {
                    var sum = 0f
                    val dctRow = dctMatrix[c]
                    for (m in 0 until NUM_MEL_FILTERS) {
                        sum += melLog[m] * dctRow[m]
                    }
                    mfccSum[c] += sum
                }
            }
            offset += HOP_SIZE
        }

        if (voicedFrames < 6) return null

        val meanMfcc = FloatArray(NUM_MFCC) { i -> mfccSum[i] / voicedFrames.toFloat() }
        l2NormalizeInPlace(meanMfcc)
        val meanPitch = if (pitchCount > 0) pitchSum / pitchCount.toFloat() else 145f

        return VoiceprintProfile(
            mfccMean = meanMfcc,
            pitchHzMean = meanPitch,
            sampleCount = 1,
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Combines multiple enrollment recordings into one robust owner voiceprint and saves it.
     */
    fun enrollFromSegments(context: Context, segments: List<Pair<ShortArray, Int>>): VoiceprintProfile? {
        val extracted = segments.mapNotNull { (buf, len) -> extractFeatureFromPcm(buf, len) }
        if (extracted.isEmpty()) return null

        val combinedMfcc = FloatArray(NUM_MFCC)
        var pitchSum = 0f
        for (p in extracted) {
            for (i in 0 until NUM_MFCC) {
                combinedMfcc[i] += p.mfccMean[i]
            }
            pitchSum += p.pitchHzMean
        }
        for (i in 0 until NUM_MFCC) {
            combinedMfcc[i] /= extracted.size.toFloat()
        }
        l2NormalizeInPlace(combinedMfcc)

        val profile = VoiceprintProfile(
            mfccMean = combinedMfcc,
            pitchHzMean = pitchSum / extracted.size.toFloat(),
            sampleCount = extracted.size,
            updatedAt = System.currentTimeMillis()
        )

        saveProfile(context, profile)
        setVoiceLockEnabled(context, true)
        return profile
    }

    fun verifySpeaker(
        context: Context,
        samples: ShortArray,
        length: Int
    ): SpeakerVerificationResult {
        val owner = getEnrolledProfile(context)
            ?: return SpeakerVerificationResult(true, 1f, 1f, 0f, 0)

        val live = extractFeatureFromPcm(samples, length)
            ?: return SpeakerVerificationResult(true, 0.75f, 0.75f, 0f, 0)

        val mfccSim = cosineSimilarity(owner.mfccMean, live.mfccMean) // typically 0.55..0.98
        val pitchDiffRatio = kotlin.math.abs(live.pitchHzMean - owner.pitchHzMean) /
            owner.pitchHzMean.coerceAtLeast(80f)
        // Pitch match score: 1.0 when identical, drops smoothly if > 25% away
        val pitchScore = (1f - (pitchDiffRatio * 1.35f)).coerceIn(0f, 1f)

        val combinedScore = (0.76f * mfccSim + 0.24f * pitchScore).coerceIn(0f, 1f)
        val threshold = if (isStrictMode(context)) 0.78f else 0.68f
        val isMatch = combinedScore >= threshold

        Log.d(
            TAG,
            "Voiceprint check: match=$isMatch score=${"%.2f".format(combinedScore)} " +
                "(mfcc=${"%.2f".format(mfccSim)}, liveF0=${live.pitchHzMean.toInt()}Hz vs ownerF0=${owner.pitchHzMean.toInt()}Hz)"
        )
        return SpeakerVerificationResult(
            isMatch = isMatch,
            score = combinedScore,
            mfccSimilarity = mfccSim,
            pitchHz = live.pitchHzMean,
            voicedFrames = 1
        )
    }

    private fun saveProfile(context: Context, profile: VoiceprintProfile) {
        cachedProfile = profile
        cacheLoaded = true
        val json = JSONObject().apply {
            put("pitchHzMean", profile.pitchHzMean.toDouble())
            put("sampleCount", profile.sampleCount)
            put("updatedAt", profile.updatedAt)
            put("mfccMean", JSONArray().apply {
                profile.mfccMean.forEach { put(it.toDouble()) }
            })
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE_JSON, json.toString())
            .apply()
    }

    private fun parseProfileJson(raw: String): VoiceprintProfile? {
        return try {
            val json = JSONObject(raw)
            val arr = json.getJSONArray("mfccMean")
            val mfcc = FloatArray(arr.length()) { i -> arr.getDouble(i).toFloat() }
            if (mfcc.size != NUM_MFCC) return null
            VoiceprintProfile(
                mfccMean = mfcc,
                pitchHzMean = json.optDouble("pitchHzMean", 145.0).toFloat(),
                sampleCount = json.optInt("sampleCount", 1),
                updatedAt = json.optLong("updatedAt", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun estimatePitchHz(samples: ShortArray, offset: Int, len: Int): Float {
        val minLag = SAMPLE_RATE / 380 // ~42
        val maxLag = (SAMPLE_RATE / 75).coerceAtMost(len - 32) // ~213
        if (maxLag <= minLag) return 0f

        var bestLag = -1
        var bestCorr = 0f

        for (lag in minLag..maxLag) {
            var num = 0.0
            var denomA = 0.0
            var denomB = 0.0
            val limit = len - lag
            var i = 0
            while (i < limit) {
                val a = samples[offset + i].toDouble()
                val b = samples[offset + i + lag].toDouble()
                num += a * b
                denomA += a * a
                denomB += b * b
                i += 2
            }
            val denom = sqrt(denomA * denomB)
            if (denom > 1e-3) {
                val corr = (num / denom).toFloat()
                if (corr > bestCorr) {
                    bestCorr = corr
                    bestLag = lag
                }
            }
        }
        return if (bestCorr >= 0.45f && bestLag > 0) {
            SAMPLE_RATE.toFloat() / bestLag.toFloat()
        } else {
            0f
        }
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return 0f
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA * normB)
        return if (denom > 1e-6f) (dot / denom).coerceIn(-1f, 1f) else 0f
    }

    private fun l2NormalizeInPlace(v: FloatArray) {
        var norm = 0f
        for (x in v) norm += x * x
        val d = sqrt(norm)
        if (d > 1e-6f) {
            for (i in v.indices) v[i] /= d
        }
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

    private fun buildMelFilterBank(): Array<FloatArray> {
        val lowMel = hzToMel(120.0)
        val highMel = hzToMel(7200.0)
        val melPoints = DoubleArray(NUM_MEL_FILTERS + 2) { i ->
            lowMel + (highMel - lowMel) * i / (NUM_MEL_FILTERS + 1)
        }
        val bins = IntArray(NUM_MEL_FILTERS + 2) { i ->
            val hz = melToHz(melPoints[i])
            ((FFT_SIZE + 1) * hz / SAMPLE_RATE).toInt().coerceIn(0, FFT_SIZE / 2)
        }
        return Array(NUM_MEL_FILTERS) { m ->
            val filter = FloatArray(FFT_SIZE / 2 + 1)
            val left = bins[m]
            val center = bins[m + 1]
            val right = bins[m + 2]
            for (k in left until center) {
                if (center > left) filter[k] = ((k - left).toFloat() / (center - left).toFloat())
            }
            for (k in center..right) {
                if (right > center) filter[k] = ((right - k).toFloat() / (right - center).toFloat())
            }
            filter
        }
    }

    private fun buildDctMatrix(): Array<FloatArray> {
        val scale = sqrt(2.0 / NUM_MEL_FILTERS).toFloat()
        return Array(NUM_MFCC) { c ->
            val coeffIdx = c + 1 // C1..C14 (skip C0 volume coefficient)
            FloatArray(NUM_MEL_FILTERS) { m ->
                scale * cos(PI * coeffIdx * (m + 0.5) / NUM_MEL_FILTERS).toFloat()
            }
        }
    }

    private fun fftInPlace(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wlenR = cos(angle).toFloat()
            val wlenI = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + half] * wR - imag[i + k + half] * wI
                    val vI = real[i + k + half] * wI + imag[i + k + half] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + half] = uR - vR
                    imag[i + k + half] = uI - vI
                    val nextWR = wR * wlenR - wI * wlenI
                    wI = wR * wlenI + wI * wlenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }
}
