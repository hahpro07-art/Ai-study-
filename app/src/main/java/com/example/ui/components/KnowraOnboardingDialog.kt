package com.example.ui.components

import com.example.ui.components.KnowraDialog as Dialog
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage

object KnowraOnboardingPrefs {
    private const val PREFS_NAME = "knowra_onboarding_prefs"
    private const val KEY_COMPLETED = "onboarding_completed_v1"

    fun hasCompleted(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COMPLETED, false)
    }

    fun markCompleted(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COMPLETED, true)
            .apply()
    }
}

/**
 * First-run bilingual welcome dialog allowing students to either sign in with Google
 * for cloud sync & backup, or continue immediately in full offline local mode.
 */
@Composable
fun KnowraOnboardingDialog(
    language: AppLanguage,
    onSignInWithGoogle: () -> Unit,
    onContinueOffline: () -> Unit
) {
    val isAr = language == AppLanguage.AR

    Dialog(
        onDismissRequest = onContinueOffline,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .testTag("onboarding_welcome_dialog"),
            shape = com.example.ui.components.KnowraDialogShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = if (isAr) "أيقونة نُورَا" else com.example.core.uiLabel("Knowra icon"),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(12.dp)
                                .size(28.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isAr) "مرحبًا بك في Knowra" else com.example.core.uiLabel("Welcome to Knowra"),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isAr) {
                                "رفيقك الدراسي الذكي للملفات والملاحظات والاختبارات"
                            } else {
                                com.example.core.uiLabel("Your academic workspace for PDFs, notes, and exams")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OnboardingBenefitRow(
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            title = if (isAr) "مكتبة مستقلة ومواد منظمة" else com.example.core.uiLabel("Organized Subjects & Standalone PDFs"),
                            subtitle = if (isAr) {
                                "اقرأ PDF و Word و PowerPoint و Excel مع أدوات القلم والتحديد."
                            } else {
                                "${com.example.core.uiLabel("Read PDF, Word, PowerPoint, and Excel with ink annotation tools")}."
                            }
                        )
                        OnboardingBenefitRow(
                            icon = Icons.Rounded.CloudDone,
                            title = if (isAr) "مزامنة سحابية اختيارية" else com.example.core.uiLabel("Optional Google Cloud Sync"),
                            subtitle = if (isAr) {
                                "سجّل الدخول بحساب Google لحفظ التقدم والنسخ الاحتياطي عبر الأجهزة."
                            } else {
                                "${com.example.core.uiLabel("Sign in with Google to sync progress and backups across devices")}."
                            }
                        )
                        OnboardingBenefitRow(
                            icon = Icons.Rounded.OfflinePin,
                            title = if (isAr) "يعمل فورًا بدون إنترنت" else com.example.core.uiLabel("Works Immediately Offline"),
                            subtitle = if (isAr) {
                                "تبقى ملفاتك وملاحظاتك محفوظة محليًا على جهازك بأمان."
                            } else {
                                "${com.example.core.uiLabel("Your files and notes stay stored safely on your device")}."
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onSignInWithGoogle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("onboarding_google_signin_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "تسجيل الدخول بحساب Google" else com.example.core.uiLabel("Sign in with Google"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = onContinueOffline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("onboarding_continue_offline_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OfflinePin,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "المتابعة بدون حساب (وضع محلي)" else com.example.core.uiLabel("Continue Offline"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingBenefitRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
