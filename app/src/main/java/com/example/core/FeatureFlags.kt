package com.example.core

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Centralized feature flag registry used to isolate work-in-progress (WIP) subsystems
 * such as 3D Explanation Mode and Autonomous Classroom without deleting or breaking
 * their source code.
 *
 * In Release builds WIP flags default to `false` (stable core experience).
 * In Debug builds developers can toggle them live from Settings -> Developer Options.
 */
object FeatureFlags {
    private const val PREFS_NAME = "knowra_feature_flags"
    private const val KEY_3D_EXPLANATION = "wip_3d_explanation_enabled"
    private const val KEY_AUTONOMOUS_CLASSROOM = "wip_autonomous_classroom_enabled"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _is3DExplanationEnabled = MutableStateFlow(false)
    val is3DExplanationEnabled: StateFlow<Boolean> = _is3DExplanationEnabled.asStateFlow()

    private val _isAutonomousClassroomEnabled = MutableStateFlow(false)
    val isAutonomousClassroomEnabled: StateFlow<Boolean> = _isAutonomousClassroomEnabled.asStateFlow()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        if (BuildConfig.DEBUG) {
            _is3DExplanationEnabled.value = p.getBoolean(KEY_3D_EXPLANATION, false)
            _isAutonomousClassroomEnabled.value = p.getBoolean(KEY_AUTONOMOUS_CLASSROOM, false)
        } else {
            // Release builds keep WIP modules safely isolated off by default.
            _is3DExplanationEnabled.value = false
            _isAutonomousClassroomEnabled.value = false
        }
    }

    fun set3DExplanationEnabled(enabled: Boolean) {
        if (!BuildConfig.DEBUG) return
        _is3DExplanationEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_3D_EXPLANATION, enabled)?.apply()
    }

    fun setAutonomousClassroomEnabled(enabled: Boolean) {
        if (!BuildConfig.DEBUG) return
        _isAutonomousClassroomEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_AUTONOMOUS_CLASSROOM, enabled)?.apply()
    }

    internal fun resetForTesting(
        enable3D: Boolean = false,
        enableAutonomousClassroom: Boolean = false
    ) {
        _is3DExplanationEnabled.value = enable3D
        _isAutonomousClassroomEnabled.value = enableAutonomousClassroom
    }
}
