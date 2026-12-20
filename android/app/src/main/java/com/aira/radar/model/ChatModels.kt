package com.aira.radar.model

enum class BubbleSide { THEM, YOU }

enum class OrbMood { HAPPY, CHILL, DRY, SCANNING }

data class ChatBubble(
    val side: BubbleSide,
    val text: String,
    val timeMinutesOfDay: Int? = null
)

data class LocalAnalysis(
    val interestScore: Int = 55,
    val optimalWaitMinutes: Double = 8.0,
    val mirrorMinutes: Double = 20.0,
    val ghostRiskPercent: Int = 25,
    val youEffortPercent: Int = 50,
    val themEffortPercent: Int = 50,
    val dryCount: Int = 0,
    val questionRatioPercent: Int = 50,
    val warmthScore: Int = 50,
    val doubleTextCount: Int = 0,
    val avgThemReplyMin: Double = 5.0,
    val avgYouReplyMin: Double = 3.0,
    val mood: OrbMood = OrbMood.CHILL,
    val quickReaction: String? = null
)

data class FlagBadge(
    val type: String,
    val label: String
)

data class SuggestedReply(
    val style: String,
    val text: String
)

data class AiAnalysis(
    val asliMatlab: String = "Open any chat to decode their vibe.",
    val flirtScore: Int = 50,
    val vibeLabel: String = "Analyzing...",
    val flags: List<FlagBadge> = emptyList(),
    val replies: List<SuggestedReply> = emptyList(),
    val memoryNote: String = ""
)

data class ContactMemory(
    val contactKey: String,
    val lastInterest: Int,
    val avgReplyMin: Double,
    val memoryNote: String,
    val updatedAtMs: Long
)

data class RadarState(
    val isRunning: Boolean = false,
    val contactName: String = "Live Chat",
    val local: LocalAnalysis = LocalAnalysis(),
    val ai: AiAnalysis = AiAnalysis(),
    val recentBubbles: List<ChatBubble> = emptyList()
)
