package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.PreferencesSnapshot
import com.example.ui.MainUiState
import com.example.ui.components.IstraqCard
import com.example.ui.components.IstraqSecondaryButton
import com.example.ui.components.IstraqSectionHeader
import com.example.ui.components.IstraqStatusPill
import com.example.ui.components.IstraqToggleRow
import com.example.ui.components.IstraqTone
import com.example.ui.components.SettingsChoiceChip
import com.example.ui.theme.IstraqTheme

@Composable
internal fun LanguageFilesSettingsTab(
    uiState: MainUiState,
    importedTopicsCount: Int,
    removeHamzaInput: Boolean,
    riddlesModeInput: Boolean,
    multiAnswerModeInput: Boolean,
    manualTopicInput: String,
    onRemoveHamzaChange: (Boolean) -> Unit,
    onRiddlesModeChange: (Boolean) -> Unit,
    onMultiAnswerModeChange: (Boolean) -> Unit,
    onManualTopicChange: (String) -> Unit,
    onImportGuideClick: () -> Unit,
    onClearGuideClick: () -> Unit,
) {
    val c = IstraqTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        IstraqSectionHeader(
            title = "تنسيق اللغة والأوضاع",
            icon = Icons.Outlined.TextFields,
        )

        IstraqToggleRow(
            title = if (removeHamzaInput) "بدون همزات (أ إ آ ٱ ← ا)" else "مع همزات",
            subtitle = "توحيد شكل الألف في الإجابات والنسخ التلقائي",
            checked = removeHamzaInput,
            testTag = "settings_hamza_switch",
            icon = Icons.Outlined.TextFields,
            onCheckedChange = onRemoveHamzaChange,
        )

        IstraqToggleRow(
            title = "وضع الألغاز",
            subtitle = if (riddlesModeInput) "مفعّل — يرسل تعليمات نوع اللغز المطابق فقط (مثل بحر حرب)" else "معطّل افتراضياً للاستخدام العام",
            checked = riddlesModeInput,
            testTag = "settings_riddles_mode_switch",
            icon = Icons.Outlined.Extension,
            onCheckedChange = onRiddlesModeChange,
        )

        IstraqToggleRow(
            title = "أجوبة متعددة",
            subtitle = if (multiAnswerModeInput) "مفعّل — يعرض كل الإجابات المحتملة لتختار منها" else "يعرض الإجابة الأرجح مباشرة",
            checked = multiAnswerModeInput,
            testTag = "settings_multi_answer_switch",
            icon = Icons.Outlined.TextFields,
            onCheckedChange = onMultiAnswerModeChange,
        )

        // JSON Guide Pack
        IstraqSectionHeader(
            title = "إدارة الأدلة (JSON)",
            icon = Icons.Outlined.UploadFile,
        )

        IstraqCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (uiState.importedFileName.isNotBlank()) {
                        "${uiState.activeGuideLabel} ($importedTopicsCount نوع)"
                    } else {
                        "الوضع العام"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = c.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IstraqStatusPill(
                    label = if (uiState.importedFileName.isNotBlank()) "مخصّص" else "افتراضي",
                    tone = if (uiState.importedFileName.isNotBlank()) IstraqTone.GOLD else IstraqTone.NEUTRAL,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IstraqSecondaryButton(
                    text = "استيراد دليل JSON",
                    icon = Icons.Outlined.UploadFile,
                    onClick = onImportGuideClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_import_guide_button"),
                )
                if (uiState.importedFileName.isNotBlank() || uiState.learnedTopics.isNotEmpty()) {
                    IstraqSecondaryButton(
                        text = "مسح",
                        icon = Icons.Outlined.DeleteOutline,
                        tone = IstraqTone.ERROR,
                        onClick = onClearGuideClick,
                        modifier = Modifier.testTag("settings_clear_guide_button"),
                    )
                }
            }
        }

        val selectableTopics = remember(uiState.learnedTopics) {
            uiState.learnedTopics.map { it.name }.distinct()
        }
        if (selectableTopics.isNotEmpty()) {
            IstraqSectionHeader(title = "تثبيت التصنيف النشط")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    SettingsChoiceChip(
                        label = "تلقائي",
                        selected = manualTopicInput == PreferencesSnapshot.MODE_AUTO,
                        onClick = { onManualTopicChange(PreferencesSnapshot.MODE_AUTO) },
                    )
                }
                items(selectableTopics) { topicName ->
                    SettingsChoiceChip(
                        label = topicName,
                        selected = manualTopicInput == topicName,
                        onClick = { onManualTopicChange(topicName) },
                    )
                }
            }
        }
    }
}
