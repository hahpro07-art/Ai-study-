package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.KnowraIceCyan
import com.example.ui.theme.KnowraMidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.studioHairlineBorder

/**
 * Navigation destination metadata used by both phone NavigationBar and tablet NavigationRail.
 */
data class KnowraNavItem<T>(
    val route: T,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0
)

/**
 * Phone-optimized 5-destination Material 3 bottom navigation bar respecting edge-to-edge
 * WindowInsets.navigationBars and >= 48dp touch targets.
 */
@Composable
fun <T> KnowraBottomNavigationBar(
    items: List<KnowraNavItem<T>>,
    selectedRoute: T,
    onSelectRoute: (T) -> Unit,
    routeTag: (T) -> String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars
        ) {
            val navColors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.secondary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
            items.forEach { item ->
                val isSelected = selectedRoute == item.route
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onSelectRoute(item.route) },
                    colors = navColors,
                    icon = {
                        if (item.badgeCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ) {
                                        Text(
                                            text = if (item.badgeCount > 99) "99+" else item.badgeCount.toString(),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                                        )
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    label = {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("nav_tab_${routeTag(item.route)}")
                )
            }
        }
    }
}

/**
 * Adaptive tablet/foldable KNOWRA NavigationRail rendered on the start edge when width >= 840dp.
 * Anchored in deep Midnight Navy identity with the official KNOWRA emblem at top and quick
 * AI Engine / Tasks / Account actions at the bottom.
 */
@Composable
fun <T> KnowraTabletNavigationRail(
    items: List<KnowraNavItem<T>>,
    selectedRoute: T,
    onSelectRoute: (T) -> Unit,
    routeTag: (T) -> String,
    activeTasksCount: Int,
    isSignedIn: Boolean,
    aiEngineContentDescription: String,
    tasksContentDescription: String,
    accountContentDescription: String,
    onOpenAiEngine: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = KnowraMidnightNavy,
        contentColor = Color.White,
        modifier = modifier
            .width(86.dp)
            .fillMaxHeight()
    ) {
        androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxHeight()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(vertical = 14.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ScholarAtelierMonogram(
                    size = 42.dp,
                    modifier = Modifier.testTag("rail_knowra_brand_mark")
                )
                Text(
                    text = "KNOWRA",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = KnowraIceCyan,
                    maxLines = 1
                )

                Spacer(Modifier.height(10.dp))

                items.forEach { item ->
                    val isSelected = selectedRoute == item.route
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ScholarRadius.md))
                            .clickable { onSelectRoute(item.route) }
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("nav_rail_${routeTag(item.route)}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(54.dp)
                                .height(32.dp)
                                .clip(RoundedCornerShape(ScholarRadius.pill))
                                .background(
                                    if (isSelected) KnowraIceCyan.copy(alpha = 0.22f)
                                    else Color.Transparent
                                )
                        ) {
                            if (item.badgeCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = KnowraIceCyan,
                                            contentColor = KnowraMidnightNavy
                                        ) {
                                            Text(
                                                text = if (item.badgeCount > 99) "99+" else item.badgeCount.toString(),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                        tint = if (isSelected) KnowraIceCyan else Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label,
                                    tint = if (isSelected) KnowraIceCyan else Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                if (activeTasksCount > 0) {
                    IconButton(
                        onClick = onOpenTasks,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("rail_tasks_button")
                    ) {
                        BadgedBox(
                            badge = {
                                Badge(
                                    containerColor = KnowraIceCyan,
                                    contentColor = KnowraMidnightNavy
                                ) {
                                    Text(
                                        text = activeTasksCount.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                                    )
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = tasksContentDescription,
                                tint = KnowraIceCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenAiEngine,
                    modifier = Modifier
                        .size(ScholarSizes.minTouchTarget)
                        .testTag("rail_ai_engine_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = aiEngineContentDescription,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = onOpenAccount,
                    modifier = Modifier
                        .size(ScholarSizes.minTouchTarget)
                        .testTag("rail_account_button")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSignedIn) KnowraIceCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.12f),
                        border = studioHairlineBorder(0.45f),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                                contentDescription = accountContentDescription,
                                tint = if (isSignedIn) KnowraIceCyan else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            VerticalDivider(
                thickness = 0.75.dp,
                color = KnowraIceCyan.copy(alpha = 0.14f)
            )
        }
    }
}
