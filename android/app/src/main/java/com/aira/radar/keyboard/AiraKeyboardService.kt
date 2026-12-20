package com.aira.radar.keyboard

import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.aira.radar.R
import com.aira.radar.data.AiraStateBus
import com.aira.radar.engine.LocalSignalEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AiraKeyboardService : InputMethodService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var rootView: View? = null
    private var typingJob: Job? = null
    private var capsOn = false
    private var symbolsMode = false

    private val letterRows = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("⇧", "z", "x", "c", "v", "b", "n", "m", "⌫"),
        listOf("123", ",", "SPACE", ".", "↵")
    )

    private val symbolRows = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "₹", "_", "&", "-", "+", "(", ")"),
        listOf("ABC", "*", "\"", "'", ":", ";", "!", "?", "⌫"),
        listOf("ABC", ",", "SPACE", ".", "↵")
    )

    override fun onCreateInputView(): View {
        val view = LayoutInflater.from(this).inflate(R.layout.view_keyboard, null)
        rootView = view
        buildKeys()
        observeState()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        AiraStateBus.isKeyboardActive = true
        val queued = AiraStateBus.consumePendingLiveType()
        if (!queued.isNullOrBlank()) {
            liveTypeReply(queued)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        AiraStateBus.isKeyboardActive = false
    }

    private fun observeState() {
        scope.launch {
            AiraStateBus.state.collectLatest { s ->
                val v = rootView ?: return@collectLatest
                val pill = v.findViewById<TextView>(R.id.tvKbVibePill)
                pill.text = if (s.isRunning) {
                    "AIRA • ${s.local.interestScore}% • ${LocalSignalEngine.formatWait(s.local.optimalWaitMinutes)}"
                } else {
                    "AIRA • Ready"
                }

                val chipBox = v.findViewById<LinearLayout>(R.id.llKbReplyChips)
                chipBox.removeAllViews()
                val replies = s.ai.replies.ifEmpty {
                    listOf(
                        com.aira.radar.model.SuggestedReply("Smooth", "acha wait, ye wali side pehli baar dekh raha hu"),
                        com.aira.radar.model.SuggestedReply("Playful", "itna smooth mat bano warna aadat lag jayegi")
                    )
                }
                replies.forEach { rep ->
                    val chip = TextView(this@AiraKeyboardService).apply {
                        text = "✨ ${rep.text}"
                        textSize = 12f
                        setTextColor(android.graphics.Color.WHITE)
                        setBackgroundResource(R.drawable.bg_chip)
                        setPadding(24, 12, 24, 12)
                        val lp = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = 12 }
                        layoutParams = lp
                        setOnClickListener {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            liveTypeReply(rep.text)
                        }
                    }
                    chipBox.addView(chip)
                }
            }
        }

        scope.launch {
            AiraStateBus.typeRequest.collectLatest { text ->
                if (currentInputConnection != null) {
                    AiraStateBus.consumePendingLiveType()
                    liveTypeReply(text)
                }
            }
        }
    }

    private fun liveTypeReply(text: String) {
        val ic = currentInputConnection ?: return
        typingJob?.cancel()
        typingJob = scope.launch {
            for (ch in text) {
                ic.commitText(ch.toString(), 1)
                delay(24L)
            }
        }
    }

    private fun buildKeys() {
        val container = rootView?.findViewById<LinearLayout>(R.id.llKeyboardRows) ?: return
        container.removeAllViews()
        val rows = if (symbolsMode) symbolRows else letterRows

        rows.forEach { row ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8 }
            }
            row.forEach { rawKey ->
                val display = when {
                    rawKey == "SPACE" -> "AIRA"
                    capsOn && rawKey.length == 1 && rawKey[0].isLetter() -> rawKey.uppercase()
                    else -> rawKey
                }
                val weight = when (rawKey) {
                    "SPACE" -> 4.2f
                    "⇧", "⌫", "123", "ABC", "↵" -> 1.5f
                    else -> 1f
                }
                val keyBtn = TextView(this).apply {
                    text = display
                    textSize = if (rawKey == "SPACE") 13f else 16f
                    setTextColor(android.graphics.Color.WHITE)
                    gravity = Gravity.CENTER
                    setBackgroundResource(R.drawable.bg_key)
                    layoutParams = LinearLayout.LayoutParams(0, 118, weight).apply {
                        marginStart = 4
                        marginEnd = 4
                    }
                    setOnClickListener {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        handleKey(rawKey)
                    }
                }
                rowLayout.addView(keyBtn)
            }
            container.addView(rowLayout)
        }
    }

    private fun handleKey(key: String) {
        val ic = currentInputConnection ?: return
        when (key) {
            "⌫" -> ic.deleteSurroundingText(1, 0)
            "SPACE" -> ic.commitText(" ", 1)
            "⇧" -> {
                capsOn = !capsOn
                buildKeys()
            }
            "123" -> {
                symbolsMode = true
                buildKeys()
            }
            "ABC" -> {
                symbolsMode = false
                buildKeys()
            }
            "↵" -> {
                val handled = ic.performEditorAction(EditorInfo.IME_ACTION_SEND)
                if (!handled) {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                }
            }
            else -> {
                val out = if (capsOn && key.length == 1 && key[0].isLetter()) key.uppercase() else key
                ic.commitText(out, 1)
                if (capsOn) {
                    capsOn = false
                    buildKeys()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        AiraStateBus.isKeyboardActive = false
        scope.cancel()
    }
}
