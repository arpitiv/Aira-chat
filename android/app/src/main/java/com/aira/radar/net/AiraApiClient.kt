package com.aira.radar.net

import com.aira.radar.model.AiAnalysis
import com.aira.radar.model.BubbleSide
import com.aira.radar.model.ChatBubble
import com.aira.radar.model.FlagBadge
import com.aira.radar.model.LocalAnalysis
import com.aira.radar.model.SuggestedReply
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object AiraApiClient {

    suspend fun analyze(
        workerBaseUrl: String,
        bubbles: List<ChatBubble>,
        persona: String,
        customStyle: String,
        memorySummary: String,
        local: LocalAnalysis
    ): AiAnalysis = withContext(Dispatchers.IO) {
        val trimmedUrl = workerBaseUrl.trim().trimEnd('/')
        if (trimmedUrl.isBlank() || !trimmedUrl.startsWith("http")) {
            return@withContext offlineFallback(bubbles, local, persona)
        }

        try {
            val payload = JSONObject().apply {
                put("persona", persona)
                put("customStyle", customStyle)
                put("memorySummary", memorySummary)
                put("localMetrics", JSONObject().apply {
                    put("interestScore", local.interestScore)
                    put("optimalWaitMinutes", local.optimalWaitMinutes)
                    put("ghostRiskPercent", local.ghostRiskPercent)
                    put("youEffortPercent", local.youEffortPercent)
                    put("themEffortPercent", local.themEffortPercent)
                    put("dryCount", local.dryCount)
                })
                val arr = JSONArray()
                bubbles.takeLast(8).forEach { b ->
                    arr.put(JSONObject().apply {
                        put("side", if (b.side == BubbleSide.THEM) "them" else "you")
                        put("text", b.text)
                    })
                }
                put("messages", arr)
            }

            val conn = (URL("$trimmedUrl/analyze").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4500
                readTimeout = 6000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

            if (conn.responseCode in 200..299) {
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(raw)
                val flags = mutableListOf<FlagBadge>()
                val flagArr = json.optJSONArray("flags")
                if (flagArr != null) {
                    for (i in 0 until flagArr.length()) {
                        val f = flagArr.getJSONObject(i)
                        flags.add(FlagBadge(f.optString("type", "green"), f.optString("label", "")))
                    }
                }
                val replies = mutableListOf<SuggestedReply>()
                val repArr = json.optJSONArray("replies")
                if (repArr != null) {
                    for (i in 0 until repArr.length()) {
                        val r = repArr.getJSONObject(i)
                        replies.add(SuggestedReply(r.optString("style", "Reply"), r.optString("text", "")))
                    }
                }
                return@withContext AiAnalysis(
                    asliMatlab = json.optString("asli_matlab", "Vibe decoded."),
                    flirtScore = json.optInt("flirt_score", local.interestScore),
                    vibeLabel = json.optString("vibe_label", "Mixed Signals"),
                    flags = flags,
                    replies = replies,
                    memoryNote = json.optString("memory_note", "")
                )
            }
        } catch (_: Exception) {
            // Fall back smoothly without interrupting live radar
        }

        offlineFallback(bubbles, local, persona)
    }

    private fun offlineFallback(
        bubbles: List<ChatBubble>,
        local: LocalAnalysis,
        persona: String
    ): AiAnalysis {
        val dry = local.dryCount > 0 || local.interestScore < 45
        val vibe = when {
            local.interestScore >= 75 -> "Flirty Tension"
            local.interestScore >= 50 -> "Good Energy"
            else -> "Dry Zone"
        }
        val asli = when {
            dry -> "Low effort vibe hai — thoda pull back karo aur wait timer follow karo."
            local.interestScore >= 75 -> "High energy! Baat aage badhane ka full mood hai."
            else -> "Balanced chal raha hai — over-text mat karo."
        }
        val replies = when (persona) {
            "rizz" -> listOf(
                SuggestedReply("Rizz", "Acha wait, ye toh kaafi interesting side hai tumhari"),
                SuggestedReply("Playful", "Itna mat impress karo warna aadat lag jayegi"),
                SuggestedReply("Short", "Smooth tha ye")
            )
            "savage" -> listOf(
                SuggestedReply("Savage", "Itna lamba reply padhne me thak gaya main"),
                SuggestedReply("Tease", "Aaj battery 1% pe chal rahi hai kya?"),
                SuggestedReply("Short", "Bold claim hai")
            )
            "sweet" -> listOf(
                SuggestedReply("Sweet", "Sachi? Phir aage kya hua batao na"),
                SuggestedReply("Warm", "Haha tumhare paas hamesha best stories hoti hain"),
                SuggestedReply("Short", "Aww nice yaar")
            )
            else -> listOf(
                SuggestedReply("Nonchalant", "Fair point, waise plan kya hai phir?"),
                SuggestedReply("Cool", "Noted, dekhte hain kitna sach bol rahe ho"),
                SuggestedReply("Short", "Valid hai")
            )
        }
        val flags = listOf(
            FlagBadge(if (dry) "red" else "green", if (dry) "Dry Replier" else "Matches Energy"),
            FlagBadge(if (local.youEffortPercent > 68) "red" else "green", if (local.youEffortPercent > 68) "You Chasing" else "Balanced Effort")
        )
        return AiAnalysis(
            asliMatlab = asli,
            flirtScore = local.interestScore,
            vibeLabel = vibe,
            flags = flags,
            replies = replies,
            memoryNote = "Interest ${local.interestScore}%, effort ${local.themEffortPercent}% them."
        )
    }
}
