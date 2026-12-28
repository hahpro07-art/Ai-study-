package knowra

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import knowra.assets.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import org.jetbrains.compose.resources.Font

@Composable
internal fun fontFamily(name: String): FontFamily = FontFamily(Font(when (name) {
    "cairo" -> Res.font.cairo
    "ibm_plex_sans_arabic" -> Res.font.ibm_plex_sans_arabic
    "plus_jakarta_sans" -> Res.font.plus_jakarta_sans
    "jetbrains_mono" -> Res.font.jetbrains_mono
    else -> error("Missing Android font $name")
}))

internal fun decimal(value: Double): String {
    val tenths = kotlin.math.round(value * 10).toLong()
    return "${tenths / 10}.${tenths % 10}"
}

internal fun shortDate(epoch: Long): String {
    val date = Instant.fromEpochMilliseconds(epoch).toLocalDateTime(TimeZone.currentSystemDefault())
    return date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() } + " " + date.day
}
