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
internal fun DialogBadge(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(11.dp).size(23.dp))
    }
}

@Composable
internal fun KnowraMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    focusable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val menuSurface = MaterialTheme.colorScheme.surfaceContainerLow
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest,
        properties = androidx.compose.ui.window.PopupProperties(focusable = focusable),
        modifier = modifier.widthIn(min = 216.dp, max = 312.dp),
        shape = RoundedCornerShape(24.dp),
        containerColor = menuSurface,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = {
            Column(Modifier.fillMaxWidth().readerEntrance(Unit)) { content() }
        }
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
    colors: MenuItemColors = MenuDefaults.itemColors(leadingIconColor = MaterialTheme.colorScheme.onSurface),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 3.dp)
) {
    DropdownMenuItem(
        modifier = modifier.padding(horizontal = 5.dp).clip(RoundedCornerShape(12.dp)).heightIn(min = 48.dp),
        text = { ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() } },
        leadingIcon = leadingIcon,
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
    val menuSurface = MaterialTheme.colorScheme.surfaceContainerLow
    Row(
        Modifier.padding(horizontal = 8.dp, vertical = 5.dp).fillMaxWidth()
            .background(menuSurface, RoundedCornerShape(16.dp))
            .padding(4.dp)
    ) {
        ReaderSection.entries.forEach { section ->
            val active = current == section
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(active, role = Role.Tab) { current = section }
                    .heightIn(min = 42.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (isAr) section.ar else section.en, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    CompositionLocalProvider(LocalReaderSection provides current) {
        Column(Modifier.fillMaxWidth().readerEntrance(current)) { content(current) }
    }
}

internal val KnowraDialogShape = RoundedCornerShape(com.example.ui.theme.ScholarRadius.xl)
internal val KnowraSheetShape = RoundedCornerShape(topStart = com.example.ui.theme.ScholarRadius.xl, topEnd = com.example.ui.theme.ScholarRadius.xl)

@Composable
internal fun KnowraSheetGrip() {
    Box(Modifier.padding(vertical = 14.dp).size(42.dp, 4.dp)
        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f), CircleShape))
}

@Composable
private fun OverlayTheme(content: @Composable () -> Unit) {
    val shapes = MaterialTheme.shapes
    val palette = MaterialTheme.colorScheme
    val surface = readerSurface
    MaterialTheme(
        colorScheme = remember(palette, surface) { palette.copy(surface = surface) },
        shapes = remember(shapes) {
            shapes.copy(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(22.dp), extraLarge = KnowraDialogShape)
        },
        content = content
    )
}

@Composable
internal fun KnowraDialog(
    onDismissRequest: () -> Unit,
    properties: androidx.compose.ui.window.DialogProperties = androidx.compose.ui.window.DialogProperties(),
    content: @Composable () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest, properties) {
        OverlayTheme {
            Box(Modifier.readerEntrance(Unit), propagateMinConstraints = true) { content() }
        }
    }
}

@Composable
internal fun KnowraAlert(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    shape: androidx.compose.ui.graphics.Shape = KnowraDialogShape,
    containerColor: Color = readerSurface,
    tonalElevation: androidx.compose.ui.unit.Dp = 0.dp
) {
    OverlayTheme {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = Modifier.readerEntrance(Unit).then(Modifier.clip(shape)),
            shape = shape, containerColor = containerColor, tonalElevation = tonalElevation,
            icon = icon, iconContentColor = MaterialTheme.colorScheme.primary,
            title = { ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)) { title() } },
            text = { ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() } },
            confirmButton = confirmButton, dismissButton = dismissButton
        )
    }
}
