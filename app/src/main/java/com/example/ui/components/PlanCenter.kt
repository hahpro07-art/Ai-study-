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
    var verified by remember(owner) { mutableStateOf(false) }
    LaunchedEffect(owner) {
        while (true) {
            date = PlanPreview.day()
            if (uid != null || KnowraOnboardingPrefs.hasCompleted(context)) StudyTour.begin(context)
            delay(if (prefs.contains("tour_v2")) 15000 else 1000)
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
                verified = doc?.getBoolean("quotaVerified") == true
                val sync = doc?.getBoolean("sync") == true
                prefs.edit().putBoolean("sync:$uid", sync).apply()
                budget = PreviewBudget(doc?.getLong("dailyRequests") ?: 0, doc?.getLong("freeUsers") ?: 0,
                    doc?.getLong("plusUsers") ?: 0, doc?.getLong("proUsers") ?: 0)
            }
            registrations += db.collection("planAccounts").document(uid).addSnapshotListener { doc, _ ->
                val valid = (doc?.getLong("expires") ?: Long.MAX_VALUE) > System.currentTimeMillis()
                plan = doc?.getString("plan")?.takeIf { valid && (it == "plus" || it == "pro") } ?: "free"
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
    val remaining = (budget.limit(plan) - used).coerceAtLeast(0)
    val caption = if (ar) "حصة الذكاء الاصطناعي، المتبقي $remaining" else "${com.example.core.uiLabel("AI allowance")}, $remaining ${com.example.core.uiLabel("left")}"
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.tourAnchor(StudyTour.USAGE, ar).semantics { contentDescription = caption }) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = { percent / 100f }, modifier = Modifier.size(39.dp),
                    strokeWidth = 3.dp, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    color = if (percent >= 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Text("$percent%", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.widthIn(max = 260.dp).padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(if (ar) "رصيد الذكاء الاصطناعي" else com.example.core.uiLabel("AI balance"), style = MaterialTheme.typography.labelLarge)
                Text(if (ar) "متبقي $remaining من ${budget.limit(plan)} طلب اليوم"
                     else "$remaining ${com.example.core.uiLabel("of")} ${budget.limit(plan)} ${com.example.core.uiLabel("requests left today")}", fontWeight = FontWeight.Bold)
                if (credits > 0) Text(if (ar) "رصيد إضافي $credits" else "$credits ${com.example.core.uiLabel("extra credits")}")
                if (!verified || !budget.configured) Text(if (ar) "الحصة تقديرية" else com.example.core.uiLabel("Estimated allowance"))
                if (cloud == null) Text(if (ar) "الاستخدام على هذا الجهاز" else com.example.core.uiLabel("Device usage only"))
            }
        }
    }
}
