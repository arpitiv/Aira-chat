package com.aira.radar.data

import com.aira.radar.model.RadarState
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object AiraStateBus {
    private val _state = MutableStateFlow(RadarState())
    val state = _state.asStateFlow()

    private val _typeRequest = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val typeRequest = _typeRequest.asSharedFlow()

    @Volatile
    var isKeyboardActive: Boolean = false

    @Volatile
    private var pendingLiveType: String? = null

    private val lastMsgByContact = ConcurrentHashMap<String, String>()
    private val lastIncomingTimeByContact = ConcurrentHashMap<String, Long>()
    private val avgLatencyMinByContact = ConcurrentHashMap<String, Double>()

    fun update(transform: (RadarState) -> RadarState) {
        _state.value = transform(_state.value)
    }

    fun requestLiveType(text: String) {
        if (isKeyboardActive) {
            pendingLiveType = null
            _typeRequest.tryEmit(text)
        } else {
            pendingLiveType = text
            _typeRequest.tryEmit(text)
        }
    }

    fun consumePendingLiveType(): String? {
        val text = pendingLiveType
        pendingLiveType = null
        return text
    }

    fun recordIncomingNotification(sender: String, text: String, nowMs: Long) {
        val key = sender.trim().lowercase()
        if (key.isBlank()) return
        val lower = text.lowercase()
        if (lower.contains("this message was deleted") || lower.contains("unsent a message")) {
            val prev = lastMsgByContact[key]
            if (!prev.isNullOrBlank()) {
                val entry = "$sender deleted: \"$prev\""
                update { s ->
                    s.copy(deletedAlerts = (listOf(entry) + s.deletedAlerts).distinct().take(6))
                }
            }
            return
        }
        val prevTime = lastIncomingTimeByContact[key]
        if (prevTime != null && nowMs > prevTime) {
            val diffMin = ((nowMs - prevTime) / 60000.0).coerceIn(0.5, 180.0)
            val prevAvg = avgLatencyMinByContact[key] ?: diffMin
            avgLatencyMinByContact[key] = (prevAvg * 0.7) + (diffMin * 0.3)
        }
        lastIncomingTimeByContact[key] = nowMs
        lastMsgByContact[key] = text.take(120)
    }

    fun getRealLatencyMinutes(contactName: String): Double? {
        return avgLatencyMinByContact[contactName.trim().lowercase()]
    }
}
