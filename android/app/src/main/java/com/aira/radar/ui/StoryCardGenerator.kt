package com.aira.radar.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.FileProvider
import com.aira.radar.engine.LocalSignalEngine
import com.aira.radar.model.RadarState
import java.io.File
import java.io.FileOutputStream

object StoryCardGenerator {

    fun shareStoryCard(context: Context, state: RadarState) {
        val width = 1080
        val height = 1920
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Monochrome Obsidian Background
        canvas.drawColor(Color.parseColor("#060608"))

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#13131A") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#33FFFFFF")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 72f
            isFakeBoldText = true
            letterSpacing = 0.14f
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#A0A0B0")
            textSize = 36f
        }
        val bigNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 150f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
        }

        // Header
        canvas.drawText("AIRA", 90f, 180f, titlePaint)
        canvas.drawText("CHAT RADAR RECEIPT • ZERO PRIVATE TEXT", 90f, 240f, subPaint)

        // Main Score Card
        val mainCard = RectF(80f, 320f, 1000f, 820f)
        canvas.drawRoundRect(mainCard, 44f, 44f, cardPaint)
        canvas.drawRoundRect(mainCard, 44f, 44f, borderPaint)

        canvas.drawText("INTEREST SCORE", 140f, 420f, subPaint)
        canvas.drawText("${state.local.interestScore}%", 140f, 600f, bigNumPaint)
        canvas.drawText("Vibe: ${state.ai.vibeLabel}  •  Flirt: ${state.ai.flirtScore}%", 140f, 720f, bodyPaint)

        // Stats Grid Card
        val statsCard = RectF(80f, 870f, 1000f, 1270f)
        canvas.drawRoundRect(statsCard, 44f, 44f, cardPaint)
        canvas.drawRoundRect(statsCard, 44f, 44f, borderPaint)

        canvas.drawText("Optimal Wait (d*):  ${LocalSignalEngine.formatWait(state.local.optimalWaitMinutes)}", 140f, 970f, bodyPaint)
        canvas.drawText("Effort Split:  You ${state.local.youEffortPercent}%  vs  Them ${state.local.themEffortPercent}%", 140f, 1060f, bodyPaint)
        canvas.drawText("Ghost Risk:  ${state.local.ghostRiskPercent}%   •   Dry Replies: ${state.local.dryCount}", 140f, 1150f, bodyPaint)

        // Verdict Card
        val verdictCard = RectF(80f, 1320f, 1000f, 1660f)
        canvas.drawRoundRect(verdictCard, 44f, 44f, cardPaint)
        canvas.drawRoundRect(verdictCard, 44f, 44f, borderPaint)

        canvas.drawText("AIRA VERDICT", 140f, 1410f, subPaint)
        drawWrappedText(canvas, "\"${state.ai.asliMatlab}\"", 140f, 1490f, 780f, bodyPaint)

        canvas.drawText("Scanned live with AIRA • 100% On-Device", 90f, 1800f, subPaint)

        val dir = File(context.cacheDir, "story_cards").apply { mkdirs() }
        val file = File(dir, "aira_receipt_${System.currentTimeMillis()}.png")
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
        val chooser = Intent.createChooser(shareIntent, "Share AIRA Receipt").apply {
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
                y += 58f
            } else {
                line = test
            }
        }
        if (line.isNotEmpty()) canvas.drawText(line, x, y, paint)
    }
}
