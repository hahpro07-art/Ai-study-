package com.example.ui.components.study

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.remote.StudyFlashcard
import com.example.domain.rag.PdfCitation
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.components.AiSourceDot
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

private enum class FlashcardFilter {
    ALL, NEEDS_REVIEW, MASTERED
}

/**
 * Focused Active-Recall Flashcards Workspace:
 * - Filter chips (All / Needs Review / Mastered)
 * - Mastery progress bar & live position counter
 * - Smooth animated Front/Back card with semantic Prompt/Answer badges & internal scroll for long backs
 * - Accessible Prev/Next stepper, source page jump, and Session Completion card
 */
@Composable
fun InteractiveFlashcardDeck(
    cards: List<StudyFlashcard>,
    strings: StudyStrings,
    language: AppLanguage,
    onToggleMastery: (StudyFlashcard, Boolean) -> Unit,
    onJumpToCitation: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (cards.isEmpty()) return

    val isAr = language == AppLanguage.AR
    val semantic = MaterialTheme.scholarColors
    var activeFilter by remember { mutableStateOf(FlashcardFilter.ALL) }
    var currentIndex by remember(cards.size, activeFilter) { mutableIntStateOf(0) }
    var sessionCompleted by remember(cards.size, activeFilter) { mutableStateOf(false) }

    val masteredTotal = remember(cards) { cards.count { it.mastered } }
    val unmasteredTotal = cards.size - masteredTotal
    val filteredCards = remember(cards, activeFilter) {
        when (activeFilter) {
            FlashcardFilter.ALL -> cards
            FlashcardFilter.NEEDS_REVIEW -> cards.filter { !it.mastered }
            FlashcardFilter.MASTERED -> cards.filter { it.mastered }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Mastery Progress Header
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.75f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.masteredCount(masteredTotal, cards.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (filteredCards.isNotEmpty() && !sessionCompleted) {
                        val safeIdx = currentIndex.coerceIn(0, filteredCards.lastIndex)
                        Text(
                            text = strings.cardProgress(safeIdx + 1, filteredCards.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { masteredTotal.toFloat() / cards.size.coerceAtLeast(1) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(ScholarRadius.pill))
                )

                // Deck Filter Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = activeFilter == FlashcardFilter.ALL,
                        onClick = { activeFilter = FlashcardFilter.ALL; sessionCompleted = false },
                        label = {
                            Text(
                                text = if (isAr) "الكل (${cards.size})" else "${com.example.core.uiLabel("All")} (${cards.size})",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    FilterChip(
                        selected = activeFilter == FlashcardFilter.NEEDS_REVIEW,
                        onClick = { activeFilter = FlashcardFilter.NEEDS_REVIEW; sessionCompleted = false },
                        label = {
                            Text(
                                text = if (isAr) "تحتاج مراجعة ($unmasteredTotal)" else "${com.example.core.uiLabel("Needs Review")} ($unmasteredTotal)",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    FilterChip(
                        selected = activeFilter == FlashcardFilter.MASTERED,
                        onClick = { activeFilter = FlashcardFilter.MASTERED; sessionCompleted = false },
                        label = {
                            Text(
                                text = if (isAr) "متقنة ($masteredTotal)" else "${com.example.core.uiLabel("Mastered")} ($masteredTotal)",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
        }

        // 2. Empty Filtered State / Session Completion Celebration / Active Card
        if (filteredCards.isEmpty() || sessionCompleted) {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.xl),
                color = semantic.successContainer.copy(alpha = 0.6f),
                border = studioHairlineBorder(0.75f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = null,
                        tint = semantic.onSuccessContainer,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = when {
                            activeFilter == FlashcardFilter.NEEDS_REVIEW && filteredCards.isEmpty() ->
                                if (isAr) "أحسنت! أتقنت جميع البطاقات في هذه المجموعة"
                                else com.example.core.uiLabel("All caught up! Every card is mastered")
                            activeFilter == FlashcardFilter.MASTERED && filteredCards.isEmpty() ->
                                if (isAr) "لا توجد بطاقات متقنة بعد — ابدأ المراجعة الآن"
                                else "${com.example.core.uiLabel("No mastered cards yet — start reviewing")}!"
                            else ->
                                if (isAr) "انتهت جولة المراجعة!"
                                else "${com.example.core.uiLabel("Deck review complete")}!"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = semantic.onSuccessContainer,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = strings.masteredCount(masteredTotal, cards.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.onSuccessContainer.copy(alpha = 0.85f)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        if (unmasteredTotal > 0 && activeFilter != FlashcardFilter.NEEDS_REVIEW) {
                            OutlinedButton(
                                onClick = {
                                    activeFilter = FlashcardFilter.NEEDS_REVIEW
                                    currentIndex = 0
                                    sessionCompleted = false
                                },
                                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                            ) {
                                Text(if (isAr) "مراجعة المتبقية ($unmasteredTotal)" else "${com.example.core.uiLabel("Review Remaining")} ($unmasteredTotal)")
                            }
                        }
                        Button(
                            onClick = {
                                activeFilter = FlashcardFilter.ALL
                                currentIndex = 0
                                sessionCompleted = false
                            },
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "إعادة عرض الكل" else com.example.core.uiLabel("Review All"))
                        }
                    }
                }
            }
            return
        }

        val safeIndex = currentIndex.coerceIn(0, filteredCards.lastIndex)
        val card = filteredCards[safeIndex]
        var flipped by remember(card.id) { mutableStateOf(false) }
        val citation = remember(card.citation) { PdfCitation.fromStorageString(card.citation) }

        // 3. Adaptive Flippable Flashcard with Front/Back Badge & Scrollable Content
        Card(
            onClick = { flipped = !flipped },
            shape = RoundedCornerShape(ScholarRadius.xl),
            border = if (flipped) BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
            else studioHairlineBorder(),
            colors = CardDefaults.cardColors(
                containerColor = if (flipped) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 220.dp, max = 380.dp)
                .testTag("flashcard_flip_surface")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top semantic side badge + review count + source citation
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = if (flipped) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = if (flipped) {
                                if (isAr) "الإجابة" else com.example.core.uiLabel("Answer")
                            } else {
                                if (isAr) "السؤال" else com.example.core.uiLabel("Question")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (flipped) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (card.mastered) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.pill),
                                color = semantic.successContainer
                            ) {
                                Text(
                                    text = if (isAr) "متقنة" else com.example.core.uiLabel("Mastered"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = semantic.onSuccessContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (citation != null) {
                            AiSourceDot(
                                anchor = PdfSourceAnchor(
                                    documentName = citation.fileName,
                                    pageNumber = citation.pageNumber,
                                    exactQuote = card.front,
                                    extractedText = card.back
                                ),
                                language = language,
                                onNavigateToSource = { anchor ->
                                    onJumpToCitation(anchor.documentName, anchor.pageNumber)
                                }
                            )
                        }
                    }
                }

                // Main card body (scrollable if answer is long, centered vertically when short)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp)
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = flipped,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "flashcardSideTransition"
                    ) { isBack ->
                        Text(
                            text = if (isBack) card.back else card.front,
                            style = if (isBack) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
                            fontWeight = if (isBack) FontWeight.Normal else FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        )
                    }
                }

                // Bottom flip hint
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Flip,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = strings.tapToFlip,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 4. Mastery Actions (SM-2 / Mastery state preserved)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onToggleMastery(card, false)
                    flipped = false
                    if (safeIndex < filteredCards.lastIndex) {
                        currentIndex++
                    } else {
                        sessionCompleted = true
                    }
                },
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(strings.needsReview, fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = {
                    onToggleMastery(card, true)
                    flipped = false
                    if (safeIndex < filteredCards.lastIndex) {
                        currentIndex++
                    } else {
                        sessionCompleted = true
                    }
                },
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.markMastered, fontWeight = FontWeight.Bold)
            }
        }

        // 5. Prev / Next Card Stepper
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = { flipped = false; currentIndex = (safeIndex - 1).coerceAtLeast(0) },
                enabled = safeIndex > 0,
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(if (isAr) "السابق" else com.example.core.uiLabel("Previous"))
            }

            Text(
                text = "${safeIndex + 1} / ${filteredCards.size}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FilledTonalButton(
                onClick = { flipped = false; currentIndex = (safeIndex + 1).coerceAtMost(filteredCards.lastIndex) },
                enabled = safeIndex < filteredCards.lastIndex,
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(if (isAr) "التالي" else com.example.core.uiLabel("Next"))
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null)
            }
        }
    }
}
