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

    const val DEFAULT_WORKER_URL = "https://aira-radar-api.kumararpit8345work.workers.dev"

    suspend fun analyze(
        workerBaseUrl: String,
        bubbles: List<ChatBubble>,
        persona: String,
        customStyle: String,
        memorySummary: String,
        local: LocalAnalysis,
        regenerateSalt: String = ""
    ): AiAnalysis = withContext(Dispatchers.IO) {
        val trimmedUrl = workerBaseUrl.ifBlank { DEFAULT_WORKER_URL }.trim().trimEnd('/')
        if (!trimmedUrl.startsWith("http")) {
            return@withContext offlineFallback(bubbles, local, persona)
        }

        try {
            val payload = JSONObject().apply {
                put("persona", persona)
                put("customStyle", customStyle)
                put("memorySummary", memorySummary)
                if (regenerateSalt.isNotBlank()) put("regenerateSalt", regenerateSalt)
                put("localMetrics", JSONObject().apply {
                    put("interestScore", local.interestScore)
                    put("optimalWaitMinutes", local.optimalWaitMinutes)
                    put("ghostRiskPercent", local.ghostRiskPercent)
                    put("youEffortPercent", local.youEffortPercent)
                    put("themEffortPercent", local.themEffortPercent)
                    put("dryCount", local.dryCount)
                })
                val arr = JSONArray()
                bubbles.takeLast(12).forEach { b ->
                    arr.put(JSONObject().apply {
                        put("side", if (b.side == BubbleSide.THEM) "them" else "you")
                        put("text", b.text)
                    })
                }
                put("messages", arr)
            }

            val conn = (URL("$trimmedUrl/analyze").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6000
                readTimeout = 9500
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
                        replies.add(SuggestedReply(r.optString("style", "Smooth"), r.optString("text", "")))
                    }
                }
                return@withContext AiAnalysis(
                    asliMatlab = json.optString("asli_matlab", "Vibe decoded."),
                    flirtScore = json.optInt("flirt_score", local.interestScore),
                    vibeLabel = json.optString("vibe_label", "Playful Banter"),
                    flags = flags,
                    replies = replies,
                    memoryNote = json.optString("memory_note", ""),
                    source = json.optString("source", "ai-live")
                )
            }
        } catch (_: Exception) {
            // Smooth fallback when offline
        }

        offlineFallback(bubbles, local, persona)
    }

    private fun offlineFallback(
        bubbles: List<ChatBubble>,
        local: LocalAnalysis,
        persona: String
    ): AiAnalysis {
        val lastThem = bubbles.lastOrNull { it.side == BubbleSide.THEM }?.text?.lowercase().orEmpty()
        val isReel = lastThem.contains("reel")
        if (isReel) {
            return AiAnalysis(
                asliMatlab = "Reel bhej ke vibe test kar rahe hain — smooth banter ka perfect chance hai.",
                flirtScore = 68,
                vibeLabel = "Playful Banter",
                flags = listOf(FlagBadge("green", "Reel Initiator"), FlagBadge("green", "Good Vibe")),
                replies = listOf(
                    SuggestedReply("Smooth", "ye reel dekh ke meri yaad aayi ya feed me aise hi dikh gayi?"),
                    SuggestedReply("Playful", "itni accurate reels mat bhejo warna mujhe lagega tum stalk karti ho"),
                    SuggestedReply("Bold", "reel toh mast hai, par tumhara real update kya hai aaj ka?")
                ),
                memoryNote = "Shares reels to start conversation.",
                source = "offline"
            )
        }
        val dry = local.dryCount > 0 || local.interestScore < 45
        val replies = when (persona) {
            "nonchalant" -> listOf(
                SuggestedReply("Smooth", "fair point, waise tumhara plan kya hai phir?"),
                SuggestedReply("Playful", "noted, par isme thoda plot twist lag raha hai"),
                SuggestedReply("Bold", "valid hai, phir kab mil raha hai update?")
            )
            "savage" -> listOf(
                SuggestedReply("Smooth", "confidence 10/10 hai, bas proof abhi pending hai"),
                SuggestedReply("Playful", "ye line khud sochi ya best friend se approve karwayi?"),
                SuggestedReply("Bold", "bold claim hai, dekhte hain kitna sach nikalta hai")
            )
            "sweet" -> listOf(
                SuggestedReply("Smooth", "sachi? phir aage kya hua poori story batao"),
                SuggestedReply("Playful", "haha tumhare paas hamesha best stories hoti hain"),
                SuggestedReply("Bold", "nice yaar, aaj ka din solid gaya lagta hai")
            )
            else -> listOf(
                SuggestedReply("Smooth", "acha wait, ye wali side toh pehli baar dekh raha hu tumhari"),
                SuggestedReply("Playful", "itna smooth mat bano warna mujhe aadat lag jayegi"),
                SuggestedReply("Bold", "interesting... ispe toh proper coffee discussion banta hai")
            )
        }
        return AiAnalysis(
            asliMatlab = if (dry) "Thoda dry chal raha hai — chase mat karo, playful flip maro." else "Energy solid hai — baat aage badhane ka sahi time hai.",
            flirtScore = local.interestScore,
            vibeLabel = if (local.interestScore >= 72) "Flirty Tension" else if (dry) "Dry Zone" else "Playful Banter",
            flags = listOf(
                FlagBadge(if (dry) "red" else "green", if (dry) "Dry Replies" else "Active Vibe"),
                FlagBadge(if (local.youEffortPercent > 68) "red" else "green", if (local.youEffortPercent > 68) "You Chasing" else "Balanced Effort")
            ),
            replies = replies,
            memoryNote = "Interest ${local.interestScore}%, effort ${local.themEffortPercent}% them.",
            source = "offline"
        )
    }
}
