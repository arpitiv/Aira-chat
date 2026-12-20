package com.aira.radar.data

import com.aira.radar.model.RadarState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object AiraStateBus {
    private val _state = MutableStateFlow(RadarState())
    val state = _state.asStateFlow()

    private val _typeRequest = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val typeRequest = _typeRequest.asSharedFlow()

    fun update(transform: (RadarState) -> RadarState) {
        _state.value = transform(_state.value)
    }

    fun requestLiveType(text: String) {
        _typeRequest.tryEmit(text)
    }
}
