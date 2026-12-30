package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.*

@Composable
internal fun SubscriptionScreen(ar: Boolean, uid: String?) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val store = remember(context, uid, lifecycle) { if (uid != null) PlaySubscriptions(context) else null }
    DisposableEffect(store, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) store?.refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); store?.close() }
    }
    val state = store?.updates?.collectAsState()?.value ?: PlayState()
    var yearly by rememberSaveable { mutableStateOf(false) }
    var ai by rememberSaveable { mutableStateOf(false) }
    var tier by rememberSaveable { mutableStateOf("plus") }
    val period = if (yearly) "yearly" else "monthly"
    val selected = state.offers[planId(tier, ai) to period]
    val gold = Color(0xFFFFD37C)
    val lilac = Color(0xFFC99AFF)
    val muted = Color(0xFFD1CCE3)
    val gradient = Brush.horizontalGradient(listOf(gold, lilac, Color(0xFF64DEEB)))
    val shape = RoundedCornerShape(20.dp)
    val ready = state.status == PlayStatus.READY && selected != null && context is Activity
    val cycle = if (yearly) (if (ar) "سنوياً" else com.example.core.uiLabel("yearly")) else (if (ar) "شهرياً" else com.example.core.uiLabel("monthly"))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        listOf(Color(0xFF272043), Color(0xFF100E22), Color(0xFF17152E)))), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Canvas(Modifier.size(60.dp)) {
                val w = size.width
                val h = size.height
                val points = listOf(.04f to .39f, .25f to .15f, .75f to .15f, .96f to .39f,
                    .5f to .94f, .04f to .39f, .96f to .39f, .75f to .39f, .5f to .94f,
                    .25f to .39f, .5f to .15f, .75f to .39f)
                points.zipWithNext { a, b ->
                    drawLine(gradient, androidx.compose.ui.geometry.Offset(a.first*w,a.second*h),
                        androidx.compose.ui.geometry.Offset(b.first*w,b.second*h), 2.dp.toPx())
                }
            }
            Text(if (ar) "اختر خطتك في Knowra" else com.example.core.uiLabel("Choose your Knowra plan"),
                color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().background(Color.White.copy(.08f), shape).padding(4.dp)) {
                listOf(false, true).forEach { annual ->
                    val title = if (annual) (if (ar) "سنوي" else com.example.core.uiLabel("Yearly")) else (if (ar) "شهري" else com.example.core.uiLabel("Monthly"))
                    Box(Modifier.weight(1f).clip(shape).background(if (annual == yearly) Color(0xFF524763) else Color.Transparent)
                        .selectable(annual == yearly, role = Role.RadioButton) { yearly = annual }.padding(13.dp),
                        contentAlignment = Alignment.Center) { Text(title, color = Color.White) }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (ar) "تضمين الذكاء الاصطناعي" else com.example.core.uiLabel("Include AI"), Modifier.weight(1f), color = Color.White)
                Switch(ai, { ai = it })
            }
            for (name in listOf("plus", "pro")) {
                val offer = state.offers[planId(name, ai) to period]
                val chosen = tier == name
                Column(Modifier.fillMaxWidth().clip(shape)
                    .background(if (chosen) Color(0xFF352944) else Color(0xFF252138))
                    .then(if (chosen) Modifier.border(2.dp, gradient, shape) else Modifier.border(1.dp, Color.White.copy(.16f), shape))
                    .selectable(chosen, role = Role.RadioButton) { tier = name }.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text((if (chosen) "✓  " else "") + "Knowra " + name.replaceFirstChar { it.uppercase() },
                        color = if (chosen) gold else Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(offer?.let { "${it.price} / $cycle" } ?: if (ar) "السعر غير متاح" else com.example.core.uiLabel("Price unavailable"),
                        color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text(if (ai) {
                        val factor = if (name == "plus") 3 else 6
                        if (ar) "وزن حصّة الذكاء الاصطناعي ×$factor" else "${com.example.core.uiLabel("AI allowance weight")} ×$factor"
                    } else if (ar) "اشتراك التطبيق فقط" else com.example.core.uiLabel("App only"), color = muted)
                }
            }
            val message = when {
                uid == null -> if (ar) "سجّل الدخول لعرض الأسعار والاشتراك" else com.example.core.uiLabel("Sign in to see prices and subscribe")
                state.status == PlayStatus.ACTIVE -> (if (ar) "اشتراك نشط  " else "${com.example.core.uiLabel("Active")}  ") +
                    state.active.orEmpty().removePrefix("knowra_").replace('_',' ').uppercase()
                state.status == PlayStatus.PENDING -> if (ar) "بانتظار إتمام الدفع" else com.example.core.uiLabel("Payment pending")
                state.status == PlayStatus.FAILED -> if (ar) "تعذّر التأكيد. جرّب استعادة المشتريات بنفس الحساب." else "${com.example.core.uiLabel("Could not confirm. Restore with the same account")}."
                state.status == PlayStatus.UNAVAILABLE -> if (ar) "خدمة الاشتراك غير متاحة حالياً" else com.example.core.uiLabel("Subscriptions are unavailable")
                state.status != PlayStatus.READY -> if (ar) "جارٍ التحقق…" else "${com.example.core.uiLabel("Checking")}…"
                else -> if (ar) "يتجدد الاشتراك $cycle حتى تلغيه من Google Play." else "${com.example.core.uiLabel("Renews")} $cycle ${com.example.core.uiLabel("until canceled in Google Play")}."
            }
            Text(message, color = muted)
            if (state.status != PlayStatus.ACTIVE) {
                Box(Modifier.fillMaxWidth().clip(shape).background(if (ready) gradient else Brush.horizontalGradient(listOf(muted, muted)))
                    .clickable(enabled = ready, role = Role.Button) { store?.buy(context as Activity, selected!!) }
                    .padding(15.dp), contentAlignment = Alignment.Center) {
                    Text(if (ar) "الاشتراك عبر Google Play" else com.example.core.uiLabel("Subscribe with Google Play"),
                        color = Color(0xFF17152E), fontWeight = FontWeight.Bold)
                }
            }
            if (store != null) TextButton(onClick = { store.refresh() }) {
                Text(if (ar) "استعادة المشتريات" else com.example.core.uiLabel("Restore purchases"), color = lilac)
            }
            TextButton(onClick = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions"))
                try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                }
            }) { Text(if (ar) "إدارة الاشتراك أو إلغاؤه" else com.example.core.uiLabel("Manage or cancel subscription"), color = muted) }
        }
    }
}
