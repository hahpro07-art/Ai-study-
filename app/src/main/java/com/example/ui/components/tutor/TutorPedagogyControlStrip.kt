package com.example.ui.components.tutor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.ui.theme.ScholarRadius

/**
 * Cognitive depth levels aligned with Bloom's Taxonomy for adaptive AI tutoring.
 */
enum class BloomTutorDepth(
    val arLabel: String,
    val enLabel: String,
    val arDirective: String,
    val enDirective: String
) {
    UNDERSTAND(
        arLabel = "الفهم",
        enLabel = "Understand",
        arDirective = "ركز على الفهم الأساسي وربط المفهوم بالفكرة الرئيسية بعبارات واضحة ومباشرة.",
        enDirective = "Focus on foundational comprehension and clear conceptual connections."
    ),
    APPLY(
        arLabel = "التطبيق",
        enLabel = "Apply",
        arDirective = "اشرح عبر مثال عملي أو مسألة محلولة خطوة بخطوة لتطبيق المفهوم مباشرة.",
        enDirective = "Teach through a worked practical example or problem applying the concept."
    ),
    ANALYZE(
        arLabel = "التحليل",
        enLabel = "Analyze",
        arDirective = "حلّل السبب والنتيجة وقارن بين الأجزاء والعلاقات الدقيقة والأخطاء الشائعة.",
        enDirective = "Analyze cause-and-effect, subtle relationships, contrasts, and common pitfalls."
    ),
    EVALUATE(
        arLabel = "التقييم",
        enLabel = "Evaluate",
        arDirective = "اطرح حالة اختبارية نقدية أو مقارنة عميقة تقيس قدرتي على التبرير والحكم العلمي.",
        enDirective = "Challenge me with an evaluative scenario or justification-focused question."
    )
}

/**
 * Builds the pedagogical prompt suffix combining Bloom depth and optional Socratic scaffolding.
 */
fun buildPedagogyPrompt(
    baseAction: String,
    depth: BloomTutorDepth,
    socraticMode: Boolean,
    language: AppLanguage
): String {
    val isAr = language == AppLanguage.AR
    val parts = mutableListOf<String>()
    parts += baseAction
    parts += if (isAr) {
        "[مستوى بلوم: ${depth.arLabel}] ${depth.arDirective}"
    } else {
        "[${com.example.core.uiLabel("Bloom Level")}: ${depth.enLabel}] ${depth.enDirective}"
    }
    if (socraticMode) {
        parts += if (isAr) {
            "[الأسلوب السقراطي مفعّل] لا تعطِ الجواب النهائي فوراً؛ قدّمني بخطوة تلميحية أو سؤال موجّه واحد قصير يقودني للاكتشاف."
        } else {
            "[${com.example.core.uiLabel("Socratic Mode ON] Do not reveal the final answer immediately; lead with a short hint or one guiding question")}."
        }
    }
    return parts.joinToString("\n")
}

/**
 * Compact pedagogy & mastery pulse-check strip for the Smart Tutor studio:
 *  - Bloom's Taxonomy cognitive depth chips
 *  - Socratic hint-before-answer mode toggle
 *  - Single-tap Mastery/Confidence pulse buttons firing tailored next-turn prompts
 */
@Composable
fun TutorPedagogyControlStrip(
    language: AppLanguage,
    selectedDepth: BloomTutorDepth,
    socraticMode: Boolean,
    enabled: Boolean,
    onSelectDepth: (BloomTutorDepth) -> Unit,
    onToggleSocratic: () -> Unit,
    onTriggerPulseCheck: (prompt: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(ScholarRadius.md),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("tutor_pedagogy_control_strip")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Bloom's Taxonomy Depth + Socratic Mode Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                FilterChip(
                    selected = socraticMode,
                    onClick = onToggleSocratic,
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (isAr) "سقراطي (تلميح قبل الجواب)" else com.example.core.uiLabel("Socratic Mode"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (socraticMode) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tutor_socratic_mode_chip")
                )
                BloomTutorDepth.entries.forEach { depth ->
                    FilterChip(
                        selected = depth == selectedDepth,
                        onClick = { onSelectDepth(depth) },
                        enabled = enabled,
                        shape = RoundedCornerShape(16.dp),
                        label = {
                            Text(
                                text = if (isAr) depth.arLabel else depth.enLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (depth == selectedDepth) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tutor_bloom_chip_${depth.name.lowercase()}")
                    )
                }
            }

            // Row 2: One-Tap Mastery / Confidence Pulse Checks
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = {
                        val base = if (isAr) {
                            "فهمت هذه النقطة تماماً ✓ انتقل للخطوة التالية و اربطها بما سبق باختصار."
                        } else {
                            "${com.example.core.uiLabel("I got this completely ✓ Move to the next step and briefly connect it to what came before")}."
                        }
                        onTriggerPulseCheck(buildPedagogyPrompt(base, selectedDepth, socraticMode, language))
                    },
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text(
                            text = if (isAr) "فهمت تمام ✓" else "${com.example.core.uiLabel("Got it")} ✓",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tutor_pulse_got_it")
                )
                AssistChip(
                    onClick = {
                        val base = if (isAr) {
                            "أحتاج مثالاً عملياً أو تشبيهاً واقعياً يوضّح هذه الفكرة مع خطوات واضحة."
                        } else {
                            "${com.example.core.uiLabel("Give me a concrete practical example or everyday analogy illustrating this idea step by step")}."
                        }
                        onTriggerPulseCheck(buildPedagogyPrompt(base, selectedDepth, socraticMode, language))
                    },
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = {
                        Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text(
                            text = if (isAr) "أحتاج مثالاً" else com.example.core.uiLabel("Need Example"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tutor_pulse_example")
                )
                AssistChip(
                    onClick = {
                        val base = if (isAr) {
                            "بسّطها لي أكثر: اشرح نفس الفكرة من الصفر بكلمات يومية سهلة جداً وتجنّب التعقيد."
                        } else {
                            "${com.example.core.uiLabel("Simplify this for me: explain the same idea from scratch in plain everyday language")}."
                        }
                        onTriggerPulseCheck(buildPedagogyPrompt(base, selectedDepth, socraticMode, language))
                    },
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text(
                            text = if (isAr) "بسّطها لي" else com.example.core.uiLabel("Simplify"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tutor_pulse_simplify")
                )
                AssistChip(
                    onClick = {
                        val base = if (isAr) {
                            "اختبر فهمي الآن بسؤال واحد مركّز وتفاعلي على هذه النقطة فقط، وانتظر إجابتي."
                        } else {
                            "${com.example.core.uiLabel("Quiz me now with one focused interactive question on this exact point, and wait for my answer")}."
                        }
                        onTriggerPulseCheck(buildPedagogyPrompt(base, selectedDepth, socraticMode, language))
                    },
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = {
                        Icon(Icons.Rounded.Quiz, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text(
                            text = if (isAr) "اختبرني" else com.example.core.uiLabel("Quiz Me"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tutor_pulse_quiz")
                )
            }
        }
    }
}
