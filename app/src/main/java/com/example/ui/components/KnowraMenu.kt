package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(min = 224.dp, max = 336.dp),
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f)),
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
    colors: MenuItemColors = MenuDefaults.itemColors(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
) {
    val palette = MaterialTheme.colorScheme
    DropdownMenuItem(
        modifier = modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp)).background(palette.surface).heightIn(min = 52.dp),
        text = { ProvideTextStyle(MaterialTheme.typography.labelLarge) { text() } },
        leadingIcon = leadingIcon?.let { icon ->
            @Composable {
                Box(Modifier.size(34.dp).background(palette.secondaryContainer.copy(alpha = .58f), CircleShape),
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
