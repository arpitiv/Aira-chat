package com.aira.radar.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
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
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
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
import com.aira.radar.engine.ForegroundAppGuard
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
    private var lastKnownPkg: String? = null

    private val autoTuckRunnable = Runnable {
        orbView?.animate()?.alpha(0.55f)?.setDuration(300)?.start()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        memoryStore = AiraMemoryStore(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (resultCode == Activity.RESULT_OK && data != null) {
            setupProjection(resultCode, data)
            setupFloatingOrb()
            startPixelDiffWatcher()
            AiraStateBus.update { it.copy(isRunning = true) }
        } else {
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun setupProjection(resultCode: Int, data: Intent) {
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mgr.getMediaProjection(resultCode, data) ?: run {
            stopSelf()
            return
        }
        mediaProjection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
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
        if (orbView != null) return
        val density = resources.displayMetrics.density
        val orbSizePx = (86 * density).toInt()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            orbSizePx,
            (orbSizePx * 1.15f).toInt(),
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - orbSizePx - (10 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.35f).toInt()
        }
        orbParams = params

        val view = CuteAiraOrbView(this)
        orbView = view

        var startX = 0
        var startY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var dragging = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    mainHandler.removeCallbacks(autoTuckRunnable)
                    view.alpha = 1f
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
                    }
                    params.x = startX + dx
                    params.y = startY + dy
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    showCloseZone(false)
                    val screenH = resources.displayMetrics.heightPixels
                    if (dragging && event.rawY > screenH * 0.84f) {
                        stopSelf()
                        return@setOnTouchListener true
                    }
                    if (!dragging) {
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
        val targetX = if (params.x + view.width / 2 < screenW / 2) {
            margin
        } else {
            screenW - view.width - margin
        }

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
        if (isExpanded) {
            hideExpandedCard()
        } else {
            showExpandedCard()
        }
    }

    private fun showExpandedCard() {
        if (expandedView != null) return
        val card = LayoutInflater.from(this).inflate(R.layout.overlay_expanded_card, null)
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (76 * resources.displayMetrics.density).toInt()
        }

        card.findViewById<View>(R.id.btnOverlayCollapse).setOnClickListener { hideExpandedCard() }
        card.findViewById<View>(R.id.btnOverlayStop).setOnClickListener { stopSelf() }
        card.findViewById<View>(R.id.btnRefreshScan).setOnClickListener {
            lastFrameHash = 0L
            orbView?.updateState(OrbMood.SCANNING, "...")
        }
        card.findViewById<View>(R.id.btnShareStory).setOnClickListener {
            hideExpandedCard()
            StoryCardGenerator.shareStoryCard(this, AiraStateBus.state.value)
        }

        val replyIds = listOf(R.id.tvReply1, R.id.tvReply2, R.id.tvReply3)
        replyIds.forEachIndexed { idx, id ->
            card.findViewById<TextView>(id).setOnClickListener {
                val reply = AiraStateBus.state.value.ai.replies.getOrNull(idx)?.text ?: return@setOnClickListener
                AiraStateBus.requestLiveType(reply)
                val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("AIRA Reply", reply))
                Toast.makeText(this, "AIRA typing reply...", Toast.LENGTH_SHORT).show()
                hideExpandedCard()
            }
        }

        expandedView = card
        isExpanded = true
        windowManager.addView(card, params)
        renderExpandedCard()
    }

    private fun hideExpandedCard() {
        expandedView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        expandedView = null
        isExpanded = false
    }

    private fun renderExpandedCard() {
        val card = expandedView ?: return
        val s = AiraStateBus.state.value
        card.findViewById<TextView>(R.id.tvOverlayTitle).text = "AIRA • ${s.contactName.uppercase()}"
        card.findViewById<TextView>(R.id.tvInterestScore).text = "${s.local.interestScore}%"
        card.findViewById<TextView>(R.id.tvWaitTimer).text = LocalSignalEngine.formatWait(s.local.optimalWaitMinutes)
        card.findViewById<TextView>(R.id.tvGhostRisk).text = "${s.local.ghostRiskPercent}%"
        card.findViewById<TextView>(R.id.tvEffortAndVibe).text =
            "${s.ai.vibeLabel} (${s.ai.flirtScore}% Flirt) • You ${s.local.youEffortPercent}% vs Them ${s.local.themEffortPercent}%"
        card.findViewById<TextView>(R.id.tvAsliMatlab).text = "Asli Matlab: ${s.ai.asliMatlab}"
        card.findViewById<TextView>(R.id.tvFlags).text = s.ai.flags.joinToString("   ") {
            val dot = if (it.type == "red") "🔴" else "🟢"
            "$dot ${it.label}"
        }

        val replyIds = listOf(R.id.tvReply1, R.id.tvReply2, R.id.tvReply3)
        replyIds.forEachIndexed { idx, id ->
            val tv = card.findViewById<TextView>(id)
            val rep = s.ai.replies.getOrNull(idx)
            if (rep != null) {
                tv.visibility = View.VISIBLE
                tv.text = "⚡ ${rep.style}: ${rep.text}"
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
                val (allowedApp, detectedPkg) = ForegroundAppGuard.isAllowedChatApp(this@ScreenWatchService, lastKnownPkg)
                lastKnownPkg = detectedPkg
                if (!allowedApp) {
                    launch(Dispatchers.Main) {
                        orbView?.visibility = View.GONE
                        hideExpandedCard()
                    }
                    continue
                } else {
                    launch(Dispatchers.Main) {
                        if (orbView?.visibility != View.VISIBLE) {
                            orbView?.visibility = View.VISIBLE
                        }
                    }
                }
                val bmp = captureLatestBitmap() ?: continue
                val hash = computeFastCenterHash(bmp)
                if (hash == lastFrameHash) {
                    bmp.recycle()
                    continue
                }
                lastFrameHash = hash

                // 0-Delay Local OCR + 6-Signal Engine
                val parsed = ChatOcrParser.parseBitmap(bmp)
                bmp.recycle()
                if (parsed.bubbles.isEmpty()) continue

                val prevMemory = memoryStore.getByContact(parsed.contactName)
                val local = LocalSignalEngine.analyze(parsed.bubbles, prevMemory?.lastInterest)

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

                // Trigger Layer 2 AI only when visible chat text actually changes
                val signature = parsed.bubbles.takeLast(4).joinToString("|") { it.text }
                if (signature != lastAiSignature) {
                    lastAiSignature = signature
                    val prefs = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
                    val workerUrl = prefs.getString("worker_url", "") ?: ""
                    val persona = prefs.getString("persona", "nonchalant") ?: "nonchalant"
                    val customStyle = prefs.getString("custom_style", "") ?: ""

                    val ai = AiraApiClient.analyze(
                        workerBaseUrl = workerUrl,
                        bubbles = parsed.bubbles,
                        persona = persona,
                        customStyle = customStyle,
                        memorySummary = prevMemory?.memoryNote ?: "",
                        local = local
                    )

                    memoryStore.upsert(
                        ContactMemory(
                            contactKey = parsed.contactName,
                            lastInterest = local.interestScore,
                            avgReplyMin = local.avgThemReplyMin,
                            memoryNote = ai.memoryNote.ifBlank { "Interest ${local.interestScore}%" },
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
        val reader = imageReader ?: return null
        val image = try { reader.acquireLatestImage() } catch (_: Exception) { null } ?: return null
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val rawBmp = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            rawBmp.copyPixelsFromBuffer(buffer)
            Bitmap.createBitmap(rawBmp, 0, 0, image.width, image.height).also {
                if (it != rawBmp) rawBmp.recycle()
            }
        } catch (_: Exception) {
            null
        } finally {
            image.close()
        }
    }

    private fun computeFastCenterHash(bmp: Bitmap): Long {
        var hash = 1125899906842597L
        val stepX = (bmp.width / 12).coerceAtLeast(8)
        val stepY = (bmp.height / 18).coerceAtLeast(8)
        val startY = (bmp.height * 0.2f).toInt()
        val endY = (bmp.height * 0.8f).toInt()
        var y = startY
        while (y < endY) {
            var x = stepX
            while (x < bmp.width - stepX) {
                hash = 31L * hash + (bmp.getPixel(x, y) ushr 4)
                x += stepX
            }
            y += stepY
        }
        return hash
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AIRA Live Chat Radar",
                NotificationManager.IMPORTANCE_LOW
            )
            val mgr = getSystemService(NotificationManager::class.java)
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AIRA Live Radar Active")
            .setContentText("Drag cute orb to X anytime to stop (0% battery when off)")
            .setSmallIcon(R.drawable.ic_aira_launcher)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        AiraStateBus.update { it.copy(isRunning = false) }
        watchJob?.cancel()
        scope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        hideExpandedCard()
        showCloseZone(false)
        orbView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        orbView = null
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
    }
}
