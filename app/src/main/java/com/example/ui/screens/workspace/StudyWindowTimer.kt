package com.example.ui.screens.workspace

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.example.core.AppLanguage
import com.example.core.uiLabel
import kotlinx.coroutines.delay
import java.util.Locale

/** Monotonic elapsed time; no dependence on the wall clock or number of UI ticks. */
internal fun studyElapsedMillis(accumulated: Long, startedAt: Long, now: Long): Long =
    accumulated.coerceAtLeast(0L) + if (startedAt >= 0L && now >= startedAt) now - startedAt else 0L

private fun timerTitle(language: AppLanguage): String = when (language.resolved()) {
    AppLanguage.AR -> "مؤقت الدراسة"
    AppLanguage.EN -> "Study timer"
    AppLanguage.ZH_HANS -> "学习计时器"
    AppLanguage.ZH_HANT -> "學習計時器"
    AppLanguage.TR -> "Çalışma sayacı"
    AppLanguage.ES -> "Cronómetro de estudio"
    AppLanguage.PT_BR -> "Cronômetro de estudo"
    AppLanguage.IT -> "Cronometro di studio"
    AppLanguage.JA -> "学習タイマー"
    AppLanguage.KO -> "학습 타이머"
    AppLanguage.DE -> "Lernzeitmesser"
    AppLanguage.TH -> "ตัวจับเวลาเรียน"
    AppLanguage.FR -> "Chronomètre d’étude"
    AppLanguage.VI -> "Đồng hồ học tập"
    AppLanguage.PL -> "Stoper nauki"
    AppLanguage.ID -> "Pengukur waktu belajar"
    AppLanguage.RU -> "Таймер учёбы"
    AppLanguage.HI -> "अध्ययन टाइमर"
    AppLanguage.MS -> "Pemasa belajar"
    AppLanguage.CS -> "Časovač studia"
    AppLanguage.NL -> "Studietimer"
    AppLanguage.UK -> "Таймер навчання"
    AppLanguage.EL -> "Χρονόμετρο μελέτης"
    AppLanguage.DA -> "Studietimer"
    AppLanguage.HU -> "Tanulási időmérő"
    AppLanguage.NB -> "Studietidtaker"
    AppLanguage.SV -> "Studietimer"
    AppLanguage.FI -> "Opiskeluajastin"
    AppLanguage.RO -> "Cronometru de studiu"
    AppLanguage.FIL -> "Orasan ng pag-aaral"
    AppLanguage.SYSTEM -> "Study timer"
}

@Composable
internal fun StudyWindowTimer(language: AppLanguage, buttonSize: Dp = 42.dp) {
    val ar = language == AppLanguage.AR
    var accumulated by rememberSaveable { mutableLongStateOf(0L) }
    var startedAt by rememberSaveable { mutableLongStateOf(-1L) }
    var menu by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(menu, startedAt) {
        if (menu) {
            now = SystemClock.elapsedRealtime()
            while (startedAt >= 0L) { delay(250L); now = SystemClock.elapsedRealtime() }
        }
    }
    val running = startedAt >= 0L
    Box {
        IconButton(onClick = { menu = true }, modifier = Modifier.size(buttonSize).testTag("study_timer_open")) {
            Icon(Icons.Rounded.Timer, contentDescription = timerTitle(language),
                tint = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val seconds = studyElapsedMillis(accumulated, startedAt, now) / 1000
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(timerTitle(language), style = MaterialTheme.typography.labelMedium)
                Text(String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60),
                    style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("study_timer_elapsed"))
            }
            DropdownMenuItem(
                text = { Text(if (running) (if (ar) "إيقاف مؤقت" else uiLabel("Pause", language))
                    else if (accumulated > 0L) (if (ar) "متابعة" else uiLabel("Resume", language)) else (if (ar) "بدء" else uiLabel("Start", language))) },
                onClick = {
                    val time = SystemClock.elapsedRealtime()
                    if (running) {
                        accumulated = studyElapsedMillis(accumulated, startedAt, time)
                        startedAt = -1L
                    } else startedAt = time
                    now = time
                }, modifier = Modifier.testTag("study_timer_toggle"))
            DropdownMenuItem(text = { Text(if (ar) "إعادة ضبط" else uiLabel("Reset", language)) },
                onClick = { accumulated = 0L; startedAt = -1L; now = SystemClock.elapsedRealtime() },
                modifier = Modifier.testTag("study_timer_reset"))
        }
    }
}
