package com.aira.radar.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.aira.radar.engine.LocalSignalEngine
import com.aira.radar.model.RadarState
import java.io.File
import java.io.FileOutputStream

object StoryCardGenerator {

    fun shareStoryCard(context: Context, state: RadarState) {
        val w = 1080
        val h = 1920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val score = state.local.interestScore.coerceIn(0, 100)
        val isHigh = score >= 70
        val isMid = score in 45..69

        // 1. Velvet Obsidian Base + Multi-Radial Mood Aura Mesh
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                Color.parseColor("#120718"),
                Color.parseColor("#08040D"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), basePaint)

        val primaryAura = when {
            isHigh -> Color.argb(145, 255, 71, 133)
            isMid -> Color.argb(135, 196, 84, 255)
            else -> Color.argb(115, 255, 94, 126)
        }
        val secondaryAura = Color.argb(95, 255, 179, 206)

        val mesh1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.25f, h * 0.22f, 680f, primaryAura, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        val mesh2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.82f, h * 0.68f, 640f, secondaryAura, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), mesh1)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), mesh2)

        // 2. Cute Pink AIRA Mascot Emblem at Top Center
        val mascotCx = w / 2f
        val mascotCy = 205f
        val mascotR = 72f
        val mascotBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(mascotCx - mascotR, mascotCy - mascotR, mascotCx + mascotR, mascotCy + mascotR,
                Color.parseColor("#FFC2D9"), Color.parseColor("#FF4785"), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(mascotCx, mascotCy, mascotR, mascotBody)
        val eyeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A0818") }
        val sparkP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(mascotCx - 22f, mascotCy - 2f, 11f, eyeP)
        canvas.drawCircle(mascotCx + 22f, mascotCy - 2f, 11f, eyeP)
        canvas.drawCircle(mascotCx - 25f, mascotCy - 6f, 4f, sparkP)
        canvas.drawCircle(mascotCx + 19f, mascotCy - 6f, 4f, sparkP)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF7FA")
            textSize = 42f
            letterSpacing = 0.28f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subBrandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFB3CE")
            textSize = 26f
            letterSpacing = 0.14f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("AIRA", w / 2f, 336f, brandPaint)
        canvas.drawText("CHAT CHEMISTRY RECEIPT", w / 2f, 378f, subBrandPaint)

        // 3. Glowing Circular Chemistry Ring
        val ringCx = w / 2f
        val ringCy = 660f
        val ringR = 205f
        val ringRect = RectF(ringCx - ringR, ringCy - ringR, ringCx + ringR, ringCy + ringR)

        val ringTrack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 34f
            color = Color.argb(45, 255, 255, 255)
        }
        canvas.drawCircle(ringCx, ringCy, ringR, ringTrack)

        val ringSweep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 34f
            strokeCap = Paint.Cap.ROUND
            shader = SweepGradient(ringCx, ringCy,
                intArrayOf(Color.parseColor("#FF7EB0"), Color.parseColor("#FF4785"), Color.parseColor("#FFC2D9"), Color.parseColor("#FF7EB0")),
                null)
        }
        canvas.drawArc(ringRect, -90f, (score / 100f) * 360f, false, ringSweep)

        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 128f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val ringSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFB3CE")
            textSize = 30f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("$score%", ringCx, ringCy + 34f, bigScorePaint)
        canvas.drawText(state.ai.vibeLabel.uppercase(), ringCx, ringCy + 86f, ringSubPaint)

        // 4. Frosted Glass Card: Effort Tug-of-War + 3 Stat Pills
        val glassFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 230, 242) }
        val glassBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(110, 255, 194, 217)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D4BED0")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val statsRect = RectF(84f, 940f, w - 84f, 1295f)
        canvas.drawRoundRect(statsRect, 44f, 44f, glassFill)
        canvas.drawRoundRect(statsRect, 44f, 44f, glassBorder)

        // Effort Tug-of-War Bar
        canvas.drawText("EFFORT SPLIT", 136f, 1008f, labelPaint)
        val splitRight = Paint(labelPaint).apply {
            textAlign = Paint.Align.RIGHT
            color = Color.parseColor("#FFB3CE")
        }
        canvas.drawText("YOU ${state.local.youEffortPercent}%  •  THEM ${state.local.themEffortPercent}%", w - 136f, 1008f, splitRight)

        val barL = 136f
        val barR = w - 136f
        val barTop = 1032f
        val barBot = 1064f
        val youRatio = (state.local.youEffortPercent.coerceIn(5, 95)) / 100f
        val splitX = barL + (barR - barL) * youRatio
        val barBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(65, 255, 255, 255) }
        val barPink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(barL, barTop, splitX, barBot, Color.parseColor("#FF7EB0"), Color.parseColor("#FF4785"), Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(RectF(barL, barTop, barR, barBot), 16f, 16f, barBg)
        canvas.drawRoundRect(RectF(barL, barTop, splitX, barBot), 16f, 16f, barPink)

        // 3 Columns: Wait d*, Ghost Risk, Flirt Score
        val colYLabel = 1152f
        val colYVal = 1216f
        canvas.drawText("OPTIMAL WAIT", 136f, colYLabel, labelPaint)
        canvas.drawText(LocalSignalEngine.formatWait(state.local.optimalWaitMinutes), 136f, colYVal, valPaint)

        val midLabel = Paint(labelPaint).apply { textAlign = Paint.Align.CENTER }
        val midVal = Paint(valPaint).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("GHOST RISK", w / 2f, colYLabel, midLabel)
        canvas.drawText("${state.local.ghostRiskPercent}%", w / 2f, colYVal, midVal)

        val rLabel = Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT }
        val rVal = Paint(valPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("FLIRT INDEX", w - 136f, colYLabel, rLabel)
        canvas.drawText("${state.ai.flirtScore}%", w - 136f, colYVal, rVal)

        // 5. Aesthetic Frosted Verdict Quote Card
        val verdictRect = RectF(84f, 1345f, w - 84f, 1685f)
        canvas.drawRoundRect(verdictRect, 44f, 44f, glassFill)
        canvas.drawRoundRect(verdictRect, 44f, 44f, glassBorder)

        val quoteGlyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 255, 179, 206)
            textSize = 110f
            typeface = Typeface.SERIF
        }
        canvas.drawText("“", 126f, 1452f, quoteGlyph)
        canvas.drawText("AIRA VERDICT", 206f, 1418f, labelPaint)

        val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF7FA")
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        drawWrappedText(canvas, state.ai.asliMatlab, 140f, 1502f, w - 280f, quotePaint)

        // Flag badges row
        val flagsLine = state.ai.flags.take(3).joinToString("   ") {
            val icon = if (it.type == "red") "🚩" else "💚"
            "$icon ${it.label}"
        }
        if (flagsLine.isNotBlank()) {
            val flagP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFB3CE")
                textSize = 30f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(flagsLine, w / 2f, 1756f, flagP)
        }

        // Footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 255, 220, 235)
            textSize = 26f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        canvas.drawText("Decoded live with AIRA • Zero Private Text Shown", w / 2f, 1842f, footerPaint)

        val dir = File(context.cacheDir, "story_cards").apply { mkdirs() }
        val file = File(dir, "aira_aura_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, "Share AIRA Aura Card").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun drawWrappedText(canvas: Canvas, text: String, x: Float, startY: Float, maxWidth: Float, paint: Paint) {
        val words = text.split(" ")
        var line = ""
        var y = startY
        for (word in words) {
            val test = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(test) > maxWidth) {
                canvas.drawText(line, x, y, paint)
                line = word
                y += 56f
            } else {
                line = test
            }
        }
        if (line.isNotEmpty()) canvas.drawText(line, x, y, paint)
    }
}
