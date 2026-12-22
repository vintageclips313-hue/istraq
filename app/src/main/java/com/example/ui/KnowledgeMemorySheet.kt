package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.ui.components.IstraqCard
import com.example.ui.components.IstraqEmptyState
import com.example.ui.components.IstraqPrimaryButton
import com.example.ui.components.IstraqSecondaryButton
import com.example.ui.components.IstraqSectionHeader
import com.example.ui.components.IstraqStatusPill
import com.example.ui.components.IstraqTone
import com.example.ui.components.themeAwareTopicAccent
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqTheme

@Composable
fun KnowledgeMemorySheetContent(
    learnedTopics: List<LearnedTopic>,
    learnedExamples: List<LearnedExample>,
    importedFileName: String,
    manualTopic: String,
    sessionContextUseCase: ManageSessionContextUseCase,
    onImportGuideClick: () -> Unit,
    onClearGuideClick: () -> Unit,
    onSelectMode: (String) -> Unit,
    onExportMemoryClick: () -> Unit,
    onImportMemoryClick: () -> Unit,
    onEditExample: (LearnedExample) -> Unit,
    onDeleteExample: (String) -> Unit,
    onClearExamples: () -> Unit,
) {
    val c = IstraqTheme.colors
    val fileTopics = remember(learnedTopics) { learnedTopics.filter { it.fromFile } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IstraqSectionHeader(
            title = "ذاكرة التعلّم والتخصيص",
            subtitle = if (importedFileName.isNotBlank()) {
                "الحزمة النشطة: ${importedFileName.substringBeforeLast('.')} (${fileTopics.size} نوع)"
            } else {
                "الوضع العام — يمكنك استيراد حزمة أسئلة مخصّصة"
            },
            icon = Icons.Outlined.AutoStories,
            trailing = if (importedFileName.isNotBlank() || learnedTopics.isNotEmpty()) {
                {
                    TextButton(onClick = onClearGuideClick) {
                        Text(
                            text = "مسح الدليل",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = c.error,
                        )
                    }
                }
            } else {
                null
            },
        )

        IstraqPrimaryButton(
            text = "استيراد حزمة تخصيص (.json / .txt)",
            icon = Icons.Outlined.UploadFile,
            height = 50.dp,
            onClick = onImportGuideClick,
        )

        if (learnedTopics.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    MemoryChip(
                        label = "تلقائي",
                        selected = manualTopic == PreferencesSnapshot.MODE_AUTO,
                        onClick = { onSelectMode(PreferencesSnapshot.MODE_AUTO) },
                    )
                }
                items(learnedTopics.map { it.name }.distinct()) { topicName ->
                    MemoryChip(
                        label = topicName,
                        selected = manualTopic == topicName,
                        onClick = { onSelectMode(topicName) },
                    )
                }
            }
        }

        if (fileTopics.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fileTopics.take(12).forEach { topic ->
                    val style = sessionContextUseCase.styleFor(topic.name)
                    IstraqCard(contentPadding = 12.dp, containerColor = c.surfaceSoft) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = topic.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = themeAwareTopicAccent(style.accentHex, c.isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (topic.answerFormat.isNotBlank()) {
                                IstraqStatusPill(label = topic.answerFormat, tone = IstraqTone.GOLD)
                            }
                        }
                        val detail = topic.description.ifBlank { topic.patterns.take(2).joinToString(" • ") }
                        if (detail.isNotBlank()) {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = c.hairline)

        IstraqSectionHeader(
            title = "الأمثلة المتعلّمة (${learnedExamples.size})",
            trailing = if (learnedExamples.isNotEmpty()) {
                {
                    TextButton(
                        onClick = onClearExamples,
                        modifier = Modifier.testTag("clear_memory_button"),
                    ) {
                        Text(
                            text = "مسح الذاكرة",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = c.error,
                        )
                    }
                }
            } else {
                null
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IstraqSecondaryButton(
                text = "تصدير الذاكرة",
                icon = Icons.Outlined.Download,
                onClick = onExportMemoryClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("export_memory_button"),
            )
            IstraqSecondaryButton(
                text = "استيراد الذاكرة",
                icon = Icons.Outlined.Upload,
                tone = IstraqTone.NEUTRAL,
                onClick = onImportMemoryClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("import_memory_button"),
            )
        }

        if (learnedExamples.isEmpty()) {
            IstraqEmptyState(
                icon = Icons.Outlined.AutoStories,
                title = "الذاكرة فارغة حالياً",
                subtitle = "اضغط «صح» أو «خطأ» على بطاقة الإجابة العائمة ليحفظ التطبيق أسلوب الإجابات الصحيحة تلقائياً.",
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                learnedExamples.forEachIndexed { idx, ex ->
                    val style = sessionContextUseCase.styleFor(ex.topic)
                    IstraqCard(
                        contentPadding = 12.dp,
                        borderColor = if (ex.isCorrection) c.goldBorder else c.successBorder,
                        modifier = Modifier.testTag("learned_example_$idx"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = ex.topic,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                        color = themeAwareTopicAccent(style.accentHex, c.isDark),
                                    )
                                    IstraqStatusPill(
                                        label = if (ex.isCorrection) "تصحيح" else "مؤكد",
                                        tone = if (ex.isCorrection) IstraqTone.GOLD else IstraqTone.SUCCESS,
                                    )
                                }
                                Text(
                                    text = ex.heard,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "الصحيح: ${ex.answer}",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                    color = c.success,
                                )
                                val rejectedList = ex.allRejected
                                if (rejectedList.isNotEmpty()) {
                                    Text(
                                        text = "المرفوض: ${rejectedList.joinToString("، ")}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            textDecoration = TextDecoration.LineThrough,
                                        ),
                                        color = c.error,
                                    )
                                }
                            }

                            Column {
                                IconButton(
                                    onClick = { onEditExample(ex) },
                                    modifier = Modifier.testTag("edit_example_$idx"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "تعديل",
                                        tint = c.gold,
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteExample(ex.id) },
                                    modifier = Modifier.testTag("delete_example_$idx"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "حذف",
                                        tint = c.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = IstraqTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(IstraqRadius.control),
        color = if (selected) c.goldSoft else c.surfaceSoft,
        border = BorderStroke(1.dp, if (selected) c.gold else c.hairline),
        modifier = Modifier.height(48.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) c.gold else c.textPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun EditLearnedExampleDialog(
    example: LearnedExample,
    onDismiss: () -> Unit,
    onSave: (LearnedExample) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        EditLearnedExampleDialogContent(
            example = example,
            onDismiss = onDismiss,
            onSave = onSave,
            modifier = Modifier.imePadding(),
        )
    }
}

@Composable
fun EditLearnedExampleDialogContent(
    example: LearnedExample,
    onDismiss: () -> Unit,
    onSave: (LearnedExample) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = IstraqTheme.colors
    var topicText by remember(example) { mutableStateOf(example.topic) }
    var heardText by remember(example) { mutableStateOf(example.heard) }
    var answerText by remember(example) { mutableStateOf(example.answer) }

    Surface(
        shape = RoundedCornerShape(IstraqRadius.card),
        color = c.surface,
        border = BorderStroke(1.dp, c.hairlineStrong),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "تعديل مثال متعلّم",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary,
            )
            OutlinedTextField(
                value = topicText,
                onValueChange = { topicText = it },
                label = { Text("التصنيف") },
                singleLine = true,
                shape = RoundedCornerShape(IstraqRadius.control),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.gold,
                    unfocusedBorderColor = c.hairlineStrong,
                    focusedLabelColor = c.gold,
                    cursorColor = c.gold,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_example_topic_input"),
            )
            OutlinedTextField(
                value = heardText,
                onValueChange = { heardText = it },
                label = { Text("نص السؤال") },
                maxLines = 3,
                shape = RoundedCornerShape(IstraqRadius.control),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.gold,
                    unfocusedBorderColor = c.hairlineStrong,
                    focusedLabelColor = c.gold,
                    cursorColor = c.gold,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_example_heard_input"),
            )
            OutlinedTextField(
                value = answerText,
                onValueChange = { answerText = it },
                label = { Text("الإجابة الصحيحة") },
                singleLine = true,
                shape = RoundedCornerShape(IstraqRadius.control),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.gold,
                    unfocusedBorderColor = c.hairlineStrong,
                    focusedLabelColor = c.gold,
                    cursorColor = c.gold,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_example_answer_input"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("edit_example_cancel_button"),
                ) {
                    Text("إلغاء", color = c.textSecondary)
                }
                IstraqPrimaryButton(
                    text = "حفظ",
                    height = 48.dp,
                    fillWidth = false,
                    enabled = answerText.isNotBlank(),
                    onClick = {
                        if (answerText.isNotBlank()) {
                            onSave(
                                example.copy(
                                    topic = topicText.trim().ifEmpty { example.topic },
                                    heard = heardText.trim().ifEmpty { example.heard },
                                    answer = answerText.trim(),
                                )
                            )
                        }
                    },
                    modifier = Modifier.testTag("edit_example_save_button"),
                )
            }
        }
    }
}
