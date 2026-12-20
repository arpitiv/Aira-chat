package com.aira.radar.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.aira.radar.R
import com.aira.radar.data.AiraMemoryStore
import com.aira.radar.data.AiraStateBus
import com.aira.radar.engine.ChatOcrParser
import com.aira.radar.engine.LocalSignalEngine
import com.aira.radar.model.ContactMemory
import com.aira.radar.model.OrbMood
import com.aira.radar.net.AiraApiClient
import com.aira.radar.ui.CuteAiraOrbView
import com.aira.radar.ui.StoryCardGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

class ScreenWatchService : Service() {

    companion object {
        const val ACTION_SHOW_ORB_IDLE = "com.aira.radar.SHOW_ORB_IDLE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
        private const val CHANNEL_ID = "aira_radar_live"
        private const val NOTIF_ID = 707
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private lateinit var memoryStore: AiraMemoryStore

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var orbView: CuteAiraOrbView? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var expandedView: View? = null
    private var closeZoneView: View? = null

    private var watchJob: Job? = null
    private var lastFrameHash: Long = 0L
    private var lastAiSignature: String = ""
    private var isExpanded = false
    private var regenCounter = 0

    private val autoTuckRunnable = Runnable {
        orbView?.animate()?.alpha(0.72f)?.setDuration(300)?.start()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        memoryStore = AiraMemoryStore(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val notif = buildNotification()

        if (action == ACTION_SHOW_ORB_IDLE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            setupFloatingOrb()
            AiraStateBus.update { it.copy(isOrbVisible = true) }
            return START_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (resultCode == Activity.RESULT_OK && data != null) {
            setupProjection(resultCode, data)
            setupFloatingOrb()
            startPixelDiffWatcher()
            AiraStateBus.update { it.copy(isRunning = true, isOrbVisible = true) }
        } else if (orbView == null) {
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun setupProjection(resultCode: Int, data: Intent) {
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()

        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mgr.getMediaProjection(resultCode, data) ?: return
        mediaProjection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                watchJob?.cancel()
                AiraStateBus.update { it.copy(isRunning = false) }
            }
        }, mainHandler)

        val metrics = resources.displayMetrics
        val captureW = (metrics.widthPixels / 2).coerceAtLeast(360)
        val captureH = (metrics.heightPixels / 2).coerceAtLeast(640)

        imageReader = ImageReader.newInstance(captureW, captureH, PixelFormat.RGBA_8888, 2)
        virtualDisplay = proj.createVirtualDisplay(
            "AiraRadarCapture",
            captureW,
            captureH,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            mainHandler
        )
    }

    private fun setupFloatingOrb() {
        if (orbView != null) {
            orbView?.visibility = View.VISIBLE
            return
        }
        val density = resources.displayMetrics.density
        val orbSizePx = (90 * density).toInt()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            orbSizePx,
            (orbSizePx * 1.18f).toInt(),
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - orbSizePx - (8 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.34f).toInt()
        }
        orbParams = params

        val view = CuteAiraOrbView(this)
        orbView = view

        var startX = 0
        var startY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var dragging = false

        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    mainHandler.removeCallbacks(autoTuckRunnable)
                    view.alpha = 1f
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                    startX = params.x
                    startY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (event.rawY - touchStartY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        dragging = true
                        showCloseZone(true)
                        view.setLookOffset(dx / 120f, dy / 120f)
                    }
                    params.x = startX + dx
                    params.y = startY + dy
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    view.setLookOffset(0f, 0f)
                    showCloseZone(false)
                    val screenH = resources.displayMetrics.heightPixels
                    if (dragging && event.rawY > screenH * 0.84f) {
                        stopSelf()
                        return@setOnTouchListener true
                    }
                    if (!dragging) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        toggleExpandedCard()
                    } else {
                        snapOrbToEdge(view, params)
                    }
                    scheduleAutoTuck()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(view, params)
        scheduleAutoTuck()
    }

    private fun snapOrbToEdge(view: View, params: WindowManager.LayoutParams) {
        val screenW = resources.displayMetrics.widthPixels
        val margin = (8 * resources.displayMetrics.density).toInt()
        val targetX = if (params.x + view.width / 2 < screenW / 2) margin else screenW - view.width - margin

        val startX = params.x.toFloat()
        SpringAnimation(view, DynamicAnimation.TRANSLATION_X, 0f).apply {
            spring.stiffness = SpringForce.STIFFNESS_MEDIUM
            spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
            params.x = targetX
            windowManager.updateViewLayout(view, params)
            view.translationX = startX - targetX
            start()
        }
    }

    private fun showCloseZone(show: Boolean) {
        if (show) {
            if (closeZoneView != null) return
            val size = (58 * resources.displayMetrics.density).toInt()
            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val tv = TextView(this).apply {
                text = "✕"
                textSize = 22f
                setTextColor(android.graphics.Color.WHITE)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_close_zone)
            }
            val params = WindowManager.LayoutParams(
                size,
                size,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (42 * resources.displayMetrics.density).toInt()
            }
            closeZoneView = tv
            windowManager.addView(tv, params)
        } else {
            closeZoneView?.let {
                try { windowManager.removeView(it) } catch (_: Exception) {}
            }
            closeZoneView = null
        }
    }

    private fun scheduleAutoTuck() {
        mainHandler.removeCallbacks(autoTuckRunnable)
        mainHandler.postDelayed(autoTuckRunnable, 5000L)
    }

    private fun toggleExpandedCard() {
        if (isExpanded) hideExpandedCard() else showExpandedCard()
    }

    private fun showExpandedCard() {
        if (expandedView != null) return
        val root = LayoutInflater.from(this).inflate(R.layout.overlay_expanded_card, null)
        val glassCard = root.findViewById<View>(R.id.overlayGlassCard)
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                blurBehindRadius = 42
            }
        }

        // Tap anywhere outside the glass card -> smooth close!
        root.findViewById<View>(R.id.overlayScrim).setOnClickListener {
            hideExpandedCard()
        }
        glassCard.setOnClickListener { /* consume inside taps */ }

        root.findViewById<View>(R.id.btnOverlayStop).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            stopSelf()
        }

        root.findViewById<View>(R.id.btnRefreshScan).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            lastFrameHash = 0L
            lastAiSignature = ""
            orbView?.updateState(OrbMood.SCANNING, "Scanning...")
            Toast.makeText(this, "AIRA rescanning chat...", Toast.LENGTH_SHORT).show()
        }

        root.findViewById<View>(R.id.btnShareStory).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            hideExpandedCard()
            StoryCardGenerator.shareStoryCard(this, AiraStateBus.state.value)
        }

        // In-Card Vibe Switcher Pills
        val vibeMap = mapOf(
            R.id.chipOverlayRizz to "rizz",
            R.id.chipOverlayNonchalant to "nonchalant",
            R.id.chipOverlaySavage to "savage",
            R.id.chipOverlaySweet to "sweet"
        )
        vibeMap.forEach { (id, personaKey) ->
            root.findViewById<TextView>(id).setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
                    .edit().putString("persona", personaKey).apply()
                AiraStateBus.update { it.copy(activePersona = personaKey) }
                renderExpandedCard()
                triggerAiRefresh(forceRegen = true)
            }
        }

        root.findViewById<View>(R.id.btnRegenReplies).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            triggerAiRefresh(forceRegen = true)
        }

        // ZERO COPY-PASTE! Live-type straight into chat via AIRA Keyboard!
        val replyIds = listOf(R.id.tvReply1, R.id.tvReply2, R.id.tvReply3)
        replyIds.forEachIndexed { idx, id ->
            root.findViewById<TextView>(id).setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                val reply = AiraStateBus.state.value.ai.replies.getOrNull(idx)?.text ?: return@setOnClickListener
                AiraStateBus.requestLiveType(reply)
                if (!AiraStateBus.isKeyboardActive) {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                    Toast.makeText(this, "Pick AIRA Keyboard — auto-typing reply ✨", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "AIRA typing live ✨", Toast.LENGTH_SHORT).show()
                }
                hideExpandedCard()
            }
        }

        expandedView = root
        isExpanded = true
        windowManager.addView(root, params)
        renderExpandedCard()

        // Smooth Spring Enter Animation
        glassCard.alpha = 0f
        glassCard.scaleX = 0.88f
        glassCard.scaleY = 0.88f
        glassCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220L).start()
    }

    private fun hideExpandedCard() {
        val root = expandedView ?: return
        expandedView = null
        isExpanded = false
        val glassCard = root.findViewById<View>(R.id.overlayGlassCard)
        glassCard.animate().alpha(0f).scaleX(0.90f).scaleY(0.90f).setDuration(150L).withEndAction {
            try { windowManager.removeView(root) } catch (_: Exception) {}
        }.start()
    }

    private fun triggerAiRefresh(forceRegen: Boolean) {
        val s = AiraStateBus.state.value
        if (s.recentBubbles.isEmpty()) return
        regenCounter += 1
        val salt = if (forceRegen) regenCounter.toString() else ""
        orbView?.updateState(OrbMood.SCANNING, "Thinking...")
        scope.launch(Dispatchers.Default) {
            val prefs = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
            val workerUrl = prefs.getString("worker_url", AiraApiClient.DEFAULT_WORKER_URL)
                ?: AiraApiClient.DEFAULT_WORKER_URL
            val persona = prefs.getString("persona", "rizz") ?: "rizz"
            val customStyle = prefs.getString("custom_style", "") ?: ""
            val prevMemory = memoryStore.getByContact(s.contactName)

            val ai = AiraApiClient.analyze(
                workerBaseUrl = workerUrl,
                bubbles = s.recentBubbles,
                persona = persona,
                customStyle = customStyle,
                memorySummary = prevMemory?.memoryNote.orEmpty(),
                local = s.local,
                regenerateSalt = salt
            )
            launch(Dispatchers.Main) {
                AiraStateBus.update { it.copy(ai = ai) }
                orbView?.updateState(
                    s.local.mood,
                    "${s.local.interestScore}% • ${LocalSignalEngine.formatWait(s.local.optimalWaitMinutes)}"
                )
                renderExpandedCard()
            }
        }
    }

    private fun renderExpandedCard() {
        val card = expandedView ?: return
        val s = AiraStateBus.state.value
        card.findViewById<TextView>(R.id.tvOverlayTitle).text = "AIRA • ${s.contactName.uppercase()}"
        card.findViewById<TextView>(R.id.tvSourceBadge).text =
            if (s.ai.source == "ai-live") "✨ LIVE AI" else "LOCAL"
        card.findViewById<TextView>(R.id.tvInterestScore).text = "${s.local.interestScore}%"
        card.findViewById<TextView>(R.id.tvWaitTimer).text = LocalSignalEngine.formatWait(s.local.optimalWaitMinutes)
        card.findViewById<TextView>(R.id.tvGhostRisk).text = "${s.local.ghostRiskPercent}%"
        card.findViewById<TextView>(R.id.tvEffortAndVibe).text =
            "${s.ai.vibeLabel} (${s.ai.flirtScore}% Flirt) • You ${s.local.youEffortPercent}% vs Them ${s.local.themEffortPercent}%"
        card.findViewById<TextView>(R.id.tvAsliMatlab).text = "Asli Matlab: ${s.ai.asliMatlab}"
        card.findViewById<TextView>(R.id.tvFlags).text = s.ai.flags.joinToString("   ") {
            val dot = if (it.type == "red") "🚩" else "💚"
            "$dot ${it.label}"
        }

        val activePersona = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
            .getString("persona", "rizz") ?: "rizz"
        val pills = listOf(
            R.id.chipOverlayRizz to "rizz",
            R.id.chipOverlayNonchalant to "nonchalant",
            R.id.chipOverlaySavage to "savage",
            R.id.chipOverlaySweet to "sweet"
        )
        pills.forEach { (id, key) ->
            val tv = card.findViewById<TextView>(id)
            tv.setBackgroundResource(if (key == activePersona) R.drawable.bg_vibe_pill_active else R.drawable.bg_vibe_pill)
        }

        val replyIds = listOf(R.id.tvReply1, R.id.tvReply2, R.id.tvReply3)
        replyIds.forEachIndexed { idx, id ->
            val tv = card.findViewById<TextView>(id)
            val rep = s.ai.replies.getOrNull(idx)
            if (rep != null) {
                tv.visibility = View.VISIBLE
                tv.text = "✨ ${rep.style}: ${rep.text}"
            } else {
                tv.visibility = View.GONE
            }
        }
    }

    private fun startPixelDiffWatcher() {
        watchJob?.cancel()
        watchJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(1200L)
                val bmp = captureLatestBitmap() ?: continue
                val hash = computeFastCenterHash(bmp)
                if (hash == lastFrameHash) {
                    bmp.recycle()
                    continue
                }
                lastFrameHash = hash

                val parsed = ChatOcrParser.parseBitmap(bmp)
                bmp.recycle()
                if (parsed.bubbles.isEmpty()) continue

                val prevMemory = memoryStore.getByContact(parsed.contactName)
                val baseLocal = LocalSignalEngine.analyze(parsed.bubbles, prevMemory?.lastInterest)
                val realLatency = AiraStateBus.getRealLatencyMinutes(parsed.contactName)
                val local = if (realLatency != null) {
                    baseLocal.copy(avgThemReplyMin = realLatency)
                } else baseLocal

                launch(Dispatchers.Main) {
                    AiraStateBus.update {
                        it.copy(
                            contactName = parsed.contactName,
                            local = local,
                            recentBubbles = parsed.bubbles
                        )
                    }
                    orbView?.updateState(
                        local.mood,
                        "${local.interestScore}% • ${LocalSignalEngine.formatWait(local.optimalWaitMinutes)}",
                        local.quickReaction
                    )
                    renderExpandedCard()
                }

                val signature = parsed.bubbles.takeLast(5).joinToString("|") { it.text }
                if (signature != lastAiSignature) {
                    lastAiSignature = signature
                    val prefs = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
                    val workerUrl = prefs.getString("worker_url", AiraApiClient.DEFAULT_WORKER_URL)
                        ?: AiraApiClient.DEFAULT_WORKER_URL
                    val persona = prefs.getString("persona", "rizz") ?: "rizz"
                    val customStyle = prefs.getString("custom_style", "") ?: ""

                    val ai = AiraApiClient.analyze(
                        workerBaseUrl = workerUrl,
                        bubbles = parsed.bubbles,
                        persona = persona,
                        customStyle = customStyle,
                        memorySummary = prevMemory?.memoryNote.orEmpty(),
                        local = local
                    )

                    memoryStore.upsert(
                        ContactMemory(
                            contactKey = parsed.contactName,
                            lastInterest = local.interestScore,
                            avgReplyMin = local.avgThemReplyMin,
                            memoryNote = ai.memoryNote.ifBlank { prevMemory?.memoryNote.orEmpty() },
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )

                    launch(Dispatchers.Main) {
                        AiraStateBus.update { it.copy(ai = ai) }
                        renderExpandedCard()
                    }
                }
            }
        }
    }

    private fun captureLatestBitmap(): Bitmap? {
        val img = try { imageReader?.acquireLatestImage() } catch (_: Exception) { null } ?: return null
        return try {
            val plane = img.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * img.width
            val rawBmp = Bitmap.createBitmap(
                img.width + rowPadding / pixelStride,
                img.height,
                Bitmap.Config.ARGB_8888
            )
            rawBmp.copyPixelsFromBuffer(buffer)
            val cropped = Bitmap.createBitmap(rawBmp, 0, 0, img.width, img.height)
            rawBmp.recycle()
            cropped
        } catch (_: Exception) {
            null
        } finally {
            img.close()
        }
    }

    private fun computeFastCenterHash(bmp: Bitmap): Long {
        var h = 1125899906842597L
        val stepX = (bmp.width / 10).coerceAtLeast(1)
        val stepY = (bmp.height / 14).coerceAtLeast(1)
        var y = (bmp.height * 0.16f).toInt()
        val endY = (bmp.height * 0.82f).toInt()
        while (y < endY) {
            var x = (bmp.width * 0.08f).toInt()
            val endX = (bmp.width * 0.92f).toInt()
            while (x < endX) {
                val px = bmp.getPixel(x, y)
                h = 31L * h + (px and 0x00F0F0F0)
                x += stepX
            }
            y += stepY
        }
        return h
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "AIRA Live Wingman", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AIRA Cute Wingman Active")
            .setContentText("Tap Pink Bubble anytime for live vibe & replies")
            .setSmallIcon(R.drawable.ic_aira_launcher)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        watchJob?.cancel()
        mainHandler.removeCallbacks(autoTuckRunnable)
        hideExpandedCard()
        showCloseZone(false)
        orbView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        orbView = null
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        AiraStateBus.update { it.copy(isRunning = false, isOrbVisible = false) }
        scope.cancel()
    }
}
