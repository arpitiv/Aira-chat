package com.aira.radar.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import com.aira.radar.model.OrbMood

class CuteAiraOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var mood: OrbMood = OrbMood.CHILL
    private var badgeText: String = "AIRA"
    private var reactionText: String? = null
    private var blinkProgress: Float = 0f
    private var pulsePhase: Float = 0f
    private var lookX: Float = 0f
    private var lookY: Float = 0f
    private var showBadge: Boolean = true

    private val handler = Handler(Looper.getMainLooper())

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(85, 255, 255, 255)
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.argb(175, 255, 232, 242)
    }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A0818")
        style = Paint.Style.FILL
    }
    private val eyeLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A0818")
        style = Paint.Style.STROKE
        strokeWidth = 5.5f
        strokeCap = Paint.Cap.ROUND
    }
    private val eyeSparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val blushPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 255, 45, 115)
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 22, 12, 28)
    }
    private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.argb(130, 255, 179, 206)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFF4F8")
        textSize = 25f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val blinkRunnable = object : Runnable {
        override fun run() {
            triggerBlink()
            handler.postDelayed(this, 3100L + (Math.random() * 2100L).toLong())
        }
    }

    private val pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2000L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener {
            pulsePhase = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun setBadgeVisible(visible: Boolean) {
        showBadge = visible
        invalidate()
    }

    fun setLookOffset(dxNorm: Float, dyNorm: Float) {
        lookX = dxNorm.coerceIn(-1f, 1f)
        lookY = dyNorm.coerceIn(-1f, 1f)
        invalidate()
    }

    fun pokeReaction() {
        mood = OrbMood.HAPPY
        triggerBlink()
        animate().scaleX(1.12f).scaleY(0.90f).setDuration(90).withEndAction {
            animate().scaleX(1f).scaleY(1f).setDuration(180).start()
        }.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.postDelayed(blinkRunnable, 1200L)
        pulseAnimator.start()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(blinkRunnable)
        pulseAnimator.cancel()
    }

    fun updateState(newMood: OrbMood, newBadge: String, reaction: String? = null) {
        mood = newMood
        badgeText = newBadge
        reactionText = reaction
        invalidate()
    }

    private fun triggerBlink() {
        ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 210L
            addUpdateListener {
                blinkProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val orbR = (minOf(width, height) * 0.34f).coerceAtLeast(36f)
        val floatOffset = (pulsePhase - 0.5f) * 5f
        val cy = orbR + 18f + floatOffset

        // Soft Pink Ambient Aura
        val auraR = orbR * (1.28f + pulsePhase * 0.14f)
        auraPaint.shader = RadialGradient(
            cx, cy, auraR,
            intArrayOf(Color.argb(120, 255, 92, 147), Color.argb(0, 255, 92, 147)),
            floatArrayOf(0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, auraR, auraPaint)

        // Cute Sakura/Blush Pink Gradient Body
        val topColor = when (mood) {
            OrbMood.HAPPY -> Color.parseColor("#FFC2D9")
            OrbMood.DRY -> Color.parseColor("#E69BB8")
            else -> Color.parseColor("#FFB3CE")
        }
        val bottomColor = when (mood) {
            OrbMood.HAPPY -> Color.parseColor("#FF4785")
            OrbMood.DRY -> Color.parseColor("#A3466E")
            else -> Color.parseColor("#FF5C93")
        }
        bodyPaint.shader = LinearGradient(
            cx - orbR, cy - orbR, cx + orbR, cy + orbR,
            topColor, bottomColor, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, orbR, bodyPaint)
        canvas.drawCircle(cx, cy, orbR, rimPaint)

        // Top Glossy Glass Highlight
        val glossRect = RectF(cx - orbR * 0.56f, cy - orbR * 0.78f, cx + orbR * 0.56f, cy - orbR * 0.22f)
        canvas.drawOval(glossRect, shinePaint)

        // Cute Rosy Blush Cheeks
        val cheekDx = orbR * 0.48f
        val cheekY = cy + orbR * 0.20f
        canvas.drawOval(RectF(cx - cheekDx - 10f, cheekY - 5f, cx - cheekDx + 10f, cheekY + 5f), blushPaint)
        canvas.drawOval(RectF(cx + cheekDx - 10f, cheekY - 5f, cx + cheekDx + 10f, cheekY + 5f), blushPaint)

        // Cute Kawaii Blinking Eyes + Look Offset
        val eyeDx = orbR * 0.30f
        val shiftX = lookX * orbR * 0.14f
        val shiftY = lookY * orbR * 0.10f
        val eyeY = cy + shiftY
        val leftX = cx - eyeDx + shiftX
        val rightX = cx + eyeDx + shiftX

        if (blinkProgress > 0.55f) {
            canvas.drawLine(leftX - 10f, eyeY, leftX + 10f, eyeY, eyeLinePaint)
            canvas.drawLine(rightX - 10f, eyeY, rightX + 10f, eyeY, eyeLinePaint)
        } else {
            when (mood) {
                OrbMood.HAPPY -> {
                    val r = 11f
                    canvas.drawArc(RectF(leftX - r, eyeY - r * 0.7f, leftX + r, eyeY + r), 195f, 150f, false, eyeLinePaint)
                    canvas.drawArc(RectF(rightX - r, eyeY - r * 0.7f, rightX + r, eyeY + r), 195f, 150f, false, eyeLinePaint)
                }
                OrbMood.DRY -> {
                    canvas.drawLine(leftX - 10f, eyeY - 3f, leftX + 10f, eyeY - 3f, eyeLinePaint)
                    canvas.drawLine(rightX - 10f, eyeY - 3f, rightX + 10f, eyeY - 3f, eyeLinePaint)
                    canvas.drawCircle(leftX, eyeY + 3f, 5f, eyePaint)
                    canvas.drawCircle(rightX, eyeY + 3f, 5f, eyePaint)
                }
                else -> {
                    val eyeR = if (mood == OrbMood.SCANNING) 9.5f else 8.2f
                    canvas.drawCircle(leftX, eyeY, eyeR, eyePaint)
                    canvas.drawCircle(rightX, eyeY, eyeR, eyePaint)
                    // Specular kawaii shine dots
                    canvas.drawCircle(leftX - 2.8f, eyeY - 2.8f, 2.7f, eyeSparkPaint)
                    canvas.drawCircle(rightX - 2.8f, eyeY - 2.8f, 2.7f, eyeSparkPaint)
                }
            }
        }

        // Tiny cute smile curve
        val smileRect = RectF(cx - 8f + shiftX * 0.5f, cy + orbR * 0.14f, cx + 8f + shiftX * 0.5f, cy + orbR * 0.34f)
        if (mood == OrbMood.DRY) {
            canvas.drawLine(cx - 7f, cy + orbR * 0.28f, cx + 7f, cy + orbR * 0.28f, eyeLinePaint.apply { strokeWidth = 3.5f })
            eyeLinePaint.strokeWidth = 5.5f
        } else {
            val prevW = eyeLinePaint.strokeWidth
            eyeLinePaint.strokeWidth = 3.8f
            canvas.drawArc(smileRect, 20f, 140f, false, eyeLinePaint)
            eyeLinePaint.strokeWidth = prevW
        }

        // Frosted Pill Badge Below Orb
        if (showBadge) {
            val label = reactionText ?: badgeText
            val textW = badgeTextPaint.measureText(label)
            val pillW = (textW + 30f).coerceAtLeast(88f)
            val pillTop = cy + orbR + 10f
            val pillRect = RectF(cx - pillW / 2f, pillTop, cx + pillW / 2f, pillTop + 38f)
            canvas.drawRoundRect(pillRect, 19f, 19f, badgeBgPaint)
            canvas.drawRoundRect(pillRect, 19f, 19f, badgeBorderPaint)
            canvas.drawText(label, cx, pillTop + 26f, badgeTextPaint)
        }
    }
}
