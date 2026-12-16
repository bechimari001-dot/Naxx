package com.example.data

import android.content.Context

enum class MaxLanguage(val label: String, val speechLocale: String, val instructionHint: String) {
    HINGLISH(
        "Hinglish",
        "hi-IN",
        "Natural, ultra-fast conversational Hinglish (Hindi written in Roman/English letters mixed with everyday English, e.g., 'Ji Sir, call laga diya hai' or 'Done Sir, gaana chal raha hai'). Never use Devanagari script."
    ),
    HINDI(
        "Hindi",
        "hi-IN",
        "Natural polite conversational Hindi written in clear Roman Hinglish/Hindi style suitable for real-time voice chat, always addressing the user as Sir."
    ),
    BANGLA(
        "Bangla",
        "bn-IN",
        "Natural, warm conversational Bengali/Banglish mixed with simple English, always addressing the user respectfully as Sir (e.g., 'Ji Sir, kaaj hoye geche')."
    ),
    ENGLISH(
        "English",
        "en-IN",
        "Crisp, fast, loyal conversational English, always addressing the user respectfully as Sir."
    );

    fun next(): MaxLanguage {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class MaxThemeStyle(val label: String, val isDark: Boolean) {
    LIGHT("Pearl Light", false),
    DARK("Midnight Dark", true),
    NEON("Cyber Neon", true),
    PURPLE("Cosmic Purple", true);

    fun next(): MaxThemeStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class MaxVoiceProfile(val label: String, val apiVoiceName: String, val ttsPitch: Float) {
    JARVIS_PUCK("Jarvis (Puck)", "Puck", 1.0f),
    DEEP_CHARON("Deep (Charon)", "Charon", 0.86f),
    CRISP_FENRIR("Crisp (Fenrir)", "Fenrir", 0.94f),
    WARM_AOEDE("Warm (Aoede)", "Aoede", 1.08f),
    SOFT_KORE("Soft (Kore)", "Kore", 1.12f)
}

enum class MaxVoiceMood(val label: String, val promptHint: String, val ttsRate: Float) {
    ULTRA_FAST("Ultra-Fast", "Speak super crisp, punchy, and energetic at maximum speed.", 1.18f),
    FRIENDLY("Friendly", "Speak warmly like a loyal best friend and trusted right-hand assistant.", 1.02f),
    CALM("Calm", "Speak softly, calmly, and thoughtfully.", 0.92f),
    ENERGETIC("Energetic", "Speak with high energy, enthusiasm, and confidence.", 1.10f)
}

object UserPrefsStore {
    private const val PREFS_NAME = "max_user_prefs"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_LANGUAGE = "language_mode"
    private const val KEY_DARK_THEME = "dark_theme"
    private const val KEY_THEME_STYLE = "theme_style"
    private const val KEY_VOICE_PROFILE = "voice_profile"
    private const val KEY_VOICE_MOOD = "voice_mood"
    private const val KEY_WAKE_SENSITIVITY = "wake_sensitivity"
    private const val KEY_AUTO_CONVO_GUARD = "auto_convo_guard"
    private const val KEY_INSTANT_BARGE_IN = "instant_barge_in"
    private const val KEY_CALLER_ANNOUNCER = "caller_announcer"
    private const val KEY_FLOATING_BUBBLE = "floating_bubble_enabled"
    private const val KEY_FLOATING_CAPTIONS = "floating_captions_enabled"
    private const val KEY_EDGE_GLOW = "edge_glow_enabled"
    private const val KEY_FLOATING_X = "floating_bubble_x"
    private const val KEY_FLOATING_Y = "floating_bubble_y"
    private const val KEY_THINKING_DRAG_X = "thinking_drag_x"
    private const val KEY_THINKING_DRAG_Y = "thinking_drag_y"
    private const val KEY_MANUAL_CITY = "manual_weather_city"
    private const val KEY_SOS_1 = "sos_contact_1"
    private const val KEY_SOS_2 = "sos_contact_2"
    private const val KEY_WA_AUTO_REPLY = "whatsapp_auto_reply_enabled"
    private const val KEY_WA_AUTO_REPLY_IMPORTANT_ONLY = "whatsapp_auto_reply_important_only"
    private const val KEY_USER_INTRO = "user_introduction_text"
    private const val KEY_POST_CALL_MEMORY = "post_call_memory_enabled"
    private const val KEY_PROACTIVE_HABITS = "proactive_habits_enabled"
    private const val KEY_SINGLE_TURN_QUIET = "single_turn_auto_quiet"
    private const val KEY_MORNING_NIGHT_BRIEFING = "morning_night_briefing_enabled"
    private const val KEY_SCAM_GUARD = "scam_guard_enabled"
    private const val KEY_GEOFENCE_ENABLED = "geofence_triggers_enabled"
    private const val KEY_EARBUDS_WAKE = "earbuds_instant_wake_enabled"

    fun getUserName(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_USER_NAME, "Sir")?.trim().orEmpty()
        return if (raw.isBlank() || raw.equals("Boss", ignoreCase = true)) "Sir" else raw
    }

    fun setUserName(context: Context, name: String) {
        val cleaned = name.trim().ifBlank { "Sir" }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_USER_NAME, cleaned).apply()
    }

    fun getLanguage(context: Context): MaxLanguage {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LANGUAGE, MaxLanguage.HINGLISH.name)
        return MaxLanguage.entries.firstOrNull { it.name == raw } ?: MaxLanguage.HINGLISH
    }

    fun setLanguage(context: Context, language: MaxLanguage) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANGUAGE, language.name).apply()
    }

    fun getThemeStyle(context: Context): MaxThemeStyle {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_THEME_STYLE, null)
        if (raw != null) {
            MaxThemeStyle.entries.firstOrNull { it.name == raw }?.let { return it }
        }
        return if (prefs.getBoolean(KEY_DARK_THEME, false)) MaxThemeStyle.DARK else MaxThemeStyle.LIGHT
    }

    fun setThemeStyle(context: Context, style: MaxThemeStyle) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_STYLE, style.name)
            .putBoolean(KEY_DARK_THEME, style.isDark)
            .apply()
    }

    fun isDarkTheme(context: Context): Boolean = getThemeStyle(context).isDark

    fun setDarkTheme(context: Context, isDark: Boolean) {
        setThemeStyle(context, if (isDark) MaxThemeStyle.DARK else MaxThemeStyle.LIGHT)
    }

    fun getVoiceProfile(context: Context): MaxVoiceProfile {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_VOICE_PROFILE, MaxVoiceProfile.JARVIS_PUCK.name)
        return MaxVoiceProfile.entries.firstOrNull { it.name == raw } ?: MaxVoiceProfile.JARVIS_PUCK
    }

    fun setVoiceProfile(context: Context, profile: MaxVoiceProfile) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_VOICE_PROFILE, profile.name).apply()
    }

    fun getVoiceMood(context: Context): MaxVoiceMood {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_VOICE_MOOD, MaxVoiceMood.ULTRA_FAST.name)
        return MaxVoiceMood.entries.firstOrNull { it.name == raw } ?: MaxVoiceMood.ULTRA_FAST
    }

    fun setVoiceMood(context: Context, mood: MaxVoiceMood) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_VOICE_MOOD, mood.name).apply()
    }

    fun getWakeWordSensitivity(context: Context): Float {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_WAKE_SENSITIVITY, 0.65f).coerceIn(0.2f, 1.0f)
    }

    fun setWakeWordSensitivity(context: Context, sensitivity: Float) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putFloat(KEY_WAKE_SENSITIVITY, sensitivity.coerceIn(0.2f, 1.0f)).apply()
    }

    fun isAutoConversationGuardEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_AUTO_CONVO_GUARD, true)
    }

    fun setAutoConversationGuardEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_CONVO_GUARD, enabled).apply()
    }

    fun isInstantBargeInEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_INSTANT_BARGE_IN, true)
    }

    fun setInstantBargeInEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_INSTANT_BARGE_IN, enabled).apply()
    }

    fun isCallerAnnouncerEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_CALLER_ANNOUNCER, true)
    }

    fun setCallerAnnouncerEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CALLER_ANNOUNCER, enabled).apply()
    }

    fun isFloatingBubbleEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_FLOATING_BUBBLE, true)
    }

    fun setFloatingBubbleEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FLOATING_BUBBLE, enabled).apply()
    }

    fun isFloatingCaptionsEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_FLOATING_CAPTIONS, true)
    }

    fun setFloatingCaptionsEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FLOATING_CAPTIONS, enabled).apply()
    }

    fun isEdgeGlowEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_EDGE_GLOW, true)
    }

    fun setEdgeGlowEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_EDGE_GLOW, enabled).apply()
    }

    fun getFloatingPosition(context: Context, defaultX: Int, defaultY: Int): Pair<Int, Int> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val x = prefs.getInt(KEY_FLOATING_X, defaultX)
        val y = prefs.getInt(KEY_FLOATING_Y, defaultY)
        return x to y
    }

    fun saveFloatingPosition(context: Context, x: Int, y: Int) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_FLOATING_X, x).putInt(KEY_FLOATING_Y, y).apply()
    }

    fun getThinkingDragOffset(context: Context): Pair<Float, Float> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_THINKING_DRAG_X, 0f) to prefs.getFloat(KEY_THINKING_DRAG_Y, 0f)
    }

    fun saveThinkingDragOffset(context: Context, dx: Float, dy: Float) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putFloat(KEY_THINKING_DRAG_X, dx).putFloat(KEY_THINKING_DRAG_Y, dy).apply()
    }

    fun getManualCity(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MANUAL_CITY, "")?.trim().orEmpty()
    }

    fun setManualCity(context: Context, city: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_MANUAL_CITY, city.trim()).apply()
    }

    fun getSosContacts(context: Context): Pair<String, String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val c1 = prefs.getString(KEY_SOS_1, "")?.trim().orEmpty()
        val c2 = prefs.getString(KEY_SOS_2, "")?.trim().orEmpty()
        return c1 to c2
    }

    fun setSosContacts(context: Context, contact1: String, contact2: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOS_1, contact1.trim())
            .putString(KEY_SOS_2, contact2.trim())
            .apply()
    }

    fun isWhatsAppAutoReplyEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_WA_AUTO_REPLY, true)
    }

    fun setWhatsAppAutoReplyEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_WA_AUTO_REPLY, enabled).apply()
    }

    fun isWhatsAppImportantOnly(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_WA_AUTO_REPLY_IMPORTANT_ONLY, false)
    }

    fun setWhatsAppImportantOnly(context: Context, importantOnly: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_WA_AUTO_REPLY_IMPORTANT_ONLY, importantOnly).apply()
    }

    fun getUserIntroduction(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_USER_INTRO, "")?.trim().orEmpty()
        if (saved.isNotBlank()) return saved
        val owner = getUserName(context)
        return "Namaste, main $owner ka AI assistant Max bol raha hoon. $owner abhi kaam par busy hain — aapka message note kar liya hai, kaam se free hote hi woh aapko reply karenge."
    }

    fun setUserIntroduction(context: Context, intro: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_USER_INTRO, intro.trim()).apply()
    }

    fun isPostCallMemoryEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_POST_CALL_MEMORY, true)
    }

    fun setPostCallMemoryEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_POST_CALL_MEMORY, enabled).apply()
    }

    fun isProactiveHabitEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_PROACTIVE_HABITS, true)
    }

    fun setProactiveHabitEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PROACTIVE_HABITS, enabled).apply()
    }

    fun isSingleTurnAutoQuietEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_SINGLE_TURN_QUIET, true)
    }

    fun setSingleTurnAutoQuietEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SINGLE_TURN_QUIET, enabled).apply()
    }

    fun isMorningNightBriefingEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_MORNING_NIGHT_BRIEFING, true)
    }

    fun setMorningNightBriefingEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_MORNING_NIGHT_BRIEFING, enabled).apply()
    }

    fun isScamGuardEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_SCAM_GUARD, true)
    }

    fun setScamGuardEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SCAM_GUARD, enabled).apply()
    }

    fun isGeoFenceEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_GEOFENCE_ENABLED, true)
    }

    fun setGeoFenceEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_GEOFENCE_ENABLED, enabled).apply()
    }

    fun isEarbudsWakeEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_EARBUDS_WAKE, true)
    }

    fun setEarbudsWakeEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_EARBUDS_WAKE, enabled).apply()
    }
}
