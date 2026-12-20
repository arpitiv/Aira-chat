package com.aira.radar.engine

import android.graphics.Bitmap
import com.aira.radar.model.BubbleSide
import com.aira.radar.model.ChatBubble
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

object ChatOcrParser {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val timeRegex = Regex("\\b(\\d{1,2}):(\\d{2})\\s*(am|pm|AM|PM)?\\b")

    private val noiseWords = setOf(
        "message", "type a message", "send", "today", "yesterday",
        "online", "last seen", "typing...", "message...", "camera",
        "follow", "following", "suggested for you", "original audio",
        "view profile", "watch again", "seen", "delivered", "active now"
    )

    data class ParseResult(
        val contactName: String,
        val bubbles: List<ChatBubble>
    )

    suspend fun parseBitmap(bitmap: Bitmap): ParseResult = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        val width = bitmap.width.coerceAtLeast(1)
        val height = bitmap.height.coerceAtLeast(1)
        val headerCutoffY = (height * 0.13f).toInt()
        val footerCutoffY = (height * 0.85f).toInt()

        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                var headerName = "Live Chat"
                val parsed = mutableListOf<ChatBubble>()
                var sawReelCard = false

                val sortedBlocks = visionText.textBlocks.sortedBy { it.boundingBox?.top ?: 0 }
                for (block in sortedBlocks) {
                    val box = block.boundingBox ?: continue
                    val raw = block.text.trim()
                    if (raw.isBlank()) continue

                    if (box.top < headerCutoffY && box.left > width * 0.12f && box.right < width * 0.78f) {
                        val firstLine = raw.lines().firstOrNull()?.trim().orEmpty()
                        if (firstLine.length in 2..28 && !firstLine.lowercase().contains("online") && !timeRegex.matches(firstLine)) {
                            if (headerName == "Live Chat") headerName = firstLine
                        }
                        continue
                    }

                    if (box.bottom > footerCutoffY) continue

                    val lower = raw.lowercase()
                    if (lower in noiseWords) continue

                    // Filter Instagram/Snap Reel thumbnail overlays (hashtags, huge promo headlines, watermark handles)
                    val hashCount = raw.count { it == '#' }
                    val isReelNoise = hashCount >= 2 ||
                        lower.contains("comment karo") ||
                        lower.contains("web series") ||
                        lower.contains("follow for") ||
                        (box.height() > height * 0.18f && raw.lines().size >= 5)
                    if (isReelNoise) {
                        if (!sawReelCard) {
                            sawReelCard = true
                            val centerX = (box.left + box.right) / 2f
                            val side = if (centerX >= width * 0.52f) BubbleSide.YOU else BubbleSide.THEM
                            parsed.add(ChatBubble(side = side, text = "[Shared a Reel]"))
                        }
                        continue
                    }

                    val timeMatch = timeRegex.find(raw)
                    val minutesOfDay = timeMatch?.let { parseMinutes(it) }
                    val cleanText = raw.replace(timeRegex, "").trim()
                    if (cleanText.isBlank()) continue

                    val centerX = (box.left + box.right) / 2f
                    val side = if (centerX >= width * 0.52f) BubbleSide.YOU else BubbleSide.THEM

                    parsed.add(
                        ChatBubble(
                            side = side,
                            text = cleanText.replace("\n", " ").trim(),
                            timeMinutesOfDay = minutesOfDay
                        )
                    )
                }

                cont.resume(ParseResult(contactName = headerName, bubbles = parsed.takeLast(14)))
            }
            .addOnFailureListener {
                cont.resume(ParseResult(contactName = "Live Chat", bubbles = emptyList()))
            }
    }

    private fun parseMinutes(match: MatchResult): Int? {
        val hRaw = match.groupValues[1].toIntOrNull() ?: return null
        val mRaw = match.groupValues[2].toIntOrNull() ?: return null
        val ampm = match.groupValues[3].lowercase()
        var h = hRaw
        if (ampm == "pm" && h in 1..11) h += 12
        if (ampm == "am" && h == 12) h = 0
        if (h !in 0..23 || mRaw !in 0..59) return null
        return h * 60 + mRaw
    }
}
