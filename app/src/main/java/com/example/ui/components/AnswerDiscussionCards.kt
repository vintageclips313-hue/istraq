package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.HistoryItem
import com.example.domain.model.VoiceQueryResult
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqSpacing
import com.example.ui.theme.IstraqTheme

@Composable
fun PermissionPromptRow(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = IstraqTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(IstraqRadius.control),
        color = c.warningSoft,
        border = BorderStroke(1.dp, c.warningBorder),
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(c.warning),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = c.warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(IstraqRadius.pill),
                color = c.warning.copy(alpha = if (c.isDark) 0.18f else 0.14f),
            ) {
                Text(
                    text = "تفعيل",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.warning,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
fun PendingImageNoteCard(
    imageBytes: ByteArray?,
    isRecordingVoice: Boolean,
    voiceMessage: String,
    onToggleVoice: ((String) -> Unit) -> Unit,
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val c = IstraqTheme.colors
    var noteText by remember(imageBytes) { mutableStateOf("") }
    val previewBitmap = remember(imageBytes) {
        imageBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    IstraqCard(
        elevated = true,
        borderColor = c.goldBorder,
        modifier = Modifier.testTag("pending_image_note_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap,
                        contentDescription = "معاينة الصورة المختارة",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    IstraqIconBadge(
                        icon = Icons.Outlined.ImageSearch,
                        tone = IstraqTone.GOLD,
                        size = 48.dp,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "صورة جاهزة للتحليل",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = c.textPrimary,
                    )
                    Text(
                        text = "أضف ملاحظة صوتية أو نصية اختيارياً، أو أرسل مباشرة",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        maxLines = 2,
                    )
                }
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_pending_image_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "إلغاء الصورة",
                    tint = c.textSecondary,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("ملاحظة اختيارية") },
                placeholder = { Text("مثال: جمع أو الحرف الثالث م") },
                maxLines = 2,
                singleLine = false,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend(noteText) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.gold,
                    unfocusedBorderColor = c.hairlineStrong,
                    focusedLabelColor = c.gold,
                    cursorColor = c.gold,
                ),
                shape = RoundedCornerShape(IstraqRadius.control),
                modifier = Modifier
                    .weight(1f)
                    .testTag("pending_image_note_input"),
            )
            Surface(
                onClick = {
                    onToggleVoice { spoken ->
                        noteText = listOf(noteText.trim(), spoken.trim())
                            .filter { it.isNotEmpty() }
                            .joinToString(" ")
                    }
                },
                shape = RoundedCornerShape(IstraqRadius.control),
                color = if (isRecordingVoice) c.error else c.goldSoft,
                border = BorderStroke(1.dp, if (isRecordingVoice) c.error else c.goldBorder),
                modifier = Modifier
                    .size(54.dp)
                    .testTag("pending_image_voice_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isRecordingVoice) Icons.Rounded.StopCircle else Icons.Outlined.Mic,
                        contentDescription = if (isRecordingVoice) "إيقاف الإملاء" else "إملاء صوتي",
                        tint = if (isRecordingVoice) Color.White else c.gold,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        if (voiceMessage.isNotBlank()) {
            IstraqFeedbackBanner(message = voiceMessage, tone = IstraqTone.ERROR)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IstraqPrimaryButton(
                text = "تحليل وإرسال",
                icon = Icons.AutoMirrored.Rounded.Send,
                onClick = { onSend(noteText) },
                height = 50.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("submit_pending_image_button"),
            )
            IstraqSecondaryButton(
                text = "إلغاء",
                tone = IstraqTone.NEUTRAL,
                onClick = onCancel,
                height = 50.dp,
                modifier = Modifier.testTag("dismiss_pending_image_button"),
            )
        }
    }
}

@Composable
fun StreamingImagePreviewCard(
    streamingAnswer: String,
    modifier: Modifier = Modifier,
) {
    val c = IstraqTheme.colors
    IstraqCard(
        elevated = true,
        borderColor = c.goldBorder,
        modifier = modifier.testTag("streaming_image_preview_card"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = c.gold,
            )
            Text(
                text = "جاري صياغة الإجابة...",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = c.gold,
            )
        }
        Text(
            text = streamingAnswer,
            style = MaterialTheme.typography.headlineSmall,
            color = c.textPrimary,
        )
    }
}

@Composable
fun InlineImageAnalysisCard(
    result: VoiceQueryResult,
    isUpdating: Boolean,
    streamingAnswer: String,
    extraImages: List<ByteArray>,
    isRecordingVoice: Boolean,
    voiceMessage: String,
    onCopy: () -> Unit,
    onDiscussSubmit: (String) -> Unit,
    onToggleDiscussionVoice: () -> Unit,
    onAttachExtraImage: () -> Unit,
    onRemoveExtraImage: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = IstraqTheme.colors
    var showDiscussBar by remember(result.answer, result.isError) { mutableStateOf(false) }
    var showTextInput by remember(result.answer, result.isError) { mutableStateOf(false) }
    var discussNote by remember(result.answer, result.isError) { mutableStateOf("") }

    IstraqCard(
        elevated = true,
        borderColor = if (result.isError) c.errorBorder else c.goldBorder,
        containerColor = if (result.isError) c.errorSoft else c.surfaceElevated,
        modifier = Modifier.testTag("image_analysis_result_card"),
    ) {
        // Header row: semantic pill + copy/dismiss actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IstraqStatusPill(
                    label = if (result.isError) "تنبيه التحليل" else result.topic,
                    tone = if (result.isError) IstraqTone.ERROR else IstraqTone.GOLD,
                    showDot = true,
                )
                if (!result.isError && result.elapsedMs > 0L) {
                    Text(
                        text = ElapsedTimeFormatter.formatSeconds(result.elapsedMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (result.isError) {
                    TextButton(
                        onClick = onCopy,
                        modifier = Modifier.testTag("inline_copy_error_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            tint = c.gold,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "نسخ الخطأ",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = c.gold,
                        )
                    }
                } else {
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy),
                            tint = c.gold,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "إغلاق",
                        tint = c.textSecondary,
                    )
                }
            }
        }

        // Answer or Error body
        Text(
            text = if (isUpdating && streamingAnswer.isNotBlank()) streamingAnswer else result.answer,
            style = if (result.isError) MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.headlineSmall,
            color = if (result.isError) c.error else c.textPrimary,
        )

        if (result.isError) {
            val diagParts = buildList {
                if (result.modelUsed.isNotBlank()) add(result.modelUsed)
                if (result.elapsedMs > 0L) add(ElapsedTimeFormatter.formatSeconds(result.elapsedMs, suffix = "s"))
            }
            if (diagParts.isNotEmpty()) {
                Text(
                    text = diagParts.joinToString(" • "),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.textSecondary,
                    modifier = Modifier.testTag("inline_error_meta"),
                )
            }
        }

        if (isUpdating) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = c.gold,
                )
                Text(
                    text = "جاري تحديث الإجابة...",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.gold,
                )
            }
        }

        if (result.heard.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = c.surfaceSoft.copy(alpha = if (c.isDark) 0.7f else 0.9f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (result.isError) "النص: ${result.heard}" else "المستخرج: ${result.heard}",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }

        if (!result.isError) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IstraqSecondaryButton(
                    text = if (showDiscussBar) "إخفاء المناقشة" else "ناقش صوتياً",
                    icon = if (showDiscussBar) Icons.Outlined.Forum else Icons.Rounded.Mic,
                    onClick = { showDiscussBar = !showDiscussBar },
                    enabled = !isUpdating,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inline_discuss_button"),
                )
                IstraqSecondaryButton(
                    text = "نسخ",
                    icon = Icons.Outlined.ContentCopy,
                    tone = IstraqTone.NEUTRAL,
                    onClick = onCopy,
                    enabled = !isUpdating,
                )
            }

            AnimatedVisibility(
                visible = showDiscussBar,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(IstraqRadius.control))
                        .background(c.surfaceSoft)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IstraqPrimaryButton(
                        text = if (isRecordingVoice) "إيقاف وإرسال الملاحظة الصوتية" else "تكلّم للمناقشة",
                        icon = if (isRecordingVoice) Icons.Rounded.StopCircle else Icons.Rounded.Mic,
                        tone = if (isRecordingVoice) IstraqTone.ERROR else IstraqTone.GOLD,
                        onClick = onToggleDiscussionVoice,
                        enabled = !isUpdating,
                        height = 48.dp,
                        modifier = Modifier.testTag("inline_discuss_voice_button"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IstraqSecondaryButton(
                            text = if (extraImages.isEmpty()) "إرفاق صورة" else "صورة (+${extraImages.size})",
                            icon = Icons.Outlined.AddPhotoAlternate,
                            tone = if (extraImages.isNotEmpty()) IstraqTone.GOLD else IstraqTone.NEUTRAL,
                            onClick = onAttachExtraImage,
                            enabled = !isUpdating && extraImages.size < 3,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("inline_discuss_attach_image_button"),
                        )
                        IstraqSecondaryButton(
                            text = if (showTextInput) "إخفاء الكتابة" else "كتابة",
                            icon = Icons.Outlined.Keyboard,
                            tone = if (showTextInput) IstraqTone.GOLD else IstraqTone.NEUTRAL,
                            onClick = { showTextInput = !showTextInput },
                            enabled = !isUpdating,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("inline_discuss_toggle_text_button"),
                        )
                    }

                    if (extraImages.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            extraImages.forEachIndexed { idx, imgBytes ->
                                val thumb = remember(imgBytes) {
                                    runCatching {
                                        val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                                        BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size, opts)?.asImageBitmap()
                                    }.getOrNull()
                                }
                                Box(modifier = Modifier.size(56.dp)) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb,
                                            contentDescription = "صورة مرفقة ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveExtraImage(idx) },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(48.dp),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = DarkBackground.copy(alpha = 0.8f),
                                            modifier = Modifier.size(22.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Close,
                                                    contentDescription = "إزالة الصورة",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IstraqSecondaryButton(
                                text = "إرسال الصور",
                                onClick = {
                                    onDiscussSubmit(discussNote.trim())
                                    discussNote = ""
                                },
                                enabled = !isUpdating,
                                modifier = Modifier.testTag("inline_discuss_send_images_button"),
                            )
                        }
                    }

                    if (voiceMessage.isNotBlank()) {
                        IstraqFeedbackBanner(message = voiceMessage, tone = IstraqTone.ERROR)
                    }

                    AnimatedVisibility(
                        visible = showTextInput,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = discussNote,
                                onValueChange = { discussNote = it },
                                placeholder = { Text("اكتب توضيحاً أو تعديلاً...") },
                                maxLines = 2,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        val clean = discussNote.trim()
                                        if ((clean.isNotEmpty() || extraImages.isNotEmpty()) && !isUpdating) {
                                            onDiscussSubmit(clean)
                                            discussNote = ""
                                            showDiscussBar = false
                                        }
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = c.gold,
                                    unfocusedBorderColor = c.hairlineStrong,
                                    cursorColor = c.gold,
                                ),
                                shape = RoundedCornerShape(IstraqRadius.control),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("inline_discuss_input"),
                            )
                            IstraqPrimaryButton(
                                text = "إرسال",
                                onClick = {
                                    val clean = discussNote.trim()
                                    if (clean.isNotEmpty() || extraImages.isNotEmpty()) {
                                        onDiscussSubmit(clean)
                                        discussNote = ""
                                        showDiscussBar = false
                                    }
                                },
                                enabled = (discussNote.isNotBlank() || extraImages.isNotEmpty()) && !isUpdating,
                                height = 52.dp,
                                modifier = Modifier
                                    .width(92.dp)
                                    .testTag("inline_discuss_send_button"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LargeHistorySection(
    history: List<HistoryItem>,
    sessionContextUseCase: ManageSessionContextUseCase,
    onClearHistory: () -> Unit,
    onCopyItem: (String) -> Unit,
) {
    val c = IstraqTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(IstraqSpacing.md),
    ) {
        IstraqSectionHeader(
            title = "آخر الإجابات",
            subtitle = if (history.isNotEmpty()) "${history.size} إجابة محفوظة محلياً" else null,
            icon = Icons.Outlined.History,
            trailing = if (history.isNotEmpty()) {
                {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_history_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = c.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "مسح",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = c.textSecondary,
                        )
                    }
                }
            } else {
                null
            },
        )

        if (history.isEmpty()) {
            IstraqEmptyState(
                icon = Icons.Outlined.GraphicEq,
                title = "لا توجد إجابات بعد",
                subtitle = "شغّل الكبسولة العائمة واسأل بصوتك أو التقط الشاشة، وستظهر إجاباتك هنا للرجوع والنسخ السريع.",
            )
        } else {
            IstraqCard(contentPadding = 0.dp) {
                history.forEachIndexed { index, item ->
                    val style = sessionContextUseCase.styleFor(item.topic)
                    val formattedElapsed = ElapsedTimeFormatter.formatSeconds(item.elapsedMs)
                    val accent = themeAwareTopicAccent(style.accentHex, c.isDark)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCopyItem(item.answer) }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("history_item_$index"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = item.answer,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = c.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.heard.isNotBlank()) {
                                Text(
                                    text = "المسموع: ${item.heard}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(IstraqRadius.pill),
                                    color = accent.copy(alpha = if (c.isDark) 0.16f else 0.12f),
                                ) {
                                    Text(
                                        text = style.topic,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Schedule,
                                        contentDescription = null,
                                        tint = c.textMuted,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = formattedElapsed,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.textMuted,
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = c.surfaceSoft,
                            border = BorderStroke(1.dp, c.hairline),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = stringResource(R.string.action_copy),
                                    tint = c.textSecondary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }

                    if (index < history.lastIndex) {
                        HorizontalDivider(
                            color = c.hairline,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}
