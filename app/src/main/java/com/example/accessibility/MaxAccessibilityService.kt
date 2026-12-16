package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.R
import com.example.ZoyaState
import com.example.ZoyaStateManager
import com.example.data.UserPrefsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Accessibility Service empowering Max to:
 * 1. Perform hands-free UI clicks, typing, scrolling, and directional swipes (up/down/left/right) across apps.
 * 2. Execute system global actions (Take Screenshot, Lock Screen, Quick Settings, Notifications, Back, Home, Recents).
 * 3. Render a glowing neon rainbow screen-edge border + draggable mascot bubble + real-time dual speech caption HUD.
 */
class MaxAccessibilityService : AccessibilityService() {

    private val tag = "MaxAccessibilitySvc"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var edgeGlowView: ScreenEdgeGlowOverlayView? = null
    private var bubbleView: FloatingMaxOrbView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var captionView: FloatingCaptionOverlayView? = null
    private var captionParams: WindowManager.LayoutParams? = null
    private var recorderBannerView: LinearLayout? = null
    private var recorderTouchLayer: View? = null
    private val recordedSteps = mutableListOf<com.example.automation.MacroTapStep>()
    private var recordingMacroName: String = ""
    private var lastTapRecordedAt: Long = 0L

    private var stateJob: Job? = null
    private var userTextJob: Job? = null
    private var assistantTextJob: Job? = null
    private var serviceRunJob: Job? = null

    @Volatile
    private var currentForegroundPackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(tag, "MaxAccessibilityService connected")
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager

        stateJob?.cancel()
        stateJob = serviceScope.launch {
            ZoyaStateManager.state.collectLatest { state ->
                bubbleView?.updateAssistantState(state)
                edgeGlowView?.updateAssistantState(state)
                refreshOverlayVisibility()
            }
        }

        serviceRunJob?.cancel()
        serviceRunJob = serviceScope.launch {
            ZoyaStateManager.isServiceRunning.collectLatest {
                refreshOverlayVisibility()
            }
        }

        userTextJob?.cancel()
        userTextJob = serviceScope.launch {
            ZoyaStateManager.userTranscript.collectLatest { text ->
                captionView?.updateTexts(text, ZoyaStateManager.lastTranscript.value)
                refreshCaptionLayout()
            }
        }

        assistantTextJob?.cancel()
        assistantTextJob = serviceScope.launch {
            ZoyaStateManager.lastTranscript.collectLatest { text ->
                captionView?.updateTexts(ZoyaStateManager.userTranscript.value, text)
                refreshCaptionLayout()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != "com.android.systemui") {
            if (pkg != currentForegroundPackage) {
                currentForegroundPackage = pkg
                com.example.automation.PostCallAndHabitEngine.onForegroundAppChanged(applicationContext, pkg)
                refreshOverlayVisibility()
            }
        }
    }

    override fun onInterrupt() {
        Log.d(tag, "MaxAccessibilityService interrupted")
    }

    override fun onDestroy() {
        instance = null
        stateJob?.cancel()
        userTextJob?.cancel()
        assistantTextJob?.cancel()
        serviceRunJob?.cancel()
        serviceScope.cancel()
        removeAllOverlays()
        super.onDestroy()
    }

    fun refreshOverlayVisibility() {
        mainHandler.post {
            val state = ZoyaStateManager.state.value
            val isActiveSession = state == ZoyaState.LISTENING ||
                state == ZoyaState.THINKING ||
                state == ZoyaState.SPEAKING
            val externalOrActive = currentForegroundPackage != packageName || isActiveSession

            val showGlow = UserPrefsStore.isEdgeGlowEnabled(this) &&
                ZoyaStateManager.isServiceRunning.value &&
                isActiveSession

            val showBubble = UserPrefsStore.isFloatingBubbleEnabled(this) &&
                ZoyaStateManager.isServiceRunning.value &&
                externalOrActive

            val showCaption = showBubble &&
                UserPrefsStore.isFloatingCaptionsEnabled(this) &&
                (isActiveSession ||
                    ZoyaStateManager.userTranscript.value.isNotBlank() ||
                    currentForegroundPackage != packageName)

            if (showGlow) ensureEdgeGlow() else removeEdgeGlow()
            if (showBubble) ensureFloatingBubble() else removeFloatingBubble()
            if (showCaption) ensureCaptionOverlay() else removeCaptionOverlay()
        }
    }

    private fun ensureEdgeGlow() {
        if (edgeGlowView != null) return
        val wm = windowManager ?: return
        val view = ScreenEdgeGlowOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        try {
            wm.addView(view, params)
            edgeGlowView = view
            view.updateAssistantState(ZoyaStateManager.state.value)
        } catch (e: Exception) {
            Log.e(tag, "Failed attaching screen edge glow overlay", e)
        }
    }

    private fun removeEdgeGlow() {
        val v = edgeGlowView ?: return
        edgeGlowView = null
        try {
            v.stopAnimation()
            windowManager?.removeViewImmediate(v)
        } catch (_: Exception) {}
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureFloatingBubble() {
        if (bubbleView != null) return
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val sizePx = (66 * density).toInt()
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val defaultX = (screenW - sizePx - (14 * density).toInt()).coerceAtLeast(0)
        val defaultY = (screenH * 0.62f).toInt()
        val (savedX, savedY) = UserPrefsStore.getFloatingPosition(this, defaultX, defaultY)

        val view = FloatingMaxOrbView(this)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX.coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
            y = savedY.coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var downTime = 0L

        view.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    moved = false
                    downTime = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - touchX).toInt()
                    val dy = (ev.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = (initialX + dx).coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
                    params.y = (initialY + dy).coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
                    try {
                        wm.updateViewLayout(view, params)
                        refreshCaptionLayout()
                    } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val heldMs = System.currentTimeMillis() - downTime
                    if (moved) {
                        UserPrefsStore.saveFloatingPosition(this, params.x, params.y)
                    } else {
                        if (heldMs > 550L) {
                            val appIntent = Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            startActivity(appIntent)
                        } else {
                            val st = ZoyaStateManager.state.value
                            if (st == ZoyaState.IDLE || st == ZoyaState.OFFLINE) {
                                ZoyaStateManager.triggerManualWake()
                            } else {
                                ZoyaStateManager.stopActiveSession()
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(view, params)
            bubbleView = view
            bubbleParams = params
            view.updateAssistantState(ZoyaStateManager.state.value)
        } catch (e: Exception) {
            Log.e(tag, "Failed attaching floating Max bubble overlay", e)
        }
    }

    private fun removeFloatingBubble() {
        val v = bubbleView ?: return
        bubbleView = null
        bubbleParams = null
        try {
            v.stopAnimation()
            windowManager?.removeViewImmediate(v)
        } catch (_: Exception) {}
    }

    private fun ensureCaptionOverlay() {
        if (captionView != null) {
            captionView?.updateTexts(
                ZoyaStateManager.userTranscript.value,
                ZoyaStateManager.lastTranscript.value
            )
            refreshCaptionLayout()
            return
        }
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val maxW = (240 * density).toInt()
        val view = FloatingCaptionOverlayView(this)
        view.updateTexts(ZoyaStateManager.userTranscript.value, ZoyaStateManager.lastTranscript.value)

        val (cx, cy) = computeCaptionAnchor(maxW, density)
        val params = WindowManager.LayoutParams(
            maxW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cx
            y = cy
        }

        try {
            wm.addView(view, params)
            captionView = view
            captionParams = params
        } catch (e: Exception) {
            Log.e(tag, "Failed attaching floating caption overlay", e)
        }
    }

    private fun computeCaptionAnchor(captionWidthPx: Int, density: Float): Pair<Int, Int> {
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val bParams = bubbleParams
        val bubbleSize = (66 * density).toInt()
        val bx = bParams?.x ?: (screenW - bubbleSize - (14 * density).toInt())
        val by = bParams?.y ?: (screenH * 0.62f).toInt()

        val gap = (10 * density).toInt()
        val xPos = if (bx > screenW / 2) {
            (bx - captionWidthPx - gap).coerceAtLeast((10 * density).toInt())
        } else {
            (bx + bubbleSize + gap).coerceAtMost((screenW - captionWidthPx - (10 * density).toInt()).coerceAtLeast(0))
        }
        val yPos = (by - (12 * density).toInt()).coerceIn((36 * density).toInt(), (screenH - (110 * density).toInt()).coerceAtLeast(40))
        return xPos to yPos
    }

    private fun refreshCaptionLayout() {
        val cv = captionView ?: return
        val cp = captionParams ?: return
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val (nx, ny) = computeCaptionAnchor((240 * density).toInt(), density)
        cp.x = nx
        cp.y = ny
        try {
            wm.updateViewLayout(cv, cp)
        } catch (_: Exception) {}
    }

    private fun removeCaptionOverlay() {
        val v = captionView ?: return
        captionView = null
        captionParams = null
        try {
            windowManager?.removeViewImmediate(v)
        } catch (_: Exception) {}
    }

    private fun removeAllOverlays() {
        stopTapRecordingOverlay(save = false)
        removeCaptionOverlay()
        removeFloatingBubble()
        removeEdgeGlow()
    }

    // ---- Teach Max Any App: Coordinate Tap/Swipe & Interactive Tap Recorder ----

    fun dispatchCoordinateTap(xFraction: Float, yFraction: Float): Boolean {
        val metrics = resources.displayMetrics
        val x = (xFraction.coerceIn(0.02f, 0.98f)) * metrics.widthPixels.toFloat()
        val y = (yFraction.coerceIn(0.02f, 0.98f)) * metrics.heightPixels.toFloat()
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun dispatchCoordinateSwipe(
        startXFrac: Float,
        startYFrac: Float,
        endXFrac: Float,
        endYFrac: Float,
        durationMs: Long = 260L
    ): Boolean {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        val path = Path().apply {
            moveTo(startXFrac.coerceIn(0.02f, 0.98f) * w, startYFrac.coerceIn(0.02f, 0.98f) * h)
            lineTo(endXFrac.coerceIn(0.02f, 0.98f) * w, endYFrac.coerceIn(0.02f, 0.98f) * h)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(120L, 1200L))
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun startTapRecordingOverlay(macroName: String) {
        mainHandler.post {
            stopTapRecordingOverlay(save = false)
            val wm = windowManager ?: return@post
            recordingMacroName = macroName.trim().ifBlank { "Custom App Macro" }
            recordedSteps.clear()
            lastTapRecordedAt = System.currentTimeMillis()

            val density = resources.displayMetrics.density
            val screenW = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
            val screenH = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)

            val touchLayer = View(this).apply {
                setBackgroundColor(Color.argb(24, 0, 229, 255))
            }
            val touchParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )

            val banner = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val pad = (12 * density).toInt()
                setPadding(pad, (8 * density).toInt(), pad, (8 * density).toInt())
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.argb(235, 17, 24, 39))
                    cornerRadius = 22f * density
                    setStroke((1.5f * density).toInt(), Color.rgb(0, 229, 255))
                }
            }
            val statusTxt = TextView(this).apply {
                text = "REC '$recordingMacroName' (0 taps)"
                textSize = 12f
                setTextColor(Color.WHITE)
                setPadding(0, 0, (10 * density).toInt(), 0)
            }
            val saveBtn = TextView(this).apply {
                text = "SAVE"
                textSize = 12f
                setTextColor(Color.rgb(16, 185, 129))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                setOnClickListener { stopTapRecordingOverlay(save = true) }
            }
            val cancelBtn = TextView(this).apply {
                text = "CANCEL"
                textSize = 12f
                setTextColor(Color.rgb(244, 63, 94))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding((8 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
                setOnClickListener { stopTapRecordingOverlay(save = false) }
            }
            banner.addView(statusTxt)
            banner.addView(saveBtn)
            banner.addView(cancelBtn)

            val bannerParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (46 * density).toInt()
            }

            touchLayer.setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_UP) {
                    val xf = (ev.rawX / screenW).coerceIn(0.02f, 0.98f)
                    val yf = (ev.rawY / screenH).coerceIn(0.02f, 0.98f)
                    val now = System.currentTimeMillis()
                    val delta = (now - lastTapRecordedAt).coerceIn(350L, 4000L)
                    lastTapRecordedAt = now
                    recordedSteps.add(
                        com.example.automation.MacroTapStep(
                            xFraction = xf,
                            yFraction = yf,
                            delayMs = delta,
                            label = "Tap ${recordedSteps.size + 1}"
                        )
                    )
                    statusTxt.text = "REC '$recordingMacroName' (${recordedSteps.size} taps)"

                    // Briefly pass touch through so underlying app responds to Sir's recorded tap
                    touchParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    try { wm.updateViewLayout(touchLayer, touchParams) } catch (_: Exception) {}
                    mainHandler.postDelayed({
                        dispatchCoordinateTap(xf, yf)
                        mainHandler.postDelayed({
                            if (recorderTouchLayer === touchLayer) {
                                touchParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                try { wm.updateViewLayout(touchLayer, touchParams) } catch (_: Exception) {}
                            }
                        }, 180L)
                    }, 50L)
                }
                true
            }

            try {
                wm.addView(touchLayer, touchParams)
                wm.addView(banner, bannerParams)
                recorderTouchLayer = touchLayer
                recorderBannerView = banner
                ZoyaStateManager.updateTranscript("Screen par tap karein — Max record kar raha hai, fir SAVE dabayein, Sir.")
            } catch (e: Exception) {
                Log.e(tag, "Failed starting Tap Recorder overlay", e)
            }
        }
    }

    fun stopTapRecordingOverlay(save: Boolean) {
        val wm = windowManager
        recorderTouchLayer?.let { v ->
            recorderTouchLayer = null
            try { wm?.removeViewImmediate(v) } catch (_: Exception) {}
        }
        recorderBannerView?.let { v ->
            recorderBannerView = null
            try { wm?.removeViewImmediate(v) } catch (_: Exception) {}
        }
        if (save && recordedSteps.isNotEmpty()) {
            val stepsCopy = recordedSteps.toList()
            val targetPkg = if (currentForegroundPackage != packageName) currentForegroundPackage else ""
            com.example.automation.AppMacroEngine.saveRecordedTapMacro(
                applicationContext,
                recordingMacroName,
                targetPkg,
                stepsCopy
            )
            val msg = "Macro '$recordingMacroName' (${stepsCopy.size} taps) save ho gaya hai, Sir!"
            ZoyaStateManager.updateTranscript(msg)
            ZoyaStateManager.backgroundService?.speakAloud(msg)
        }
        recordedSteps.clear()
    }

    // ---- Cross-App UI Automation & Directional Gestures ----

    fun swipeScreenDirection(direction: String): Boolean {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()

        val (startX, startY, endX, endY) = when (direction.lowercase()) {
            "up", "next", "next_reel", "scroll_down" -> {
                // Swipe finger upward to move to next reel / scroll down feed
                listOf(w * 0.5f, h * 0.76f, w * 0.5f, h * 0.24f)
            }
            "down", "previous", "prev_reel", "scroll_up" -> {
                // Swipe finger downward to return to previous reel / scroll up
                listOf(w * 0.5f, h * 0.26f, w * 0.5f, h * 0.78f)
            }
            "left", "slide_left" -> {
                // Swipe finger right-to-left
                listOf(w * 0.85f, h * 0.5f, w * 0.15f, h * 0.5f)
            }
            "right", "slide_right" -> {
                // Swipe finger left-to-right
                listOf(w * 0.15f, h * 0.5f, w * 0.85f, h * 0.5f)
            }
            else -> return false
        }

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun takeDeviceScreenshot(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }
    }

    fun lockDeviceScreen(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }

    fun openQuickSettingsPanel(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun openNotificationsPanel(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    fun openRecentsScreen(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun performYouTubeAction(action: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return when (action.lowercase()) {
            "skip_ad", "skip", "close_ad" -> {
                val skipIds = listOf(
                    "com.google.android.youtube:id/skip_ad_button",
                    "com.google.android.youtube:id/skip_ad_button_text",
                    "com.google.android.youtube:id/modern_skip_ad_button"
                )
                for (id in skipIds) {
                    val nodes = root.findAccessibilityNodeInfosByViewId(id)
                    for (node in nodes) {
                        if (performClickUpwards(node)) return true
                    }
                }
                clickElementByText("Skip") || clickElementByText("Skip ad") || clickElementByText("Close")
            }
            "like" -> clickElementByText("like this video") || clickElementByText("Like")
            "dislike" -> clickElementByText("dislike this video") || clickElementByText("Dislike")
            "subscribe" -> clickElementByText("Subscribe")
            else -> false
        }
    }

    fun clickElementByText(targetText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val needle = targetText.trim()
        if (needle.isEmpty()) return false

        val matches = root.findAccessibilityNodeInfosByText(needle)
        for (node in matches) {
            if (performClickUpwards(node)) return true
        }
        return findAndClickByContentDescription(root, needle)
    }

    fun clickSendButtonInMessagingApp(): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == packageName) return false

        val knownSendIds = listOf(
            "com.whatsapp:id/send",
            "com.whatsapp.w4b:id/send",
            "com.google.android.apps.messaging:id/send_message_button_icon",
            "com.google.android.apps.messaging:id/send_message_button",
            "com.samsung.android.messaging:id/send_button",
            "com.android.mms:id/send_button_sms"
        )
        for (resId in knownSendIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(resId)
            for (node in nodes) {
                if (performClickUpwards(node)) return true
            }
        }

        val sendNeedles = listOf("Send", "Send message", "Send SMS", "Send MMS")
        for (needle in sendNeedles) {
            if (findExactAndClick(root, needle)) return true
        }
        return false
    }

    fun clickCallButtonInDialer(): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == packageName) return false

        val knownDialIds = listOf(
            "com.google.android.dialer:id/dialpad_floating_action_button",
            "com.android.dialer:id/dialpad_floating_action_button",
            "com.samsung.android.dialer:id/dialButton",
            "com.android.contacts:id/dialButton"
        )
        for (resId in knownDialIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(resId)
            for (node in nodes) {
                if (performClickUpwards(node)) return true
            }
        }
        return findExactAndClick(root, "dial") || findExactAndClick(root, "call")
    }

    private fun findExactAndClick(node: AccessibilityNodeInfo?, needle: String): Boolean {
        if (node == null) return false
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val txt = node.text?.toString()?.trim().orEmpty()
        val viewId = node.viewIdResourceName?.lowercase().orEmpty()
        if ((desc.equals(needle, ignoreCase = true) ||
                txt.equals(needle, ignoreCase = true) ||
                (needle.equals("Send", ignoreCase = true) && viewId.endsWith(":id/send"))) &&
            performClickUpwards(node)
        ) {
            return true
        }
        for (i in 0 until node.childCount) {
            if (findExactAndClick(node.getChild(i), needle)) return true
        }
        return false
    }

    private fun findAndClickByContentDescription(node: AccessibilityNodeInfo?, needle: String): Boolean {
        if (node == null) return false
        val desc = node.contentDescription?.toString().orEmpty()
        val txt = node.text?.toString().orEmpty()
        if ((desc.contains(needle, ignoreCase = true) || txt.contains(needle, ignoreCase = true)) &&
            performClickUpwards(node)
        ) {
            return true
        }
        for (i in 0 until node.childCount) {
            if (findAndClickByContentDescription(node.getChild(i), needle)) return true
        }
        return false
    }

    private fun performClickUpwards(node: AccessibilityNodeInfo?): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < 6) {
            if (cur.isClickable && cur.isEnabled) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            hops++
        }
        return false
    }

    fun clickFirstVideoResultInYouTube(): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == packageName) return false

        val ytIds = listOf(
            "com.google.android.youtube:id/thumbnail",
            "com.google.android.youtube:id/video_info_view",
            "com.google.android.youtube:id/title",
            "com.google.android.youtube:id/image",
            "com.google.android.youtube:id/text"
        )
        for (id in ytIds) {
            val matches = root.findAccessibilityNodeInfosByViewId(id)
            for (node in matches) {
                val txt = node.text?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                val label = if (desc.length > txt.length) desc else txt
                if (!label.contains("Ad", ignoreCase = true) &&
                    !label.contains("Sponsored", ignoreCase = true) &&
                    performClickUpwards(node)
                ) {
                    return true
                }
            }
        }
        return findFirstLargeClickableCard(root, depth = 0)
    }

    private fun findFirstLargeClickableCard(node: AccessibilityNodeInfo?, depth: Int): Boolean {
        if (node == null || depth > 16) return false
        val desc = node.contentDescription?.toString().orEmpty()
        val txt = node.text?.toString().orEmpty()
        val cls = node.className?.toString().orEmpty()
        val label = if (desc.length > txt.length) desc else txt

        val isExcluded = label.contains("Search", ignoreCase = true) ||
            label.contains("Voice search", ignoreCase = true) ||
            label.contains("Navigate up", ignoreCase = true) ||
            label.contains("Filter", ignoreCase = true) ||
            label.contains("Sponsored", ignoreCase = true) ||
            label.startsWith("Ad ", ignoreCase = true) ||
            label.contains("Action menu", ignoreCase = true) ||
            label.contains("Subscribe", ignoreCase = true) ||
            label.equals("Shorts", ignoreCase = true)

        if (node.isClickable && label.length >= 10 && !isExcluded && !cls.contains("EditText")) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) {
            if (findFirstLargeClickableCard(node.getChild(i), depth + 1)) return true
        }
        return false
    }

    fun runWithRetries(delaysMs: List<Long>, block: () -> Boolean) {
        if (delaysMs.isEmpty()) return
        val firstDelay = delaysMs.first()
        val remaining = delaysMs.drop(1)
        mainHandler.postDelayed({
            val done = try {
                block()
            } catch (_: Exception) {
                false
            }
            if (!done && remaining.isNotEmpty()) {
                val deltaList = remaining.map { (it - firstDelay).coerceAtLeast(350L) }
                runWithRetries(deltaList, block)
            }
        }, firstDelay)
    }

    fun typeTextInFocusedOrEditField(inputText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val target = if (focused != null && focused.isEditable) focused else findFirstEditable(root)
        target ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, inputText)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isEnabled) return node
        for (i in 0 until node.childCount) {
            findFirstEditable(node.getChild(i))?.let { return it }
        }
        return null
    }

    fun scrollScreen(forward: Boolean): Boolean {
        val root = rootInActiveWindow
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        if (root != null && findScrollableAndAct(root, action)) {
            return true
        }
        // Fallback to physical swipe gesture if RecyclerView/Feed ignores ACTION_SCROLL
        return swipeScreenDirection(if (forward) "up" else "down")
    }

    private fun findScrollableAndAct(node: AccessibilityNodeInfo?, action: Int): Boolean {
        if (node == null) return false
        if (node.isScrollable) {
            return node.performAction(action)
        }
        for (i in 0 until node.childCount) {
            if (findScrollableAndAct(node.getChild(i), action)) return true
        }
        return false
    }

    fun performBackAction(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun performHomeAction(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun describeVisibleScreen(): String {
        val root = rootInActiveWindow ?: return "No active window visible."
        val pkg = root.packageName?.toString().orEmpty()
        val items = linkedSetOf<String>()
        collectReadableLabels(root, items, 0)
        val summary = items.take(24).joinToString(" | ")
        return "Foreground app: $pkg. Visible items: $summary"
    }

    fun describeDetailedScreenForAgent(): String {
        val root = rootInActiveWindow ?: return "No active window visible."
        val pkg = root.packageName?.toString().orEmpty()
        val nodes = mutableListOf<String>()
        collectAgentNodes(root, nodes, 0)
        return "Package: $pkg\nInteractive/Readable Nodes:\n" + nodes.take(36).joinToString("\n")
    }

    private fun collectAgentNodes(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        depth: Int
    ) {
        if (node == null || out.size >= 36 || depth > 18) return
        val txt = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val label = when {
            txt.isNotEmpty() && desc.isNotEmpty() && txt != desc -> "$txt ($desc)"
            txt.isNotEmpty() -> txt
            else -> desc
        }.take(65)
        if (label.isNotEmpty() || node.isEditable) {
            val tags = buildList {
                if (node.isClickable) add("CLICK")
                if (node.isEditable) add("INPUT")
                if (node.isScrollable) add("SCROLL")
            }
            if (tags.isNotEmpty() || label.isNotEmpty()) {
                val tagStr = if (tags.isEmpty()) "TEXT" else tags.joinToString(",")
                val hint = if (node.isEditable && label.isEmpty()) "EditBox" else label
                out.add("[$tagStr] $hint")
            }
        }
        for (i in 0 until node.childCount) {
            collectAgentNodes(node.getChild(i), out, depth + 1)
        }
    }

    private fun collectReadableLabels(
        node: AccessibilityNodeInfo?,
        out: MutableSet<String>,
        depth: Int
    ) {
        if (node == null || out.size >= 24 || depth > 16) return
        val txt = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (txt.isNotEmpty() && txt.length <= 60) out.add(txt)
        else if (desc.isNotEmpty() && desc.length <= 60) out.add(desc)
        for (i in 0 until node.childCount) {
            collectReadableLabels(node.getChild(i), out, depth + 1)
        }
    }

    companion object {
        @Volatile
        var instance: MaxAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            // Check AccessibilityManager enabled list first (handles MIUI/OneUI/ColorOS variations)
            try {
                val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                val list = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                if (list != null) {
                    for (info in list) {
                        val svcPkg = info.resolveInfo?.serviceInfo?.packageName
                        if (svcPkg == context.packageName) return true
                    }
                }
            } catch (_: Exception) {}

            val expected = "${context.packageName}/${MaxAccessibilityService::class.java.name}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expected, ignoreCase = true) ||
                    component.equals("${context.packageName}/.accessibility.MaxAccessibilityService", ignoreCase = true)
                ) {
                    return true
                }
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    /**
     * Full-screen neon rainbow edge glow overlay (matches uploaded phone screenshot aesthetic).
     */
    private class ScreenEdgeGlowOverlayView(context: Context) : View(context) {
        private var state: ZoyaState = ZoyaState.LISTENING
        private var phase = 0f

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }

        private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 3200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        init {
            animator.start()
        }

        fun updateAssistantState(newState: ZoyaState) {
            state = newState
            invalidate()
        }

        fun stopAnimation() {
            animator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val density = resources.displayMetrics.density
            val colors = when (state) {
                ZoyaState.THINKING -> intArrayOf(
                    Color.rgb(255, 196, 0),
                    Color.rgb(255, 87, 34),
                    Color.rgb(168, 85, 247),
                    Color.rgb(0, 229, 255),
                    Color.rgb(255, 196, 0)
                )
                ZoyaState.LISTENING -> intArrayOf(
                    Color.rgb(0, 240, 255),
                    Color.rgb(59, 130, 246),
                    Color.rgb(236, 72, 153),
                    Color.rgb(251, 146, 60),
                    Color.rgb(0, 240, 255)
                )
                else -> intArrayOf(
                    Color.rgb(244, 63, 94),
                    Color.rgb(168, 85, 247),
                    Color.rgb(0, 229, 255),
                    Color.rgb(245, 158, 11),
                    Color.rgb(244, 63, 94)
                )
            }

            val cx = w / 2f
            val cy = h / 2f
            val sweep = SweepGradient(cx, cy, colors, null)
            val matrix = android.graphics.Matrix()
            matrix.postRotate(phase, cx, cy)
            sweep.setLocalMatrix(matrix)

            val outerStroke = 8f * density
            val innerStroke = 18f * density
            val cornerRadius = 32f * density

            innerGlowPaint.shader = sweep
            innerGlowPaint.strokeWidth = innerStroke
            innerGlowPaint.alpha = 72
            canvas.drawRoundRect(
                RectF(0f, 0f, w, h),
                cornerRadius,
                cornerRadius,
                innerGlowPaint
            )

            glowPaint.shader = sweep
            glowPaint.strokeWidth = outerStroke
            glowPaint.alpha = 215
            canvas.drawRoundRect(
                RectF(outerStroke / 2f, outerStroke / 2f, w - outerStroke / 2f, h - outerStroke / 2f),
                cornerRadius,
                cornerRadius,
                glowPaint
            )
        }
    }

    /**
     * Draggable floating mascot bubble using the uploaded fire-wisp mascot (max_thinking_mascot).
     */
    private class FloatingMaxOrbView(context: Context) : View(context) {
        private var state: ZoyaState = ZoyaState.IDLE
        private var phase = 0f

        private val mascotBitmap: Bitmap? = try {
            BitmapFactory.decodeResource(context.resources, R.drawable.max_thinking_mascot)
        } catch (_: Exception) {
            null
        }
        private val clipPath = Path()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private val animator = ValueAnimator.ofFloat(0f, (2f * Math.PI).toFloat()).apply {
            duration = 2200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        init {
            animator.start()
        }

        fun updateAssistantState(newState: ZoyaState) {
            state = newState
            invalidate()
        }

        fun stopAnimation() {
            animator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = (minOf(width, height) / 2f) * 0.80f

            val coreColor = when (state) {
                ZoyaState.LISTENING -> Color.rgb(0, 240, 255)
                ZoyaState.THINKING -> Color.rgb(255, 180, 0)
                ZoyaState.SPEAKING -> Color.rgb(236, 72, 153)
                ZoyaState.IDLE -> Color.rgb(244, 63, 94)
                ZoyaState.OFFLINE -> Color.rgb(113, 113, 122)
            }

            // Outer glowing ring
            val pulse = 0.85f + 0.15f * sin(phase * 2f)
            ringPaint.color = coreColor
            ringPaint.alpha = (210 * pulse).toInt().coerceIn(100, 255)
            ringPaint.strokeWidth = 6f
            canvas.drawCircle(cx, cy, radius * 1.04f, ringPaint)

            // Draw the fire-wisp mascot image inside circular clip
            if (mascotBitmap != null) {
                canvas.save()
                clipPath.reset()
                clipPath.addCircle(cx, cy, radius * 0.94f, Path.Direction.CW)
                canvas.clipPath(clipPath)
                val destRect = Rect(
                    (cx - radius).toInt(),
                    (cy - radius).toInt(),
                    (cx + radius).toInt(),
                    (cy + radius).toInt()
                )
                canvas.drawBitmap(mascotBitmap, null, destRect, bitmapPaint)
                canvas.restore()
            } else {
                bgPaint.color = Color.argb(230, 28, 16, 36)
                canvas.drawCircle(cx, cy, radius * 0.94f, bgPaint)
            }

            // Orbiting sparks around the mascot when active/thinking
            if (state != ZoyaState.OFFLINE) {
                val dots = if (state == ZoyaState.THINKING) 10 else 6
                for (i in 0 until dots) {
                    val angle = phase + (i * (2f * Math.PI.toFloat() / dots))
                    val r = radius * 1.06f
                    val dx = cx + r * cos(angle)
                    val dy = cy + r * sin(angle)
                    dotPaint.color = if (i % 2 == 0) Color.WHITE else coreColor
                    dotPaint.alpha = 225
                    canvas.drawCircle(dx, dy, if (i % 2 == 0) 3.5f else 2.8f, dotPaint)
                }
            }
        }
    }

    /**
     * Floating real-time frosted glass speech bubble beside the draggable mascot.
     */
    private class FloatingCaptionOverlayView(context: Context) : LinearLayout(context) {
        private val userLine: TextView
        private val maxLine: TextView

        init {
            orientation = VERTICAL
            val density = resources.displayMetrics.density
            val padH = (12 * density).toInt()
            val padV = (8 * density).toInt()
            setPadding(padH, padV, padH, padV)

            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(225, 248, 250, 252))
                cornerRadius = 18f * density
                setStroke((1.5f * density).toInt(), Color.argb(180, 0, 229, 255))
            }
            elevation = 8f * density

            userLine = TextView(context).apply {
                textSize = 11.5f
                setTextColor(Color.rgb(30, 41, 59))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            maxLine = TextView(context).apply {
                textSize = 11.5f
                setTextColor(Color.rgb(190, 24, 93))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            addView(userLine)
            addView(maxLine)
        }

        fun updateTexts(userText: String, assistantText: String) {
            val u = userText.trim()
            val a = assistantText.trim()
            if (u.isNotEmpty()) {
                userLine.visibility = VISIBLE
                userLine.text = u
            } else {
                userLine.visibility = GONE
            }
            maxLine.text = if (a.isNotEmpty()) a else "Max listening, Sir..."
        }
    }
}
