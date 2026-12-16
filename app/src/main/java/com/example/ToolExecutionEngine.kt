package com.example

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.app.ActivityCompat
import com.example.accessibility.MaxAccessibilityService
import com.example.data.MaxRepository
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object ToolExecutionEngine {
    private const val TAG = "ToolExecutionEngine"
    private val mainHandler = Handler(Looper.getMainLooper())

    private val fastHttpClient = OkHttpClient.Builder()
        .connectTimeout(2000, TimeUnit.MILLISECONDS)
        .readTimeout(2000, TimeUnit.MILLISECONDS)
        .build()

    private val commonAppPackages = mapOf(
        "youtube" to "com.google.android.youtube",
        "youtube music" to "com.google.android.apps.youtube.music",
        "whatsapp" to "com.whatsapp",
        "instagram" to "com.instagram.android",
        "chrome" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "spotify" to "com.spotify.music",
        "netflix" to "com.netflix.mediaclient",
        "swiggy" to "in.swiggy.android",
        "zomato" to "com.application.zomato",
        "play store" to "com.android.vending",
        "messages" to "com.google.android.apps.messaging",
        "phone" to "com.google.android.dialer"
    )

    fun openApp(context: Context, nameOrPackage: String): String {
        val query = nameOrPackage.trim()
        if (query.isEmpty()) return "No app name was provided."

        if (query.equals("settings", ignoreCase = true)) {
            return try {
                val settingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(settingsIntent)
                MaxRepository.logActivityAsync(context, "Opened Settings", "Launched device Settings", "App")
                "Opened Settings."
            } catch (e: Exception) {
                "Failed to open Settings: ${e.message}"
            }
        }

        val pm = context.packageManager
        var intent: Intent? = pm.getLaunchIntentForPackage(query)

        if (intent == null) {
            val mappedPackage = commonAppPackages[query.lowercase()]
            if (mappedPackage != null) {
                intent = pm.getLaunchIntentForPackage(mappedPackage)
            }
        }

        if (intent == null) {
            try {
                val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolvedApps = pm.queryIntentActivities(mainIntent, 0)
                val exactMatch = resolvedApps.firstOrNull {
                    it.loadLabel(pm).toString().equals(query, ignoreCase = true)
                }
                val partialMatch = exactMatch ?: resolvedApps.firstOrNull {
                    it.loadLabel(pm).toString().contains(query, ignoreCase = true) ||
                        it.activityInfo.packageName.contains(query, ignoreCase = true)
                }
                if (partialMatch != null) {
                    intent = pm.getLaunchIntentForPackage(partialMatch.activityInfo.packageName)
                        ?: Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_LAUNCHER)
                            component = ComponentName(
                                partialMatch.activityInfo.packageName,
                                partialMatch.activityInfo.name
                            )
                        }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed querying installed launcher apps", e)
            }
        }

        return if (intent != null) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                context.startActivity(intent)
                MaxRepository.logActivityAsync(context, "Launched $query", "Opened $query application", "App")
                "Launched $query."
            } catch (e: Exception) {
                Log.e(TAG, "Failed launching $query", e)
                "Could not launch '$query': ${e.message}"
            }
        } else {
            "Could not find installed app named '$query'."
        }
    }

    fun navigateToLocation(
        context: Context,
        destination: String,
        travelMode: String = "driving"
    ): String {
        val cleanDest = destination.trim()
        if (cleanDest.isEmpty()) return "Missing destination location."

        val modeCode = when (travelMode.lowercase()) {
            "walking", "walk" -> "w"
            "bicycling", "bike", "cycle" -> "b"
            "two_wheeler", "two-wheeler", "motorcycle" -> "l"
            else -> "d"
        }

        return try {
            val navUri = Uri.parse("google.navigation:q=${Uri.encode(cleanDest)}&mode=$modeCode")
            val navIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val pm = context.packageManager
            if (navIntent.resolveActivity(pm) != null) {
                context.startActivity(navIntent)
            } else {
                val geoIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(cleanDest)}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(geoIntent)
            }

            MaxAccessibilityService.instance?.runWithRetries(listOf(800L, 1600L, 2600L)) {
                MaxAccessibilityService.instance?.clickElementByText("Start") == true
            }

            MaxRepository.logActivityAsync(
                context,
                "Navigation Started",
                "Route to $cleanDest ($travelMode)",
                "Navigation"
            )
            "Started navigation to $cleanDest, Sir."
        } catch (e: Exception) {
            Log.e(TAG, "Failed launching navigation", e)
            "Could not start navigation to $cleanDest: ${e.message}"
        }
    }

    private fun fetchTopYouTubeVideoId(query: String): String? {
        return try {
            val encoded = Uri.encode(query)
            val request = Request.Builder()
                .url("https://www.youtube.com/results?search_query=$encoded")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                )
                .build()
            fastHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val html = resp.body?.string().orEmpty()
                val regex = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
                regex.find(html)?.groupValues?.getOrNull(1)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Direct YouTube videoId resolution skipped: ${e.message}")
            null
        }
    }

    fun playMusicOrVideo(
        context: Context,
        rawQuery: String,
        appName: String = "youtube"
    ): String {
        var resolvedQuery = rawQuery.trim()
        if (resolvedQuery.isBlank() ||
            resolvedQuery.contains("favorite", ignoreCase = true) ||
            resolvedQuery.contains("favourite", ignoreCase = true) ||
            resolvedQuery.contains("pasand", ignoreCase = true) ||
            resolvedQuery.equals("song", ignoreCase = true) ||
            resolvedQuery.equals("music", ignoreCase = true) ||
            resolvedQuery.equals("gana", ignoreCase = true)
        ) {
            val savedSong = runBlocking {
                MaxRepository.getMemoriesSnapshot(context).firstOrNull {
                    it.category.contains("Music", ignoreCase = true) ||
                        it.content.contains("song", ignoreCase = true) ||
                        it.content.contains("gana", ignoreCase = true) ||
                        it.content.contains("music", ignoreCase = true) ||
                        it.content.contains("favorite", ignoreCase = true)
                }?.content
            }
            if (!savedSong.isNullOrBlank()) {
                resolvedQuery = savedSong
            } else if (resolvedQuery.isBlank() ||
                resolvedQuery.equals("song", ignoreCase = true) ||
                resolvedQuery.equals("music", ignoreCase = true) ||
                resolvedQuery.equals("gana", ignoreCase = true)
            ) {
                resolvedQuery = "trending hindi songs"
            }
        }

        return try {
            val encoded = Uri.encode(resolvedQuery)
            val pm = context.packageManager

            if (appName.contains("spotify", ignoreCase = true)) {
                val spotifyIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:$encoded")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (spotifyIntent.resolveActivity(pm) != null) {
                    context.startActivity(spotifyIntent)
                    MaxAccessibilityService.instance?.runWithRetries(listOf(900L, 1800L)) {
                        MaxAccessibilityService.instance?.clickElementByText("Play") == true
                    }
                    MaxRepository.logActivityAsync(context, "Playing on Spotify", resolvedQuery, "Music")
                    return "Playing '$resolvedQuery' on Spotify, Sir."
                }
            }

            val directVideoId = fetchTopYouTubeVideoId(resolvedQuery)
            val targetUrl = if (!directVideoId.isNullOrBlank()) {
                "https://www.youtube.com/watch?v=$directVideoId"
            } else {
                "https://www.youtube.com/results?search_query=$encoded"
            }

            val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                setPackage("com.google.android.youtube")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (ytIntent.resolveActivity(pm) != null) {
                context.startActivity(ytIntent)
            } else {
                val webYtIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(webYtIntent)
            }

            if (directVideoId.isNullOrBlank()) {
                MaxAccessibilityService.instance?.runWithRetries(listOf(800L, 1600L, 2500L)) {
                    MaxAccessibilityService.instance?.clickFirstVideoResultInYouTube() == true
                }
            }

            MaxRepository.logActivityAsync(
                context,
                "Playing Media",
                "Started '$resolvedQuery' on YouTube",
                "Music"
            )
            "Playing '$resolvedQuery' on YouTube, Sir."
        } catch (e: Exception) {
            Log.e(TAG, "Failed playing media", e)
            "Failed to play '$resolvedQuery': ${e.message}"
        }
    }

    fun searchWebOrOrder(
        context: Context,
        query: String,
        platform: String = "google"
    ): String {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return "Missing search query."

        return try {
            val url = when {
                platform.contains("swiggy", ignoreCase = true) ->
                    "https://www.swiggy.com/search?query=${Uri.encode(cleanQuery)}"
                platform.contains("zomato", ignoreCase = true) ->
                    "https://www.zomato.com/search?q=${Uri.encode(cleanQuery)}"
                platform.contains("iss", ignoreCase = true) || cleanQuery.contains("space station", ignoreCase = true) ->
                    "https://www.google.com/search?q=international+space+station+live+tracker"
                else ->
                    "https://www.google.com/search?q=${Uri.encode(cleanQuery)}"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            MaxRepository.logActivityAsync(
                context,
                "Web Action (${platform.uppercase()})",
                cleanQuery,
                "App"
            )
            "Opened $platform for '$cleanQuery', Sir."
        } catch (e: Exception) {
            "Failed to search web for '$cleanQuery': ${e.message}"
        }
    }

    fun saveMemory(context: Context, fact: String, category: String = "General"): String {
        val cleaned = fact.trim()
        if (cleaned.isEmpty()) return "Nothing to remember."
        MaxRepository.saveMemoryAsync(context, category.ifBlank { "General" }, cleaned)
        return "Saved in Recall Core memory ($category), Sir: $cleaned"
    }

    fun recallMemories(context: Context, query: String = ""): String {
        val all = runBlocking { MaxRepository.getMemoriesSnapshot(context) }
        if (all.isEmpty()) return "Memory Core is currently empty, Sir."
        val filtered = if (query.isBlank()) {
            all.take(15)
        } else {
            all.filter {
                it.content.contains(query, ignoreCase = true) ||
                    it.category.contains(query, ignoreCase = true)
            }.ifEmpty { all.take(10) }
        }
        return filtered.joinToString("\n") { "- [${it.category}] ${it.content}" }
    }

    fun automateScreenUi(
        context: Context,
        action: String,
        targetText: String = "",
        inputText: String = ""
    ): String {
        val svc = MaxAccessibilityService.instance
        if (svc == null) {
            return if (MaxAccessibilityService.isEnabled(context)) {
                "Accessibility service system se reconnect ho rahi hai, Sir — ek baar Settings me Accessibility off/on karein."
            } else {
                "Accessibility service OFF hai, Sir. Settings me Accessibility enable karein."
            }
        }

        return when (action.lowercase()) {
            "click", "tap" -> {
                val ok = svc.clickElementByText(targetText)
                if (ok) {
                    MaxRepository.logActivityAsync(context, "UI Tap", "Tapped '$targetText'", "UI")
                    "Tapped '$targetText', Sir."
                } else {
                    "Could not find '$targetText' on screen."
                }
            }
            "type", "input" -> {
                val ok = svc.typeTextInFocusedOrEditField(inputText)
                if (ok) {
                    MaxRepository.logActivityAsync(context, "UI Input", "Typed '$inputText'", "UI")
                    "Typed '$inputText', Sir."
                } else {
                    "No editable input box found."
                }
            }
            "swipe_up", "next_reel", "scroll_down", "scroll" -> {
                val ok = svc.swipeScreenDirection("up") || svc.scrollScreen(true)
                if (ok) "Upar scroll kar diya hai, Sir." else "Cannot scroll further."
            }
            "swipe_down", "prev_reel", "scroll_up" -> {
                val ok = svc.swipeScreenDirection("down") || svc.scrollScreen(false)
                if (ok) "Niche scroll kar diya hai, Sir." else "Cannot scroll further up."
            }
            "swipe_left", "left", "slide_left" -> {
                if (svc.swipeScreenDirection("left")) "Left slide kar diya hai, Sir." else "Could not swipe left."
            }
            "swipe_right", "right", "slide_right" -> {
                if (svc.swipeScreenDirection("right")) "Right slide kar diya hai, Sir." else "Could not swipe right."
            }
            "screenshot", "capture" -> {
                if (svc.takeDeviceScreenshot()) {
                    MaxRepository.logActivityAsync(context, "Screenshot Captured", "Took device screenshot", "UI")
                    "Screenshot le liya hai, Sir."
                } else {
                    "Screenshot Android 9+ par available hai, Sir."
                }
            }
            "lock", "lock_screen" -> {
                if (svc.lockDeviceScreen()) {
                    MaxRepository.logActivityAsync(context, "Screen Locked", "Locked device screen", "UI")
                    "Phone lock kar diya hai, Sir."
                } else {
                    "Lock screen Android 9+ par available hai, Sir."
                }
            }
            "quick_settings", "control_center" -> {
                svc.openQuickSettingsPanel()
                "Control Center khol diya hai, Sir."
            }
            "notifications" -> {
                svc.openNotificationsPanel()
                "Notifications panel khol diya hai, Sir."
            }
            "recents" -> {
                svc.openRecentsScreen()
                "Recent apps khol diya hai, Sir."
            }
            "back" -> {
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                "Back press kar diya hai, Sir."
            }
            "home" -> {
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                "Home screen par aa gaye hain, Sir."
            }
            "read_screen", "inspect" -> svc.describeVisibleScreen()
            else -> "Unsupported UI action: $action"
        }
    }

    private data class ResolvedContact(
        val displayName: String,
        val phoneNumber: String,
        val score: Int
    )

    private fun computeLevenshteinDistance(lhs: CharSequence, rhs: CharSequence): Int {
        val lhsLength = lhs.length
        val rhsLength = rhs.length
        var cost = IntArray(lhsLength + 1) { it }
        var newCost = IntArray(lhsLength + 1) { 0 }

        for (i in 1..rhsLength) {
            newCost[0] = i
            for (j in 1..lhsLength) {
                val match = if (lhs[j - 1] == rhs[i - 1]) 0 else 1
                newCost[j] = minOf(
                    cost[j] + 1,
                    newCost[j - 1] + 1,
                    cost[j - 1] + match
                )
            }
            val swap = cost
            cost = newCost
            newCost = swap
        }
        return cost[lhsLength]
    }

    private fun resolveContactNumberAndName(context: Context, queryRaw: String): ResolvedContact? {
        val trimmed = queryRaw.trim()
        if (trimmed.isEmpty()) return null

        val rawDigits = trimmed.replace(Regex("[^0-9+]"), "")
        if (rawDigits.replace("+", "").length >= 7) {
            return ResolvedContact(trimmed, rawDigits, 100)
        }

        if (ActivityCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }

        // Clean query from filler words like "ko", "call", "lagao", "karo", "bhai", "ji", etc.
        val cleanedQuery = HinglishTransliterator.toHinglish(trimmed)
            .lowercase()
            .replace(Regex("\\b(ko|call|lagao|karo|bhai|ji|number|pe|par|se|mera|meri)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { trimmed.lowercase() }

        val contactsList = mutableListOf<ResolvedContact>()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (nameIdx >= 0 && numIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameIdx)?.trim().orEmpty()
                        val num = cursor.getString(numIdx)?.trim().orEmpty()
                        if (name.isNotEmpty() && num.isNotEmpty()) {
                            val lowerName = name.lowercase()
                            var matchScore = 0

                            when {
                                lowerName == cleanedQuery -> matchScore = 100
                                lowerName.startsWith(cleanedQuery) -> matchScore = 85
                                lowerName.contains(cleanedQuery) -> matchScore = 70
                                else -> {
                                    // Token distance check (e.g. "asrafu" vs "Ashraf" or "Asraf")
                                    val queryTokens = cleanedQuery.split(" ")
                                    val nameTokens = lowerName.split(" ")
                                    var bestTokenScore = 0
                                    for (qt in queryTokens) {
                                        for (nt in nameTokens) {
                                            if (nt.contains(qt) || qt.contains(nt)) {
                                                bestTokenScore = maxOf(bestTokenScore, 60)
                                            } else {
                                                val dist = computeLevenshteinDistance(qt, nt)
                                                val maxLen = maxOf(qt.length, nt.length)
                                                if (maxLen > 0 && (dist.toFloat() / maxLen) <= 0.45f) {
                                                    bestTokenScore = maxOf(bestTokenScore, 50 + (10 * (maxLen - dist)))
                                                }
                                            }
                                        }
                                    }
                                    matchScore = bestTokenScore
                                }
                            }
                            if (matchScore > 25) {
                                contactsList.add(ResolvedContact(name, num, matchScore))
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed fuzzy contact lookup", e)
        }

        if (contactsList.isEmpty()) return null
        // Sort by match score descending
        contactsList.sortByDescending { it.score }
        return contactsList.first()
    }

    @SuppressLint("MissingPermission")
    fun callContact(context: Context, contactName: String): String {
        val resolved = resolveContactNumberAndName(context, contactName)
        if (resolved == null) {
            return if (ActivityCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                "READ_CONTACTS permission is missing, Sir."
            } else {
                "Contact '$contactName' nahi mila Contacts mein, Sir."
            }
        }

        val dialNumber = resolved.phoneNumber.replace(Regex("[^0-9+*#]"), "")
        val hasCallPermission = ActivityCompat.checkSelfPermission(
            context,
            android.Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCallPermission) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    if (telecom != null) {
                        telecom.placeCall(Uri.fromParts("tel", dialNumber, null), Bundle())
                        MaxRepository.logActivityAsync(
                            context,
                            "Direct Call Placed",
                            "Calling ${resolved.displayName} ($dialNumber)",
                            "Call"
                        )
                        return "Calling ${resolved.displayName} (${resolved.phoneNumber}) right now, Sir."
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "TelecomManager.placeCall fell back to ACTION_CALL: ${e.message}")
                }
            }

            return try {
                val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$dialNumber")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(callIntent)
                MaxRepository.logActivityAsync(
                    context,
                    "Direct Call Placed",
                    "Calling ${resolved.displayName} ($dialNumber)",
                    "Call"
                )
                "Calling ${resolved.displayName} right now, Sir."
            } catch (e: Exception) {
                Log.e(TAG, "ACTION_CALL failed", e)
                "Could not place call to ${resolved.displayName}: ${e.message}"
            }
        } else {
            return try {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialNumber")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                MaxAccessibilityService.instance?.runWithRetries(listOf(600L, 1200L, 2000L)) {
                    MaxAccessibilityService.instance?.clickCallButtonInDialer() == true
                }
                MaxRepository.logActivityAsync(
                    context,
                    "Call Dialed",
                    "Dialing ${resolved.displayName} ($dialNumber)",
                    "Call"
                )
                "Dialing ${resolved.displayName} now, Sir."
            } catch (e: Exception) {
                "Could not call ${resolved.displayName}: ${e.message}"
            }
        }
    }

    private fun formatWhatsAppPhone(rawNumber: String): String {
        val hasPlus = rawNumber.trim().startsWith("+")
        val digits = rawNumber.replace(Regex("[^0-9]"), "")
        return when {
            hasPlus -> digits
            digits.length == 10 -> "91$digits"
            digits.length == 11 && digits.startsWith("0") -> "91${digits.substring(1)}"
            else -> digits
        }
    }

    fun sendWhatsAppMessage(context: Context, contactName: String, message: String): String {
        val resolved = resolveContactNumberAndName(context, contactName)
        val phoneFormatted = resolved?.phoneNumber?.let { formatWhatsAppPhone(it) }.orEmpty()
        val hasPhone = phoneFormatted.length >= 10
        val displayTarget = resolved?.displayName ?: contactName

        return try {
            val url = if (hasPhone) {
                "https://api.whatsapp.com/send?phone=$phoneFormatted&text=${Uri.encode(message)}"
            } else {
                "https://api.whatsapp.com/send?text=${Uri.encode(message)}"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)

            if (hasPhone) {
                MaxAccessibilityService.instance?.runWithRetries(listOf(800L, 1500L, 2400L)) {
                    MaxAccessibilityService.instance?.clickSendButtonInMessagingApp() == true
                }
            }

            MaxRepository.logActivityAsync(
                context,
                "WhatsApp Message",
                "To $displayTarget: $message",
                "Message"
            )
            "WhatsApp message sent to $displayTarget, Sir."
        } catch (e: Exception) {
            Log.e(TAG, "Failed opening WhatsApp", e)
            "Failed to open WhatsApp: ${e.message}"
        }
    }

    fun answerCallAndSpeaker(context: Context): String {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            audioManager?.isSpeakerphoneOn = true

            MaxAccessibilityService.instance?.runWithRetries(listOf(400L, 1000L, 1800L)) {
                MaxAccessibilityService.instance?.clickElementByText("Answer") == true ||
                    MaxAccessibilityService.instance?.clickElementByText("Accept") == true ||
                    MaxAccessibilityService.instance?.clickElementByText("Speaker") == true
            }

            MaxRepository.logActivityAsync(context, "Call Answered & Speaker", "Answered incoming call on speaker", "Call")
            "Phone utha kar speaker par daal diya hai, Sir."
        } catch (e: Exception) {
            "Could not answer call: ${e.message}"
        }
    }

    fun sendSmsMessage(context: Context, contactName: String, message: String): String {
        val resolved = resolveContactNumberAndName(context, contactName)
            ?: return "Contact '$contactName' nahi mila, Sir."
        val cleanNumber = resolved.phoneNumber.replace(Regex("[^0-9+]"), "")

        return try {
            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$cleanNumber")).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(smsIntent)

            MaxAccessibilityService.instance?.runWithRetries(listOf(700L, 1400L, 2200L)) {
                MaxAccessibilityService.instance?.clickSendButtonInMessagingApp() == true
            }

            MaxRepository.logActivityAsync(
                context,
                "SMS Message",
                "To ${resolved.displayName}: $message",
                "Message"
            )
            "SMS sent to ${resolved.displayName}, Sir."
        } catch (e: Exception) {
            Log.e(TAG, "Failed opening SMS", e)
            "Could not send SMS: ${e.message}"
        }
    }

    fun sendGmail(context: Context, recipientEmail: String, subject: String, body: String): String {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:")
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            MaxAccessibilityService.instance?.runWithRetries(listOf(1000L, 2000L)) {
                MaxAccessibilityService.instance?.clickSendButtonInMessagingApp() == true
            }
            MaxRepository.logActivityAsync(
                context,
                "Email Draft",
                "To $recipientEmail ($subject)",
                "Message"
            )
            "Email draft opened for $recipientEmail, Sir."
        } catch (e: Exception) {
            Log.e(TAG, "Failed launching email client", e)
            "Failed to launch email: ${e.message}"
        }
    }
}
