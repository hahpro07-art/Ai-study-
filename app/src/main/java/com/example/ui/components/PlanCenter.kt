package com.example.ui.components

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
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
import com.example.data.ai.MeteredStudy
import com.example.data.ai.ProUsage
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
    var expiry by remember(owner) { mutableLongStateOf(0L) }
    var usageRevision by remember(owner) { mutableIntStateOf(0) }
    var meter by remember(owner, expiry, plan) { mutableStateOf<ProUsage.Meter?>(null) }
    var open by rememberSaveable(owner) { mutableStateOf(false) }
    LaunchedEffect(owner) {
        while (true) {
            date = PlanPreview.day()
            if (uid != null || KnowraOnboardingPrefs.hasCompleted(context)) StudyTour.begin(context)
            delay(if (prefs.contains("tour_v2")) 15000 else 1000)
        }
    }
    val remote by MeteredStudy.view.collectAsState()
    val authoritative = MeteredStudy.enabled && plan == "pro"
    val snapshot = remote?.takeIf { authoritative && it.uid == uid }
    LaunchedEffect(authoritative, uid, open, snapshot?.nextSlot) {
        if (authoritative && uid != null) {
            if (!open && snapshot != null) delay((snapshot.nextSlot - System.currentTimeMillis()).coerceAtLeast(1000))
            try {
                MeteredStudy.refresh(uid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                MeteredStudy.view.compareAndSet(snapshot, null)
            }
        }
    }
    LaunchedEffect(owner, expiry, plan, usageRevision, date) {
        if (MeteredStudy.enabled) return@LaunchedEffect
        while (plan == "pro" && expiry > 0) {
            meter = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ProUsage.read(context, owner, expiry, System.currentTimeMillis())
            }
            if (meter == null) break
            delay(60_000)
        }
    }
    DisposableEffect(owner, date) {
        fun readLocal() {
            local = if (prefs.getString("date:$owner", "") == date) prefs.getLong("used:$owner", 0) else 0
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "pro:$owner:used") usageRevision++
            readLocal()
        }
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
                expiry = doc?.getLong("expires") ?: 0L
                val valid = (doc?.getLong("expires") ?: Long.MAX_VALUE) > System.currentTimeMillis()
                plan = doc?.getString("plan")?.takeIf { valid && (it == "plus" || it == "pro") } ?: "free"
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
    val estimate = meter
    val percent = if (authoritative) snapshot?.monthly ?: 0 else estimate?.percent(estimate.total) ?: budget.percent(used, plan)
    val display = if (authoritative && snapshot == null) "—" else "$percent%"
    val caption = if (authoritative || estimate != null) {
        if (ar) "استخدام الشهر $display" else "Monthly usage $display"
    } else if (ar) "استخدام الذكاء الاصطناعي اليوم $percent%" else "AI usage today $percent%"
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.tourAnchor(StudyTour.USAGE, ar).semantics { contentDescription = caption }) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = { percent / 100f }, modifier = Modifier.size(39.dp),
                    strokeWidth = 3.dp, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    color = if (percent >= 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Text(display, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.widthIn(max = 260.dp).padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(caption, style = MaterialTheme.typography.labelLarge)
                if (snapshot != null) {
                    val format = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                    fun dateLabel(time: Long) = format.format(java.util.Date(time))
                    Text(if (ar) "حصة الست ساعات ${snapshot.sixHour}%" else "6-hour usage ${snapshot.sixHour}%")
                    Text(if (ar) "التجديد التالي ${dateLabel(snapshot.nextSlot)}" else "Next release ${dateLabel(snapshot.nextSlot)}")
                    Text(if (ar) "اليومي ⁦${snapshot.daily}%⁩ · الأسبوعي ⁦${snapshot.weekly}%⁩"
                         else "Daily ${snapshot.daily}% · Weekly ${snapshot.weekly}%")
                    Text(if (ar) "الإضافة اليومية ${dateLabel(snapshot.nextDay)}" else "Daily release ${dateLabel(snapshot.nextDay)}")
                    Text(if (ar) "الإضافة الأسبوعية ${dateLabel(snapshot.nextWeek)}" else "Weekly release ${dateLabel(snapshot.nextWeek)}")
                    Text(if (ar) "تجديد الشهر ${dateLabel(snapshot.renews)}" else "Monthly renewal ${dateLabel(snapshot.renews)}")
                } else if (authoritative) {
                    Text(if (ar) "النسبة غير متاحة حاليًا" else "Usage unavailable")
                } else if (estimate != null) {
                    val released = estimate.percent(estimate.unlocked)
                    Text(if (ar) "المستخدم من الحصة المتاحة حاليًا $released%" else "Used of allowance released so far $released%")
                    Text(if (ar) "تقدير على هذا الجهاز منذ بدء التتبع" else "Device estimate since tracking began")
                } else {
                    Text(if (ar) "تقدير يومي حسب عدد الطلبات" else "Daily estimate based on requests")
                    if (cloud == null) Text(if (ar) "الاستخدام على هذا الجهاز" else com.example.core.uiLabel("Device usage only"))
                }
            }
        }
    }
}
