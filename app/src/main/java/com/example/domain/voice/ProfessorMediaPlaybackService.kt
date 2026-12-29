package com.example.domain.voice

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import com.example.R
import com.example.core.AppLanguage
import com.example.domain.ecosystem.StudyDeepLinkContract
import com.example.domain.ecosystem.StudyNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * User-initiated foreground service exposing Android MediaSession controls
 * (Pause, Resume, Stop, Return to Smartboard) for active AI Professor lessons.
 * Stops immediately when playback stops or the session ends.
 */
class ProfessorMediaPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isForegroundStarted = false

    override fun onCreate() {
        super.onCreate()
        StudyNotificationManager.ensureChannels(this)
        mediaSession = MediaSession(this, "AIStudyProfessorSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    ProfessorPlaybackStateBus.dispatchCommand(ProfessorMediaCommand.RESUME)
                }

                override fun onPause() {
                    ProfessorPlaybackStateBus.dispatchCommand(ProfessorMediaCommand.PAUSE)
                }

                override fun onStop() {
                    ProfessorPlaybackStateBus.dispatchCommand(ProfessorMediaCommand.STOP)
                    stopSelfCleanly()
                }
            })
            isActive = true
        }

        serviceScope.launch {
            ProfessorPlaybackStateBus.state.collectLatest { snap ->
                if (!snap.isSessionActive) {
                    stopSelfCleanly()
                } else {
                    updateMediaSessionAndNotification(snap)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> ProfessorPlaybackStateBus.dispatchCommand(ProfessorMediaCommand.PAUSE)
            ACTION_RESUME -> ProfessorPlaybackStateBus.dispatchCommand(ProfessorMediaCommand.RESUME)
            ACTION_STOP -> {
                ProfessorPlaybackStateBus.dispatchCommand(ProfessorMediaCommand.STOP)
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            else -> {
                val snap = ProfessorPlaybackStateBus.state.value
                if (snap.isSessionActive) {
                    updateMediaSessionAndNotification(snap)
                } else {
                    stopSelfCleanly()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun updateMediaSessionAndNotification(snap: ProfessorMediaPlaybackSnapshot) {
        val session = mediaSession ?: return
        val pbState = when {
            snap.isPlaying -> PlaybackState.STATE_PLAYING
            snap.isLoading -> PlaybackState.STATE_BUFFERING
            snap.isPaused -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_STOPPED
        }
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_STOP
                )
                .setState(pbState, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (snap.isPlaying) 1f else 0f)
                .build()
        )
        val title = snap.lessonTitle.ifBlank { "AI Professor Lesson" }
        val artist = snap.sessionTitle.ifBlank { "KNOWRA" }
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .build()
        )

        val returnIntent = StudyDeepLinkContract.createMainActivityIntent(
            this,
            StudyDeepLinkContract.DeepLinkDestination(
                target = StudyDeepLinkContract.TARGET_AI_PROFESSOR,
                subjectId = snap.subjectId,
                origin = "notif_professor_media"
            )
        )
        val returnPending = PendingIntent.getActivity(
            this,
            9200,
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(this, ProfessorMediaPlaybackService::class.java).apply {
            action = if (snap.isPlaying || snap.isLoading) ACTION_PAUSE else ACTION_RESUME
        }
        val togglePending = PendingIntent.getService(
            this,
            9201,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this,
            9202,
            Intent(this, ProfessorMediaPlaybackService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIcon = if (snap.isPlaying || snap.isLoading) android.R.drawable.ic_media_pause
        else android.R.drawable.ic_media_play
        val toggleTitle = if (snap.isPlaying || snap.isLoading) "Pause" else "Resume"

        val stepText = if (snap.totalSegments > 0) {
            "$artist • Step ${(snap.segmentIndex + 1).coerceAtMost(snap.totalSegments)}/${snap.totalSegments}"
        } else {
            artist
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, StudyNotificationManager.CHANNEL_PROFESSOR_PLAYBACK)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(stepText)
            .setContentIntent(returnPending)
            .setOngoing(snap.isPlaying || snap.isLoading)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, toggleIcon), toggleTitle, togglePending).build())
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "Stop", stopPending).build())
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1)
            )
            .build()

        if (!isForegroundStarted) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        StudyNotificationManager.NOTIF_ID_PROFESSOR_PLAYBACK,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(StudyNotificationManager.NOTIF_ID_PROFESSOR_PLAYBACK, notification)
                }
                isForegroundStarted = true
            }
        } else {
            runCatching {
                val nm = getSystemService(android.app.NotificationManager::class.java)
                nm?.notify(StudyNotificationManager.NOTIF_ID_PROFESSOR_PLAYBACK, notification)
            }
        }
    }

    private fun stopSelfCleanly() {
        isForegroundStarted = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        stopSelf()
    }

    override fun onDestroy() {
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.domain.voice.ACTION_PROF_START"
        const val ACTION_PAUSE = "com.example.domain.voice.ACTION_PROF_PAUSE"
        const val ACTION_RESUME = "com.example.domain.voice.ACTION_PROF_RESUME"
        const val ACTION_STOP = "com.example.domain.voice.ACTION_PROF_STOP"

        fun syncWithPlaybackState(context: Context, enabled: Boolean, language: AppLanguage = AppLanguage.EN) {
            val snap = ProfessorPlaybackStateBus.state.value
            if (!enabled || !snap.isSessionActive || (!snap.isPlaying && !snap.isPaused && !snap.isLoading)) {
                stopService(context)
                return
            }
            if (!StudyNotificationManager.hasNotificationPermission(context)) return
            StudyNotificationManager.ensureChannels(context, language)
            val intent = Intent(context, ProfessorMediaPlaybackService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stopService(context: Context) {
            runCatching {
                context.stopService(Intent(context, ProfessorMediaPlaybackService::class.java))
            }
        }
    }
}
