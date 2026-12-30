package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.data.ai.PlanPreview

internal enum class StudyTour(val arabic: String, val english: String, val hint: String, val tip: String) {
    ADD("ابدأ بمادة", "Start with a subject",
        "من «إضافة» اختر مجلد مادة جديد، ثم افتح المادة واستورد ملفًا من الزر نفسه.",
        "Tap Add to create a subject folder. Open it and use Add again to import a file."),
    USAGE("حصتك اليوم", "Your daily allowance",
        "الدائرة تعرض نسبة ما استخدمته. اضغطها لعرض الباقات أو إعادة الجولة. افتح مستندًا لتكمل.",
        "Tap the ring for plans or to replay this tour. Open a document to continue."),
    TOPICS("مواضيع الملف", "Document topics",
        "افتح المواضيع لاختيار درس وشرحه أو مراجعة صفحاته. سنعرض أدوات الكتابة عند ظهورها.",
        "Select a topic to study its explanation or review its pages. Look for the writing tools in the reader."),
    PEN("أدوات الكتابة", "Writing tools",
        "اختر قلمًا واكتب، واضغط القلم النشط لتعديل اللون والسماكة. حرّك الصفحة بإصبعين.",
        "Choose a pen to write. Tap the active pen for color and width. Pan with two fingers."),
    SOURCE("من أين جاء الشرح؟", "Where does this come from?",
        "A معلومة من الملف، B شرح المعلّم، C معلومة إضافية من خارج الملف. لا يوجد تصنيف D حاليًا.",
        "A is from your file, B is the tutor’s explanation and C is extra context. D is currently unused."),
    RESTORE("إظهار الأقلام", "Show pens",
        "اضغط هنا لفتح شريط الكتابة واختيار القلم أو المظلّل.", "Tap here to expand the dock and choose a pen or highlighter.");

    companion object {
        const val KEY = "tour_v2"
        fun begin(context: Context) {
            if (!PlanPreview.prefs(context).contains(KEY)) restart(context)
        }
        fun restart(context: Context) {
            PlanPreview.prefs(context).edit().putInt(KEY, 0).apply()
        }
    }
}

private class TipPosition(val target: Rect, val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                                   popupContentSize: IntSize): IntOffset {
        val x = (target.center.x.toInt() - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val below = target.bottom.toInt() + gap
        val y = if (below + popupContentSize.height < windowSize.height) below else target.top.toInt() - popupContentSize.height - gap
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

internal fun Modifier.tourAnchor(step: StudyTour, ar: Boolean, enabled: Boolean = true): Modifier =
    if (!enabled) this else composed {
        val prefs = PlanPreview.prefs(LocalContext.current)
        val key = StudyTour.KEY
        var mask by remember { mutableIntStateOf(prefs.getInt(key, -1)) }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, name ->
                if (name == key) mask = prefs.getInt(key, -1)
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            mask = prefs.getInt(key, -1)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val bit = 1 shl step.ordinal
        val ready = when (step) {
            StudyTour.ADD -> true
            StudyTour.USAGE -> mask and 1 != 0
            StudyTour.TOPICS -> mask and 3 == 3
            else -> mask and 7 == 7
        }
        if (!ready || mask and bit != 0) return@composed this
        var target by remember { mutableStateOf(Rect.Zero) }
        fun complete(skip: Boolean) {
            val pair = if (step == StudyTour.PEN) 1 shl StudyTour.RESTORE.ordinal else 0
            prefs.edit().putInt(key, if (skip) -1 else mask or bit or pair).apply()
        }
        if (target.width > 0 && target.height > 0) {
            Popup(popupPositionProvider = TipPosition(target, 8), onDismissRequest = { complete(false) },
                properties = PopupProperties(focusable = true)) {
                Surface(Modifier.readerEntrance(step).padding(horizontal = 12.dp).widthIn(max = 312.dp).heightIn(max = 220.dp),
                    shape = RoundedCornerShape(20.dp), shadowElevation = 4.dp,
                    color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (ar) step.arabic else step.english, style = MaterialTheme.typography.titleMedium)
                        Text(if (ar) step.hint else step.tip, style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { complete(true) }) { Text(if (ar) "تخطي الجولة" else com.example.core.uiLabel("Skip tour"), color = MaterialTheme.colorScheme.inversePrimary) }
                            FilledTonalButton(onClick = { complete(false) }) { Text(if (ar) "فهمت" else com.example.core.uiLabel("Got it")) }
                        }
                    }
                }
            }
        }
        this.onGloballyPositioned { target = it.boundsInWindow() }
            .border(2.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(14.dp))
    }
