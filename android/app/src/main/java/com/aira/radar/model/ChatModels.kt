package com.aira.radar.model

enum class BubbleSide { THEM, YOU }

enum class OrbMood { HAPPY, CHILL, DRY, SCANNING }

data class ChatBubble(
    val side: BubbleSide,
    val text: String,
    val timeMinutesOfDay: Int? = null
)

data class LocalAnalysis(
    val interestScore: Int = 62,
    val optimalWaitMinutes: Double = 6.0,
    val mirrorMinutes: Double = 18.0,
    val ghostRiskPercent: Int = 22,
    val youEffortPercent: Int = 50,
    val themEffortPercent: Int = 50,
    val dryCount: Int = 0,
    val questionRatioPercent: Int = 50,
    val warmthScore: Int = 55,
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
    val asliMatlab: String = "Open any chat to decode their real vibe.",
    val flirtScore: Int = 58,
    val vibeLabel: String = "Ready",
    val flags: List<FlagBadge> = emptyList(),
    val replies: List<SuggestedReply> = emptyList(),
    val memoryNote: String = "",
    val source: String = "ready"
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
    val isOrbVisible: Boolean = false,
    val contactName: String = "Live Chat",
    val activePersona: String = "rizz",
    val local: LocalAnalysis = LocalAnalysis(),
    val ai: AiAnalysis = AiAnalysis(),
    val recentBubbles: List<ChatBubble> = emptyList(),
    val deletedAlerts: List<String> = emptyList()
)
