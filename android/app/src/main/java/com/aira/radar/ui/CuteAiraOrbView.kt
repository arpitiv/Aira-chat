package com.aira.radar.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import com.aira.radar.model.OrbMood
import kotlin.random.Random

class CuteAiraOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val handler = Handler(Looper.getMainLooper())
    private var mood: OrbMood = OrbMood.CHILL
    private var badgeText: String = "AIRA"
    private var toastText: String? = null
    private var blinkProgress: Float = 0f
    private var pulseScale: Float = 1f

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0C0C11")
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f
    }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val arcEyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EE14141C")
    }
    private val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 27f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val blinkRunnable = object : Runnable {
        override fun run() {
            runBlink()
            handler.postDelayed(this, Random.nextLong(2400L, 4600L))
        }
    }

    init {
        handler.postDelayed(blinkRunnable, 1800L)
    }

    fun updateState(newMood: OrbMood, badge: String, reaction: String? = null) {
        mood = newMood
        badgeText = badge
        if (!reaction.isNullOrBlank()) {
            toastText = reaction
            triggerReactionAnim(newMood == OrbMood.DRY)
            handler.removeCallbacks(clearToastRunnable)
            handler.postDelayed(clearToastRunnable, 1800L)
        }
        invalidate()
    }

    private val clearToastRunnable = Runnable {
        toastText = null
        invalidate()
    }

    private fun runBlink() {
        ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 170L
            addUpdateListener {
                blinkProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun triggerReactionAnim(isDry: Boolean) {
        if (isDry) {
            animate().translationX(-10f).setDuration(60).withEndAction {
                animate().translationX(10f).setDuration(60).withEndAction {
                    animate().translationX(0f).setDuration(70).start()
                }.start()
            }.start()
        } else {
            animate().scaleX(1.16f).scaleY(1.16f).setDuration(140)
                .setInterpolator(OvershootInterpolator())
                .withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                }.start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val orbRadius = width * 0.30f
        val cy = orbRadius + 16f

        val accentColor = when (mood) {
            OrbMood.HAPPY -> Color.parseColor("#FF6B9D")
            OrbMood.CHILL -> Color.parseColor("#E6FFF4")
            OrbMood.DRY -> Color.parseColor("#FF5C6C")
            OrbMood.SCANNING -> Color.parseColor("#A78BFA")
        }

        // Soft ambient glow ring
        glowPaint.color = accentColor
        glowPaint.alpha = 55
        canvas.drawCircle(cx, cy, orbRadius * 1.22f * pulseScale, glowPaint)

        // Main obsidian orb
        canvas.drawCircle(cx, cy, orbRadius, bodyPaint)

        // Crisp rim
        rimPaint.color = accentColor
        rimPaint.alpha = 220
        canvas.drawCircle(cx, cy, orbRadius, rimPaint)

        // Cute Expressive Eyes
        val eyeOffsetX = orbRadius * 0.34f
        val eyeY = cy - orbRadius * 0.04f
        val eyeRadiusX = orbRadius * 0.13f
        val eyeRadiusY = (orbRadius * 0.17f) * (1f - blinkProgress * 0.88f)

        when (mood) {
            OrbMood.HAPPY -> {
                val leftRect = RectF(cx - eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusX, cx - eyeOffsetX + eyeRadiusX, eyeY + eyeRadiusX)
                val rightRect = RectF(cx + eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusX, cx + eyeOffsetX + eyeRadiusX, eyeY + eyeRadiusX)
                canvas.drawArc(leftRect, 195f, 150f, false, arcEyePaint)
                canvas.drawArc(rightRect, 195f, 150f, false, arcEyePaint)
            }
            OrbMood.DRY -> {
                // Deadpan half-lidded cute side-eye
                val leftRect = RectF(cx - eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusY * 0.5f, cx - eyeOffsetX + eyeRadiusX, eyeY + eyeRadiusY * 0.6f)
                val rightRect = RectF(cx + eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusY * 0.5f, cx + eyeOffsetX + eyeRadiusX, eyeY + eyeRadiusY * 0.6f)
                canvas.drawOval(leftRect, eyePaint)
                canvas.drawOval(rightRect, eyePaint)
                canvas.drawLine(cx - eyeOffsetX - eyeRadiusX - 3f, eyeY - eyeRadiusY * 0.55f, cx - eyeOffsetX + eyeRadiusX + 3f, eyeY - eyeRadiusY * 0.55f, arcEyePaint)
                canvas.drawLine(cx + eyeOffsetX - eyeRadiusX - 3f, eyeY - eyeRadiusY * 0.55f, cx + eyeOffsetX + eyeRadiusX + 3f, eyeY - eyeRadiusY * 0.55f, arcEyePaint)
            }
            else -> {
                val leftRect = RectF(cx - eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusY, cx - eyeOffsetX + eyeRadiusX, eyeY + eyeRadiusY)
                val rightRect = RectF(cx + eyeOffsetX - eyeRadiusX, eyeY - eyeRadiusY, cx + eyeOffsetX + eyeRadiusX, eyeY + eyeRadiusY)
                canvas.drawOval(leftRect, eyePaint)
                canvas.drawOval(rightRect, eyePaint)
            }
        }

        // Bottom Micro Pill (Interest % or Reaction Toast)
        val label = toastText ?: badgeText
        val pillTop = cy + orbRadius + 8f
        val textWidth = pillTextPaint.measureText(label)
        val pillHalfW = (textWidth / 2f + 16f).coerceAtLeast(38f)
        val pillRect = RectF(cx - pillHalfW, pillTop, cx + pillHalfW, pillTop + 36f)
        canvas.drawRoundRect(pillRect, 18f, 18f, pillBgPaint)
        canvas.drawText(label, cx, pillTop + 26f, pillTextPaint)
    }
}
