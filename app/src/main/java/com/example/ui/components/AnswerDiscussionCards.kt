package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.HistoryItem
import com.example.domain.usecase.ManageSessionContextUseCase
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
