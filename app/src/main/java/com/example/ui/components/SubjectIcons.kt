package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Engineering
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Science
import androidx.compose.ui.graphics.vector.ImageVector

val SubjectIconOptions: List<Pair<String, ImageVector>> = listOf(
    "science" to Icons.Rounded.Science,
    "medicine" to Icons.Rounded.MedicalServices,
    "biotech" to Icons.Rounded.Biotech,
    "computer" to Icons.Rounded.Computer,
    "engineering" to Icons.Rounded.Engineering,
    "math" to Icons.Rounded.Calculate,
    "law" to Icons.Rounded.AccountBalance,
    "literature" to Icons.Rounded.AutoStories
)

fun iconForKey(key: String): ImageVector =
    SubjectIconOptions.firstOrNull { it.first == key }?.second ?: Icons.Rounded.AutoStories
