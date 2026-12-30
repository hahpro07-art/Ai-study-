package com.example.ui.components

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private enum class KbAddSelectionMode {
    CURRENT_PAGE,
    CUSTOM_RANGE,
    MISSING_PAGES
}

/**
 * Pure-Kotlin parser for user page range expressions such as:
 * - `"36"` -> `[36]`
 * - `"36-38"` -> `[36, 37, 38]`
 * - `"12, 36-38, 45"` -> `[12, 36, 37, 38, 45]`
 * Automatically clamps to `1..totalPages`, deduplicates, and sorts ascending.
 */
fun parseRequestedPageNumbers(input: String, totalPages: Int): List<Int> {
    if (input.isBlank() || totalPages <= 0) return emptyList()
    val result = sortedSetOf<Int>()
    val normalized = input
        .replace('،', ',')
        .replace('–', '-')
        .replace('—', '-')
    for (token in normalized.split(",", ";", " ")) {
        val part = token.trim()
        if (part.isEmpty()) continue
        if ('-' in part) {
            val bounds = part.split("-", limit = 2)
            val start = bounds.getOrNull(0)?.trim()?.toIntOrNull()
            val end = bounds.getOrNull(1)?.trim()?.toIntOrNull()
            if (start != null && end != null) {
                val lo = minOf(start, end).coerceIn(1, totalPages)
                val hi = maxOf(start, end).coerceIn(1, totalPages)
                for (p in lo..hi) {
                    result.add(p)
                }
            }
        } else {
            val single = part.toIntOrNull()
            if (single != null && single in 1..totalPages) {
                result.add(single)
            }
        }
    }
    return result.toList()
}

@Composable
fun AddPagesToKnowledgeBaseDialog(
    documentName: String,
    currentPageNumber: Int,
    totalPages: Int,
    missingPages: List<Int>,
    isAr: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (pageNumbers: List<Int>, generateExplanation: Boolean) -> Unit
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safeCurrent = currentPageNumber.coerceIn(1, safeTotal)
    var selectionMode by remember {
        mutableStateOf(
            if (safeCurrent in missingPages) KbAddSelectionMode.CURRENT_PAGE
            else if (missingPages.isNotEmpty()) KbAddSelectionMode.MISSING_PAGES
            else KbAddSelectionMode.CURRENT_PAGE
        )
    }
    var customRangeText by remember { mutableStateOf("$safeCurrent") }
    var generateExplanation by remember { mutableStateOf(true) }

    val resolvedPages = remember(selectionMode, customRangeText, safeCurrent, safeTotal, missingPages) {
        when (selectionMode) {
            KbAddSelectionMode.CURRENT_PAGE -> listOf(safeCurrent)
            KbAddSelectionMode.CUSTOM_RANGE -> parseRequestedPageNumbers(customRangeText, safeTotal)
            KbAddSelectionMode.MISSING_PAGES -> missingPages.filter { it in 1..safeTotal }.distinct().sorted()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "إضافة صفحات إلى المواضيع" else com.example.core.uiLabel("Add Pages to Topics"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isAr) {
                        "تتم فهرسة الصفحات المحددة فقط ودمجها تزايدياً في المواضيع الحالية لملف «$documentName» دون حذف أو إعادة بناء أي صفحات مفهرسة سابقاً."
                    } else {
                        "${com.example.core.uiLabel("Only the selected pages will be extracted, OCR-checked if needed, and merged incrementally into the existing Topics for")} \"$documentName\" ${com.example.core.uiLabel("without deleting or rebuilding existing pages")}."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectionMode == KbAddSelectionMode.CURRENT_PAGE,
                        onClick = { selectionMode = KbAddSelectionMode.CURRENT_PAGE },
                        label = {
                            Text(
                                if (isAr) "الصفحة الحالية فقط (صفحة $safeCurrent)"
                                else "${com.example.core.uiLabel("Current page only (Page")} $safeCurrent)"
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kb_add_current_page_chip")
                    )

                    if (missingPages.isNotEmpty()) {
                        FilterChip(
                            selected = selectionMode == KbAddSelectionMode.MISSING_PAGES,
                            onClick = { selectionMode = KbAddSelectionMode.MISSING_PAGES },
                            label = {
                                val preview = missingPages.take(6).joinToString(", ") +
                                    if (missingPages.size > 6) "..." else ""
                                Text(
                                    if (isAr) "كل الصفحات الناقصة (${missingPages.size} صفحة: $preview)"
                                    else "${com.example.core.uiLabel("All missing pages")} (${missingPages.size}: $preview)"
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("kb_add_missing_pages_chip")
                        )
                    }

                    FilterChip(
                        selected = selectionMode == KbAddSelectionMode.CUSTOM_RANGE,
                        onClick = { selectionMode = KbAddSelectionMode.CUSTOM_RANGE },
                        label = {
                            Text(
                                if (isAr) "نطاق صفحات مخصص (مثال: 36-38 أو 12, 36)"
                                else "${com.example.core.uiLabel("Custom page range (e.g., 36-38 or 12, 36")})"
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kb_add_custom_range_chip")
                    )
                }

                if (selectionMode == KbAddSelectionMode.CUSTOM_RANGE) {
                    OutlinedTextField(
                        value = customRangeText,
                        onValueChange = { customRangeText = it },
                        singleLine = true,
                        label = { Text(if (isAr) "أرقام الصفحات (1 - $safeTotal)" else "${com.example.core.uiLabel("Page numbers (1")} - $safeTotal)") },
                        placeholder = { Text("36-38") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kb_add_custom_range_input")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = generateExplanation,
                        onCheckedChange = { generateExplanation = it },
                        modifier = Modifier.testTag("kb_add_generate_explanation_checkbox")
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isAr) {
                            "توليد شرح تعليمي مفصّل للصفحة الأولى المضافة بعد الفهرسة"
                        } else {
                            com.example.core.uiLabel("Also generate detailed educational explanation for the first added page")
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val summary = if (resolvedPages.isEmpty()) {
                        if (isAr) "أدخل رقم صفحة صالح بين 1 و $safeTotal" else "${com.example.core.uiLabel("Enter valid page numbers between 1 and")} $safeTotal"
                    } else {
                        val preview = resolvedPages.take(10).joinToString(", ") +
                            if (resolvedPages.size > 10) " (+${resolvedPages.size - 10})" else ""
                        if (isAr) "سيتم معالجة ${resolvedPages.size} صفحة تزايدياً في الخلفية: $preview"
                        else "${com.example.core.uiLabel("Will incrementally index")} ${resolvedPages.size} ${com.example.core.uiLabel("page(s) in background")}: $preview"
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(resolvedPages, generateExplanation) },
                enabled = resolvedPages.isNotEmpty(),
                modifier = Modifier.testTag("kb_add_confirm_button")
            ) {
                Text(if (isAr) "إضافة الآن" else com.example.core.uiLabel("Add Now"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
            }
        }
    )
}
