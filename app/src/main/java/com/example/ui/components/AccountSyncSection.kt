package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.SessionState
import com.example.domain.sync.SyncPreferences
import com.example.domain.sync.SyncUiState
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqTheme
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun AccountSyncAndDiagnosticsSection(
    learnedExamplesCount: Int,
    lastCrashLog: String,
    accountBackendLabel: String,
    accountSessionState: SessionState,
    isGoogleSignInAvailable: Boolean,
    isAccountBusy: Boolean,
    accountActionMessage: String?,
    requiresReauthForDelete: Boolean,
    syncPreferences: SyncPreferences,
    syncUiState: SyncUiState,
    onOpenKnowledgeMemory: () -> Unit,
    onCopyCrashLog: (String) -> Unit,
    onClearCrashLog: () -> Unit,
    onUpdateSyncPreferences: (SyncPreferences) -> Unit,
    onSyncNow: () -> Unit,
    onRestoreFromCloud: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSignOutAccount: () -> Unit,
    onDeleteAccountAndAllData: () -> Unit,
    onReauthAndDeleteAccount: () -> Unit,
    onDeleteAllLocalData: () -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    val c = IstraqTheme.colors
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Memory Shortcut
        IstraqCard(
            onClick = onOpenKnowledgeMemory,
            modifier = Modifier.testTag("settings_open_memory_button"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IstraqIconBadge(
                        icon = Icons.Outlined.AutoStories,
                        tone = IstraqTone.GOLD,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "ذاكرة التعلّم والتخصيص",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = c.textPrimary,
                        )
                        Text(
                            text = "$learnedExamplesCount مثال محفوظ، تصدير واستيراد وتعديل التصحيحات",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                }
                IstraqStatusPill(label = "$learnedExamplesCount", tone = IstraqTone.GOLD)
            }
        }

        // 2. Account, Optional Google Sign-In & Cloud Sync
        IstraqSectionHeader(
            title = "الحساب والمزامنة السحابية",
            subtitle = "تسجيل الدخول اختياري بالكامل، جميع الميزات المحلية تعمل بدونه.",
            icon = Icons.Outlined.Security,
        )

        IstraqCard(
            borderColor = if (accountSessionState is SessionState.Active) c.goldBorder else c.hairline,
            modifier = Modifier.testTag("account_privacy_card"),
        ) {
            val activeSession = accountSessionState as? SessionState.Active
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IstraqIconBadge(
                        icon = if (activeSession != null) Icons.Outlined.CloudDone else Icons.Outlined.AccountCircle,
                        tone = if (activeSession != null) IstraqTone.SUCCESS else IstraqTone.NEUTRAL,
                        size = 40.dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = accountBackendLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = c.textPrimary,
                        )
                        val statusSubtitle = when (val s = accountSessionState) {
                            is SessionState.Active -> {
                                val masked = s.user.email.takeIf { it.isNotBlank() }
                                if (masked != null) "${s.user.displayName} ($masked)"
                                else s.user.displayName
                            }
                            is SessionState.Expired -> s.message
                            is SessionState.Revoked -> s.message
                            is SessionState.VerificationPending -> "بانتظار توثيق الحساب."
                            is SessionState.MfaRequired -> "يتطلب التحقق بخطوتين."
                            SessionState.SignedOut -> {
                                if (isGoogleSignInAvailable) "غير مسجّل الدخول (اختياري)."
                                else "الوضع المحلي فقط — جميع الميزات تعمل دون حساب."
                            }
                        }
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (activeSession != null) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (activeSession != null) c.gold else c.textSecondary,
                            modifier = Modifier.testTag("account_session_status_text"),
                        )
                    }
                }
                IstraqStatusPill(
                    label = if (activeSession != null) "متصل" else "محلي",
                    tone = if (activeSession != null) IstraqTone.SUCCESS else IstraqTone.NEUTRAL,
                    showDot = true,
                )
            }

            if (!accountActionMessage.isNullOrBlank()) {
                IstraqFeedbackBanner(
                    message = accountActionMessage,
                    tone = if (requiresReauthForDelete) IstraqTone.WARNING else IstraqTone.INFO,
                    modifier = Modifier.testTag("account_action_message_text"),
                )
            }

            // Local vs Cloud Visual Breakdown
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrivacyScopeColumn(
                    title = "محلي على جهازك فقط",
                    items = listOf("مفاتيح API المشفّرة", "نماذج الصوت المحلية (Vosk)", "سجل الأعطال المحلي"),
                    icon = Icons.Outlined.Lock,
                    tone = IstraqTone.SUCCESS,
                    modifier = Modifier.weight(1f),
                )
                PrivacyScopeColumn(
                    title = "سحابي اختياري",
                    items = listOf("الإعدادات العامة", "السجل والذاكرة", "الأنواع والأدلة ≤ 16KB"),
                    icon = Icons.Outlined.CloudSync,
                    tone = IstraqTone.INFO,
                    modifier = Modifier.weight(1f),
                )
            }

            if (activeSession != null) {
                HorizontalDivider(color = c.hairline)

                IstraqToggleRow(
                    title = "تفعيل المزامنة السحابية",
                    subtitle = if (syncUiState.message.isNotBlank()) syncUiState.message else "الحالة: ${syncUiState.phase.arabicLabel}",
                    checked = syncPreferences.syncEnabled,
                    testTag = "cloud_sync_master_toggle",
                    icon = Icons.Outlined.CloudSync,
                    onCheckedChange = { enabled ->
                        onUpdateSyncPreferences(syncPreferences.copy(syncEnabled = enabled))
                    },
                )

                if (syncPreferences.syncEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        IstraqToggleRow(
                            title = "مزامنة الإعدادات",
                            subtitle = "التفضيلات العامة فقط دون مفاتيح",
                            checked = syncPreferences.syncSettings,
                            testTag = "sync_settings_toggle",
                            onCheckedChange = { onUpdateSyncPreferences(syncPreferences.copy(syncSettings = it)) },
                        )
                        IstraqToggleRow(
                            title = "مزامنة سجل الأسئلة",
                            subtitle = "آخر الأسئلة مع دعم الحذف المتزامن",
                            checked = syncPreferences.syncHistory,
                            testTag = "sync_history_toggle",
                            onCheckedChange = { onUpdateSyncPreferences(syncPreferences.copy(syncHistory = it)) },
                        )
                        IstraqToggleRow(
                            title = "مزامنة الأمثلة والتصحيحات",
                            subtitle = "الذاكرة المتعلمة بين أجهزتك",
                            checked = syncPreferences.syncExamples,
                            testTag = "sync_examples_toggle",
                            onCheckedChange = { onUpdateSyncPreferences(syncPreferences.copy(syncExamples = it)) },
                        )
                        IstraqToggleRow(
                            title = "مزامنة أنواع الأسئلة",
                            subtitle = "التصنيفات المتعلمة والمحفوظة",
                            checked = syncPreferences.syncTopics,
                            testTag = "sync_topics_toggle",
                            onCheckedChange = { onUpdateSyncPreferences(syncPreferences.copy(syncTopics = it)) },
                        )
                        IstraqToggleRow(
                            title = "مزامنة حزم الأدلة",
                            subtitle = "تعليمات الدليل فقط (≤ 16KB)",
                            checked = syncPreferences.syncGuides,
                            testTag = "sync_guides_toggle",
                            onCheckedChange = { onUpdateSyncPreferences(syncPreferences.copy(syncGuides = it)) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IstraqSecondaryButton(
                        text = "مزامنة الآن",
                        icon = Icons.Outlined.CloudSync,
                        enabled = !isAccountBusy && syncPreferences.syncEnabled,
                        loading = isAccountBusy,
                        onClick = onSyncNow,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sync_now_button"),
                    )
                    IstraqSecondaryButton(
                        text = "استعادة",
                        icon = Icons.Outlined.CloudDownload,
                        tone = IstraqTone.NEUTRAL,
                        enabled = !isAccountBusy,
                        onClick = onRestoreFromCloud,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("restore_cloud_button"),
                    )
                }

                if (requiresReauthForDelete) {
                    IstraqPrimaryButton(
                        text = "إعادة المصادقة وإكمال حذف الحساب",
                        tone = IstraqTone.ERROR,
                        enabled = !isAccountBusy,
                        height = 50.dp,
                        onClick = onReauthAndDeleteAccount,
                        modifier = Modifier.testTag("reauth_delete_account_button"),
                    )
                }

                IstraqSecondaryButton(
                    text = "تسجيل الخروج",
                    icon = Icons.AutoMirrored.Outlined.Logout,
                    enabled = !isAccountBusy,
                    loading = isAccountBusy,
                    onClick = onSignOutAccount,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("google_sign_out_button"),
                )

                IstraqSecondaryButton(
                    text = "حذف الحساب والبيانات السحابية",
                    icon = Icons.Outlined.DeleteOutline,
                    tone = IstraqTone.ERROR,
                    enabled = !isAccountBusy,
                    onClick = { showDeleteAccountDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("delete_cloud_account_button"),
                )
            } else {
                IstraqPrimaryButton(
                    text = if (isGoogleSignInAvailable) "تسجيل الدخول بحساب Google (اختياري)" else "تسجيل الدخول غير متاح حالياً",
                    icon = Icons.Outlined.AccountCircle,
                    enabled = isGoogleSignInAvailable && !isAccountBusy,
                    loading = isAccountBusy,
                    height = 50.dp,
                    onClick = onSignInWithGoogle,
                    modifier = Modifier.testTag("google_sign_in_button"),
                )
            }

            IstraqTrustNote(
                text = "المفاتيح والجلسات مشفّرة محلياً عبر Android Keystore. يمكنك استخدام استراق بالكامل دون حساب.",
            )

            IstraqSecondaryButton(
                text = "حذف البيانات المحلية فقط",
                icon = Icons.Outlined.DeleteOutline,
                tone = IstraqTone.ERROR,
                enabled = !isAccountBusy,
                onClick = { showDeleteAllDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("delete_all_local_data_button"),
            )
        }

        // 3. Diagnostics & Crash Log
        IstraqSectionHeader(
            title = "سجل التشخيص والأعطال",
            icon = Icons.Outlined.BugReport,
        )

        IstraqCard(
            borderColor = if (lastCrashLog.isNotBlank()) c.errorBorder else c.successBorder,
            modifier = Modifier.testTag("crash_log_card"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = null,
                        tint = if (lastCrashLog.isNotBlank()) c.error else c.success,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (lastCrashLog.isNotBlank()) "سجل أخطاء متوفر" else "السجل نظيف",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.textPrimary,
                    )
                }
                IstraqStatusPill(
                    label = if (lastCrashLog.isNotBlank()) "للمراجعة" else "سليم",
                    tone = if (lastCrashLog.isNotBlank()) IstraqTone.ERROR else IstraqTone.SUCCESS,
                )
            }

            if (lastCrashLog.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(IstraqRadius.control),
                    color = c.background,
                    border = BorderStroke(1.dp, c.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = lastCrashLog.take(1500),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = c.textSecondary,
                        modifier = Modifier
                            .padding(12.dp)
                            .horizontalScroll(rememberScrollState()),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IstraqSecondaryButton(
                        text = "نسخ السجل",
                        icon = Icons.Outlined.ContentCopy,
                        onClick = { onCopyCrashLog(lastCrashLog) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("copy_crash_log_button"),
                    )
                    IstraqSecondaryButton(
                        text = "مسح",
                        icon = Icons.Outlined.DeleteOutline,
                        tone = IstraqTone.ERROR,
                        onClick = onClearCrashLog,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("clear_crash_log_button"),
                    )
                }
            } else {
                Text(
                    text = "لا توجد أعطال مسجّلة حتى الآن.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
            }
        }

        // 4. Replay Onboarding
        IstraqSecondaryButton(
            text = "إعادة عرض الدليل الإرشادي",
            icon = Icons.Outlined.Replay,
            tone = IstraqTone.NEUTRAL,
            onClick = onReplayOnboarding,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_replay_onboarding_button"),
        )
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            shape = RoundedCornerShape(IstraqRadius.card),
            title = {
                Text(
                    text = "تأكيد حذف الحساب",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            },
            text = {
                Text(
                    text = "سيتم حذف جميع بياناتك السحابية في Firestore أولاً، ثم حذف حساب Firebase Auth، ثم مسح البيانات المحلية. لن تُحذف بياناتك المحلية إذا تعذّر الحذف السحابي.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                IstraqPrimaryButton(
                    text = "حذف الحساب نهائياً",
                    tone = IstraqTone.ERROR,
                    height = 48.dp,
                    fillWidth = false,
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccountAndAllData()
                    },
                    modifier = Modifier.testTag("confirm_delete_cloud_account_button"),
                )
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) {
                    Text("إلغاء", color = c.textSecondary)
                }
            },
        )
    }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            containerColor = c.surface,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            shape = RoundedCornerShape(IstraqRadius.card),
            title = {
                Text(
                    text = "تأكيد حذف البيانات المحلية",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            },
            text = {
                Text(
                    text = "سيتم حذف المفاتيح المشفّرة، السجل، الذاكرة، وملفات التشخيص نهائياً من هذا الجهاز.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                IstraqPrimaryButton(
                    text = "حذف نهائياً",
                    tone = IstraqTone.ERROR,
                    height = 48.dp,
                    fillWidth = false,
                    onClick = {
                        showDeleteAllDialog = false
                        onDeleteAllLocalData()
                    },
                    modifier = Modifier.testTag("confirm_delete_all_data_button"),
                )
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllDialog = false }) {
                    Text("إلغاء", color = c.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun PrivacyScopeColumn(
    title: String,
    items: List<String>,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tone: IstraqTone,
    modifier: Modifier = Modifier,
) {
    val c = IstraqTheme.colors
    val accent = when (tone) {
        IstraqTone.SUCCESS -> c.success
        IstraqTone.INFO -> c.info
        else -> c.gold
    }
    val softBg = when (tone) {
        IstraqTone.SUCCESS -> c.successSoft
        IstraqTone.INFO -> c.infoSoft
        else -> c.goldSoft
    }
    val border = when (tone) {
        IstraqTone.SUCCESS -> c.successBorder
        IstraqTone.INFO -> c.infoBorder
        else -> c.goldBorder
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(softBg.copy(alpha = if (c.isDark) 0.55f else 0.7f))
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        items.forEach { item ->
            Text(
                text = "• $item",
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
