package com.aira.radar

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.aira.radar.data.AiraMemoryStore
import com.aira.radar.data.AiraStateBus
import com.aira.radar.engine.ForegroundAppGuard
import com.aira.radar.service.ScreenWatchService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var memoryStore: AiraMemoryStore

    private lateinit var tvRadarStatus: TextView
    private lateinit var btnToggleRadar: Button
    private lateinit var btnEnableKeyboard: Button
    private lateinit var btnChatAppsOnly: Button
    private lateinit var rgPersona: RadioGroup
    private lateinit var etCustomStyle: EditText
    private lateinit var etWorkerUrl: EditText
    private lateinit var btnSaveSettings: Button
    private lateinit var btnClearMemory: Button
    private lateinit var tvMemoryList: TextView

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { startMediaProjectionFlow() }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val svcIntent = Intent(this, ScreenWatchService::class.java).apply {
                putExtra(ScreenWatchService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenWatchService.EXTRA_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, svcIntent)
            Toast.makeText(this, "AIRA Orb Active! Open WhatsApp or IG.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Screen Watch cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        memoryStore = AiraMemoryStore(this)

        tvRadarStatus = findViewById(R.id.tvRadarStatus)
        btnToggleRadar = findViewById(R.id.btnToggleRadar)
        btnEnableKeyboard = findViewById(R.id.btnEnableKeyboard)
        btnChatAppsOnly = findViewById(R.id.btnChatAppsOnly)
        rgPersona = findViewById(R.id.rgPersona)
        etCustomStyle = findViewById(R.id.etCustomStyle)
        etWorkerUrl = findViewById(R.id.etWorkerUrl)
        btnSaveSettings = findViewById(R.id.btnSaveSettings)
        btnClearMemory = findViewById(R.id.btnClearMemory)
        tvMemoryList = findViewById(R.id.tvMemoryList)

        loadSettings()
        refreshMemoryList()

        btnToggleRadar.setOnClickListener {
            if (AiraStateBus.state.value.isRunning) {
                stopService(Intent(this, ScreenWatchService::class.java))
            } else {
                saveSettings(silent = true)
                requestJustInTimePermissions()
            }
        }

        btnEnableKeyboard.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            Toast.makeText(this, "Enable 'AIRA Wingman Keyboard' for 1-tap live typing", Toast.LENGTH_LONG).show()
        }

        btnChatAppsOnly.setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Toast.makeText(this, "Allow Usage Access for AIRA to auto-hide outside chat apps", Toast.LENGTH_LONG).show()
        }

        btnSaveSettings.setOnClickListener { saveSettings(silent = false) }

        btnClearMemory.setOnClickListener {
            memoryStore.clearAll()
            refreshMemoryList()
            Toast.makeText(this, "Local memory cleared", Toast.LENGTH_SHORT).show()
        }

        scope.launch {
            AiraStateBus.state.collectLatest { s ->
                if (s.isRunning) {
                    tvRadarStatus.text = "ACTIVE • Cute Orb floating (${s.local.interestScore}%)"
                    btnToggleRadar.text = "STOP"
                } else {
                    tvRadarStatus.text = "OFF • 0% background battery"
                    btnToggleRadar.text = "START"
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshMemoryList()
        btnChatAppsOnly.text = if (ForegroundAppGuard.hasUsageAccess(this)) {
            "Chat-Apps-Only Auto-Hide: ACTIVE ✓"
        } else {
            "Enable Chat-Apps-Only Auto-Hide (WhatsApp / IG / Snap)"
        }
    }

    private fun requestJustInTimePermissions() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Display over other apps' for AIRA Cute Orb", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        startMediaProjectionFlow()
    }

    private fun startMediaProjectionFlow() {
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun loadSettings() {
        val prefs = getSharedPreferences("aira_prefs", Context.MODE_PRIVATE)
        etWorkerUrl.setText(prefs.getString("worker_url", ""))
        etCustomStyle.setText(prefs.getString("custom_style", ""))
        when (prefs.getString("persona", "nonchalant")) {
            "rizz" -> rgPersona.check(R.id.rbRizz)
            "savage" -> rgPersona.check(R.id.rbSavage)
            "sweet" -> rgPersona.check(R.id.rbSweet)
            else -> rgPersona.check(R.id.rbNonchalant)
        }
    }

    private fun saveSettings(silent: Boolean) {
        val persona = when (rgPersona.checkedRadioButtonId) {
            R.id.rbRizz -> "rizz"
            R.id.rbSavage -> "savage"
            R.id.rbSweet -> "sweet"
            else -> "nonchalant"
        }
        getSharedPreferences("aira_prefs", Context.MODE_PRIVATE).edit()
            .putString("worker_url", etWorkerUrl.text.toString().trim())
            .putString("custom_style", etCustomStyle.text.toString().trim())
            .putString("persona", persona)
            .apply()
        if (!silent) {
            Toast.makeText(this, "AIRA settings saved", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshMemoryList() {
        val list = memoryStore.getAll()
        if (list.isEmpty()) {
            tvMemoryList.text = "No chats analyzed yet. Start Live Chat Radar and open WhatsApp or Instagram."
        } else {
            tvMemoryList.text = list.joinToString("\n\n") { m ->
                "• ${m.contactKey} — Interest ${m.lastInterest}% (avg ${String.format("%.1f", m.avgReplyMin)}m)\n  ${m.memoryNote}"
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
