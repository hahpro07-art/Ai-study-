package com.example.ui.components

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.PlanPreview
import com.example.data.ai.PreviewBudget
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.delay

@Composable
internal fun PlanMeter(uid: String?, ar: Boolean) {
    val context = LocalContext.current
    val prefs = remember { PlanPreview.prefs(context) }
    val owner = uid ?: "local_guest"
    var date by remember { mutableStateOf(PlanPreview.day()) }
    var local by remember(owner, date) { mutableLongStateOf(0L) }
    var cloud by remember(owner, date) { mutableStateOf<Long?>(null) }
    var budget by remember(owner) { mutableStateOf(PreviewBudget()) }
    var plan by remember(owner) { mutableStateOf("free") }
    var credits by remember(owner) { mutableLongStateOf(0L) }
    var open by rememberSaveable(owner) { mutableStateOf(false) }
    var guide by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(owner) {
        while (true) {
            date = PlanPreview.day()
            if (!prefs.getBoolean("guide1", false) && (uid != null || KnowraOnboardingPrefs.hasCompleted(context))) guide = true
            delay(15000)
        }
    }
    DisposableEffect(owner, date) {
        fun readLocal() {
            local = if (prefs.getString("date:$owner", "") == date) prefs.getLong("used:$owner", 0) else 0
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> readLocal() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        readLocal()
        val registrations = mutableListOf<ListenerRegistration>()
        if (uid != null) runCatching {
            val db = PlanPreview.db(context)
            registrations += db.collection("planConfig").document("preview").addSnapshotListener { doc, _ ->
                val sync = doc?.getBoolean("sync") == true
                prefs.edit().putBoolean("sync:$uid", sync).apply()
                budget = PreviewBudget(doc?.getLong("dailyRequests") ?: 0, doc?.getLong("freeUsers") ?: 0,
                    doc?.getLong("plusUsers") ?: 0, doc?.getLong("proUsers") ?: 0)
            }
            registrations += db.collection("planAccounts").document(uid).addSnapshotListener { doc, _ ->
                plan = doc?.getString("plan")?.takeIf { it == "plus" || it == "pro" } ?: "free"
                credits = (doc?.getLong("credits") ?: 0L).coerceAtLeast(0)
            }
            registrations += db.collection("previewUsage").document(uid).collection("days").document(date)
                .addSnapshotListener { doc, _ -> cloud = doc?.getLong("used") }
        }
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            registrations.forEach { it.remove() }
        }
    }
    val used = maxOf(local, cloud ?: 0L)
    val percent = budget.percent(used, plan)
    val caption = if (ar) "استهلكت $percent% من حصة اليوم، عرض الباقات" else "$percent% used today, view plans"
    IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = caption }) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { percent / 100f }, modifier = Modifier.size(39.dp),
                strokeWidth = 3.dp, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                color = if (percent >= 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Text("$percent%", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
    if (open) Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (ar) "الاشتراكات والرصيد" else "Plans & credits", Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { open = false }) { Icon(Icons.Rounded.Close, if (ar) "إغلاق" else "Close") }
                }
                Text(if (ar) "استهلاك اليوم  $percent%" else "Today  $percent%", style = MaterialTheme.typography.titleLarge)
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text(if (ar) "تجريبي • لا حظر ولا دفع. يتجدد عند منتصف الليل بتوقيت المحيط الهادئ."
                    else "Preview • No blocking or payments. Resets at midnight Pacific time.")
                if (!budget.configured) Text(if (ar) "الحصص المعروضة تقديرية." else "Allowances are illustrative.")
                if (cloud == null) Text(if (ar) "العدّاد محلي على هذا الجهاز." else "Usage shown for this device.")
                listOf("free", "plus", "pro").forEach { tier ->
                    val active = tier == plan
                    val label = when (tier) { "plus" -> "Plus"; "pro" -> "Pro"; else -> if (ar) "المجانية" else "Free" }
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor =
                        if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(if (ar) "${budget.limit(tier)} طلب يوميًا" else "${budget.limit(tier)} daily requests")
                            }
                            Text(if (active) (if (ar) "باقتك" else "Current") else (if (ar) "معاينة" else "Preview"))
                        }
                    }
                }
                Text(if (ar) "رصيد إضافي  $credits كريدت" else "Extra balance  $credits credits", style = MaterialTheme.typography.titleMedium)
                Text(if (ar) "لا يُخصم من الرصيد في التجربة. استخدام مفتاحك الشخصي منفصل عن حصة KNOWRA."
                    else "Credits are not spent in preview. Personal key usage is separate.")
                OutlinedButton(onClick = { open = false; guide = true }) { Text(if (ar) "جولة سريعة" else "Quick tour") }
            }
        }
    }
    if (guide) QuickTour(ar) {
        prefs.edit().putBoolean("guide1", true).apply()
        guide = false
    }
}

@Composable
private fun QuickTour(ar: Boolean, close: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val pages = if (ar) listOf(
        "ابدأ من موادي" to "اضغط إضافة لإنشاء مادة أو استيراد ملف. افتح الملف من بطاقته.",
        "اقرأ واكتب" to "فعّل القلم للكتابة. اضغط القلم المحدد مجددًا لضبطه، واستخدم إصبعين للتنقل أثناء الكتابة.",
        "افهم وراجع" to "افتح المعلّم لشرح الصفحة، أو انتقل إلى الاختبارات داخل المادة. لحل مسألة مصوّرة اختر حل المسائل.",
        "تابع حصتك" to "الدائرة أعلى موادي تعرض نسبة استهلاك اليوم. اضغطها لعرض الباقات والرصيد وإعادة الجولة."
    ) else listOf(
        "Start in My Materials" to "Tap Add to create a subject or import a file. Tap a document card to open it.",
        "Read and write" to "Enable the pen to write. Tap the active pen again for settings. Use two fingers to move while drawing.",
        "Learn and review" to "Ask the tutor about a page, open exams in your subject, or use Solver for a photo problem.",
        "Track your usage" to "Tap the percentage ring above your materials to compare plans, check credits or replay this tour."
    )
    AlertDialog(onDismissRequest = close, title = { Text(pages[step].first) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LinearProgressIndicator(progress = { (step + 1) / 4f }, modifier = Modifier.fillMaxWidth())
            Text(pages[step].second)
        }
    }, confirmButton = {
        Button(onClick = { if (step == pages.lastIndex) close() else step++ }) {
            Text(if (step == pages.lastIndex) (if (ar) "ابدأ" else "Start") else (if (ar) "التالي" else "Next"))
        }
    }, dismissButton = { TextButton(onClick = close) { Text(if (ar) "تخطي" else "Skip") } })
}
