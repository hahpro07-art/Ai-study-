package com.example.domain.ecosystem

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.example.domain.voice.ProfessorPlaybackStateBus

@RequiresApi(Build.VERSION_CODES.N)
class StudySessionTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val state = ProfessorPlaybackStateBus.state.value
        val dest = if (state.isSessionActive && state.subjectId.isNotBlank()) {
            StudyDeepLinkContract.DeepLinkDestination(
                target = StudyDeepLinkContract.TARGET_AI_PROFESSOR,
                subjectId = state.subjectId,
                origin = "qs_tile_study_session"
            )
        } else {
            StudyDeepLinkContract.DeepLinkDestination(
                target = StudyDeepLinkContract.TARGET_RECENT_SESSION,
                startImmediately = true,
                origin = "qs_tile_study_session"
            )
        }
        val intent = StudyDeepLinkContract.createMainActivityIntent(this, dest)
        launchFromTile(intent)
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val busState = ProfessorPlaybackStateBus.state.value
        if (busState.isSessionActive && busState.isPlaying) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = busState.lessonTitle.ifBlank { "AI Professor" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Playing"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "Study Session"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Start or Resume"
            }
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchFromTile(intent: android.content.Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                9101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
