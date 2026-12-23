package com.example.domain.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ProfessorMediaPlaybackSnapshot(
    val isSessionActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val isLoading: Boolean = false,
    val subjectId: String = "",
    val sessionTitle: String = "",
    val lessonTitle: String = "",
    val segmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val progressFraction: Float = 0f
)

enum class ProfessorMediaCommand {
    PAUSE,
    RESUME,
    STOP
}

/**
 * Lightweight process-local bridge synchronizing the existing HybridProfessorAudioEngine
 * and Smartboard teaching state with the foreground MediaSession playback service.
 */
object ProfessorPlaybackStateBus {
    private val _state = MutableStateFlow(ProfessorMediaPlaybackSnapshot())
    val state: StateFlow<ProfessorMediaPlaybackSnapshot> = _state.asStateFlow()

    @Volatile
    private var commandHandler: ((ProfessorMediaCommand) -> Unit)? = null

    fun setCommandHandler(handler: ((ProfessorMediaCommand) -> Unit)?) {
        commandHandler = handler
    }

    fun updateState(snapshot: ProfessorMediaPlaybackSnapshot) {
        _state.value = snapshot
    }

    fun clear() {
        _state.value = ProfessorMediaPlaybackSnapshot()
    }

    fun dispatchCommand(command: ProfessorMediaCommand) {
        commandHandler?.invoke(command)
    }
}
