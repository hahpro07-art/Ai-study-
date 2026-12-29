package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun KnowraMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    focusable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest,
        properties = androidx.compose.ui.window.PopupProperties(focusable = focusable),
        modifier = modifier.widthIn(min = 248.dp, max = 336.dp),
        shape = RoundedCornerShape(24.dp),
        containerColor = if (dark) Color(0xFF141C2B) else Color.White,
        tonalElevation = 0.dp,
        shadowElevation = 14.dp,
        border = BorderStroke(1.dp, Color(0x337391B5)),
        content = content
    )
}

@Composable
internal fun KnowraMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors = MenuDefaults.itemColors(leadingIconColor = MaterialTheme.colorScheme.primary),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
    DropdownMenuItem(
        modifier = modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp)).background(if (dark) Color(0xFF1E2B40) else Color(0xFFF4F7FC)).heightIn(min = 52.dp),
        text = { ProvideTextStyle(MaterialTheme.typography.labelLarge) { text() } },
        leadingIcon = leadingIcon?.let { icon ->
            @Composable {
                Box(Modifier.size(34.dp).background(if (dark) Color(0xFF304866) else Color(0xFFE0EDFF), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center) { icon() }
            }
        },
        trailingIcon = trailingIcon, enabled = enabled, colors = colors,
        contentPadding = contentPadding, onClick = onClick
    )
}

@Composable
internal fun AccountAvatar(name: String?, photo: String?, label: String) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, photo) {
        value = null
        if (photo?.startsWith("https://") == true) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = java.net.URL(photo).openConnection() as javax.net.ssl.HttpsURLConnection
                    connection.connectTimeout = 3500
                    connection.readTimeout = 3500
                    try {
                        connection.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
                    } finally { connection.disconnect() }
                }.getOrNull()
            }
        }
    }
    val initial = name?.trim()?.firstOrNull()?.uppercase()
    val picture = bitmap
    Box(Modifier.fillMaxSize().clip(CircleShape).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        when {
            picture != null -> Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            initial != null -> Text(initial, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            else -> Icon(Icons.Rounded.AccountCircle, null, modifier = Modifier.size(20.dp))
        }
    }
}

// Share only while the two panes are visible together. Keep callbacks tied to the live reader.
internal typealias ReaderItems = @Composable (dismiss: () -> Unit) -> Unit
internal class ReaderMenu {
    var items by mutableStateOf<State<ReaderItems>?>(null)
}
internal val LocalReaderMenu = staticCompositionLocalOf<ReaderMenu?> { null }

internal enum class ReaderSection(val ar: String, val en: String) {
    PAGE("الصفحة", "Page"), FILE("الملف", "File"), VIEW("العرض", "View")
}

internal val LocalReaderSection = compositionLocalOf { ReaderSection.PAGE }

@Composable
internal fun ReaderSections(isAr: Boolean, content: @Composable (ReaderSection) -> Unit) {
    var current by remember { mutableStateOf(ReaderSection.PAGE) }
    val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
    Row(
        Modifier.padding(horizontal = 8.dp, vertical = 5.dp).fillMaxWidth()
            .background(if (dark) Color(0xFF243248) else Color(0xFFEAF0FA), RoundedCornerShape(16.dp))
            .padding(4.dp)
    ) {
        ReaderSection.entries.forEach { section ->
            val active = current == section
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (active) Color(0xFF225CC0) else Color.Transparent)
                    .selectable(active, role = Role.Tab) { current = section }
                    .heightIn(min = 42.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (isAr) section.ar else section.en, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    CompositionLocalProvider(LocalReaderSection provides current) { content(current) }
}
