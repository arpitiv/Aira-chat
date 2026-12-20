package com.aira.radar

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.aira.radar.data.AiraMemoryStore
import com.aira.radar.data.AiraStateBus
import com.aira.radar.net.AiraApiClient
import com.aira.radar.service.AiraNotificationListener
import com.aira.radar.service.ScreenWatchService
import com.aira.radar.ui.CuteAiraOrbView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val pollHandler = Handler(Looper.getMainLooper())
    private lateinit var memoryStore: AiraMemoryStore

    private lateinit var heroOrb: CuteAiraOrbView
    private lateinit var llSetupGate: LinearLayout
    private lateinit var llMainDashboard: LinearLayout
    private lateinit var tvSetupProgress: TextView
    private lateinit var tvStep1Badge: TextView
    private lateinit var btnStep1Restricted: TextView
    private lateinit var btnStep2Overlay: TextView
    private lateinit var btnStep3Keyboard: TextView
    private lateinit var btnStep4Notif: TextView

    private lateinit var tvRadarStatus: TextView
    private lateinit var btnToggleRadar: TextView
    private lateinit var btnSwitchKeyboard: TextView
    private lateinit var etCustomStyle: EditText
    private lateinit var btnSaveVibe: TextView
    private lateinit var tvMemoryList: TextView
    private lateinit var btnClearMemory: TextView

    private var waitingForOverlay = false
    private var waitingForNotif = false

    private val pollAutoReturn = object : Runnable {
        override fun run() {
            val doneOverlay = waitingForOverlay && Settings.canDrawOverlays(this@MainActivity)
            val doneNotif = waitingForNotif && isNotificationListenerEnabled()
            if (doneOverlay || doneNotif) {
                waitingForOverlay = false
                waitingForNotif = false
                val back = Intent(this@MainActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(back)
            } else if (waitingForOverlay || waitingForNotif) {
                pollHandler.postDelayed(this, 600L)
            }
        }
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val svcIntent = Intent(this, ScreenWatchService::class.java).apply {
                putExtra(ScreenWatchService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenWatchService.EXTRA_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, svcIntent)
        } else {
            Toast.makeText(this, "Screen watch cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        memoryStore = AiraMemoryStore(this)

        // Ensure default live Worker URL is saved automatically
        val prefs = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
        if (prefs.getString("worker_url", "").isNullOrBlank()) {
            prefs.edit().putString("worker_url", AiraApiClient.DEFAULT_WORKER_URL).apply()
        }

        bindViews()
        setupListeners()
        observeRadarState()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        waitingForOverlay = false
        waitingForNotif = false
        pollHandler.removeCallbacks(pollAutoReturn)
        refreshSetupGate()
        refreshMemoryVault()
    }

    private fun bindViews() {
        heroOrb = findViewById(R.id.heroOrbView)
        heroOrb.setBadgeVisible(false)
        llSetupGate = findViewById(R.id.llSetupGate)
        llMainDashboard = findViewById(R.id.llMainDashboard)
        tvSetupProgress = findViewById(R.id.tvSetupProgress)
        tvStep1Badge = findViewById(R.id.tvStep1Badge)
        btnStep1Restricted = findViewById(R.id.btnStep1Restricted)
        btnStep2Overlay = findViewById(R.id.btnStep2Overlay)
        btnStep3Keyboard = findViewById(R.id.btnStep3Keyboard)
        btnStep4Notif = findViewById(R.id.btnStep4Notif)

        tvRadarStatus = findViewById(R.id.tvRadarStatus)
        btnToggleRadar = findViewById(R.id.btnToggleRadar)
        btnSwitchKeyboard = findViewById(R.id.btnSwitchKeyboard)
        etCustomStyle = findViewById(R.id.etCustomStyle)
        btnSaveVibe = findViewById(R.id.btnSaveVibe)
        tvMemoryList = findViewById(R.id.tvMemoryList)
        btnClearMemory = findViewById(R.id.btnClearMemory)

        val prefs = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
        etCustomStyle.setText(prefs.getString("custom_style", "") ?: "")
        updateVibePills(prefs.getString("persona", "rizz") ?: "rizz")
    }

    private fun attachSpringTap(view: View, onClick: () -> Unit) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
        view.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    private fun setupListeners() {
        heroOrb.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            heroOrb.pokeReaction()
        }

        // Step 1: Direct App Info page for Restricted Settings
        attachSpringTap(btnStep1Restricted) {
            getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean("step1_opened", true).apply()
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            startActivity(intent)
        }

        // Step 2: Overlay Permission + Auto-Return
        attachSpringTap(btnStep2Overlay) {
            if (!Settings.canDrawOverlays(this)) {
                waitingForOverlay = true
                pollHandler.postDelayed(pollAutoReturn, 700L)
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(intent)
            }
        }

        // Step 3: AIRA Keyboard Enable / Select
        attachSpringTap(btnStep3Keyboard) {
            if (!isAiraKeyboardEnabled()) {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } else {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }

        // Step 4: Notification Access + Auto-Return
        attachSpringTap(btnStep4Notif) {
            if (!isNotificationListenerEnabled()) {
                waitingForNotif = true
                pollHandler.postDelayed(pollAutoReturn, 700L)
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        // Dashboard Controls
        attachSpringTap(btnToggleRadar) {
            if (AiraStateBus.state.value.isRunning) {
                stopService(Intent(this, ScreenWatchService::class.java))
            } else {
                val projMgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projectionLauncher.launch(projMgr.createScreenCaptureIntent())
            }
        }

        attachSpringTap(btnSwitchKeyboard) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        val vibeMap = mapOf(
            R.id.pillRizz to "rizz",
            R.id.pillNonchalant to "nonchalant",
            R.id.pillSavage to "savage",
            R.id.pillSweet to "sweet"
        )
        vibeMap.forEach { (id, key) ->
            attachSpringTap(findViewById(id)) {
                getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
                    .edit().putString("persona", key).apply()
                AiraStateBus.update { it.copy(activePersona = key) }
                updateVibePills(key)
            }
        }

        attachSpringTap(btnSaveVibe) {
            val custom = etCustomStyle.text.toString().trim()
            getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
                .edit().putString("custom_style", custom).apply()
            Toast.makeText(this, "AIRA vibe saved ✨", Toast.LENGTH_SHORT).show()
        }

        attachSpringTap(btnClearMemory) {
            memoryStore.clearAll()
            refreshMemoryVault()
            Toast.makeText(this, "Local memory cleared", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshSetupGate() {
        val prefs = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasKeyboard = isAiraKeyboardEnabled()
        val hasNotif = isNotificationListenerEnabled()
        val step1Done = hasOverlay || hasNotif || prefs.getBoolean("step1_opened", false)

        val doneCount = listOf(step1Done, hasOverlay, hasKeyboard, hasNotif).count { it }
        tvSetupProgress.text = "$doneCount / 4 Ready"

        tvStep1Badge.text = if (step1Done) "✓" else "1"
        btnStep1Restricted.text = if (step1Done) "Restricted Settings Ready ✓" else "Open AIRA App Info (1-Tap)"

        btnStep2Overlay.text = if (hasOverlay) "Done ✓" else "Allow"
        btnStep2Overlay.setBackgroundResource(if (hasOverlay) R.drawable.bg_btn_glass else R.drawable.bg_btn_pink_glow)

        btnStep3Keyboard.text = if (hasKeyboard) "Done ✓" else "Enable"
        btnStep3Keyboard.setBackgroundResource(if (hasKeyboard) R.drawable.bg_btn_glass else R.drawable.bg_btn_pink_glow)

        btnStep4Notif.text = if (hasNotif) "Done ✓" else "Allow"
        btnStep4Notif.setBackgroundResource(if (hasNotif) R.drawable.bg_btn_glass else R.drawable.bg_btn_pink_glow)

        val allGranted = hasOverlay && hasKeyboard && hasNotif
        if (allGranted) {
            llSetupGate.visibility = View.GONE
            llMainDashboard.visibility = View.VISIBLE
            // App kholte hi Cute Pink Bubble aa jaye!
            if (!AiraStateBus.state.value.isOrbVisible) {
                val wakeIntent = Intent(this, ScreenWatchService::class.java).apply {
                    action = ScreenWatchService.ACTION_SHOW_ORB_IDLE
                }
                ContextCompat.startForegroundService(this, wakeIntent)
            }
        } else {
            llSetupGate.visibility = View.VISIBLE
            llMainDashboard.visibility = View.GONE
        }
    }

    private fun isAiraKeyboardEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_INPUT_METHODS).orEmpty()
        return enabled.contains(packageName)
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        val cn = ComponentName(this, AiraNotificationListener::class.java).flattenToString()
        return flat.contains(cn) || flat.contains(packageName)
    }

    private fun updateVibePills(activeKey: String) {
        val pills = listOf(
            R.id.pillRizz to "rizz",
            R.id.pillNonchalant to "nonchalant",
            R.id.pillSavage to "savage",
            R.id.pillSweet to "sweet"
        )
        pills.forEach { (id, key) ->
            findViewById<TextView>(id).setBackgroundResource(
                if (key == activeKey) R.drawable.bg_vibe_pill_active else R.drawable.bg_vibe_pill
            )
        }
    }

    private fun observeRadarState() {
        scope.launch {
            AiraStateBus.state.collectLatest { s ->
                if (s.isRunning) {
                    tvRadarStatus.text = "LIVE • ${s.contactName} (${s.local.interestScore}%)"
                    btnToggleRadar.text = "STOP"
                } else {
                    tvRadarStatus.text = "Cute Pink Bubble Ready • Tap START to scan chats"
                    btnToggleRadar.text = "START"
                }
                refreshMemoryVault()
            }
        }
    }

    private fun refreshMemoryVault() {
        val items = memoryStore.listAll()
        val deleted = AiraStateBus.state.value.deletedAlerts
        val sb = StringBuilder()
        if (deleted.isNotEmpty()) {
            sb.append("🕵️ Deleted Messages Caught:\n")
            deleted.forEach { sb.append("• ").append(it).append("\n") }
            sb.append("\n")
        }
        if (items.isEmpty()) {
            if (sb.isEmpty()) {
                sb.append("Open WhatsApp, Instagram, or Snapchat with AIRA active to see live chemistry memory.")
            }
        } else {
            items.forEach {
                sb.append("• ${it.contactKey} — ${it.lastInterest}% (avg ${String.format("%.1fm", it.avgReplyMin)})\n")
                if (it.memoryNote.isNotBlank()) sb.append("  ${it.memoryNote}\n")
            }
        }
        tvMemoryList.text = sb.toString().trim()
    }

    override fun onDestroy() {
        super.onDestroy()
        pollHandler.removeCallbacks(pollAutoReturn)
        scope.cancel()
    }
}
