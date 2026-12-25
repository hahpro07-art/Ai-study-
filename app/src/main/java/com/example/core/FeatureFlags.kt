package com.example.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Retired experiments stay hidden even when upgrading from an older debug build. */
object FeatureFlags {
    private val _is3DExplanationEnabled = MutableStateFlow(false)
    val is3DExplanationEnabled: StateFlow<Boolean> = _is3DExplanationEnabled.asStateFlow()

    private val _isAutonomousClassroomEnabled = MutableStateFlow(false)
    val isAutonomousClassroomEnabled: StateFlow<Boolean> = _isAutonomousClassroomEnabled.asStateFlow()

    internal fun resetForTesting(
        enable3D: Boolean = false,
        enableAutonomousClassroom: Boolean = false
    ) {
        _is3DExplanationEnabled.value = enable3D
        _isAutonomousClassroomEnabled.value = enableAutonomousClassroom
    }
}
