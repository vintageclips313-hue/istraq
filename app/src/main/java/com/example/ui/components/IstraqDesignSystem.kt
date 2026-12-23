package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProvider
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqSpacing
import com.example.ui.theme.IstraqTheme

enum class IstraqTone {
    NEUTRAL,
    GOLD,
    SUCCESS,
    WARNING,
    ERROR,
    INFO,
}

@Composable
private fun toneColors(tone: IstraqTone): Triple<Color, Color, Color> {
    val c = IstraqTheme.colors
    return when (tone) {
        IstraqTone.NEUTRAL -> Triple(c.textSecondary, c.surfaceSoft, c.hairline)
        IstraqTone.GOLD -> Triple(c.gold, c.goldSoft, c.goldBorder)
        IstraqTone.SUCCESS -> Triple(c.success, c.successSoft, c.successBorder)
        IstraqTone.WARNING -> Triple(c.warning, c.warningSoft, c.warningBorder)
        IstraqTone.ERROR -> Triple(c.error, c.errorSoft, c.errorBorder)
        IstraqTone.INFO -> Triple(c.info, c.infoSoft, c.infoBorder)
    }
}

@Composable
fun IstraqCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    borderColor: Color? = null,
    containerColor: Color? = null,
    contentPadding: Dp = IstraqSpacing.lg,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = IstraqTheme.colors
    val shape = RoundedCornerShape(IstraqRadius.card)
    val bg = containerColor ?: if (elevated) c.surfaceElevated else c.surface
    val stroke = BorderStroke(1.dp, borderColor ?: c.hairline)

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = shape,
            color = bg,
            border = stroke,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(IstraqSpacing.md),
                content = content,
            )
        }
    } else {
        Surface(
            shape = shape,
            color = bg,
            border = stroke,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(IstraqSpacing.md),
                content = content,
            )
        }
    }
}

@Composable
fun IstraqSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = IstraqTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(IstraqSpacing.sm),
        ) {
            if (icon != null) {
                IstraqIconBadge(
                    icon = icon,
                    tone = IstraqTone.GOLD,
                    size = 34.dp,
                    iconSize = 18.dp,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(IstraqSpacing.sm))
            trailing()
        }
    }
}

@Composable
fun IstraqIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: IstraqTone = IstraqTone.GOLD,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    val (fg, bg, border) = toneColors(tone)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun IstraqStatusPill(
    label: String,
    modifier: Modifier = Modifier,
    tone: IstraqTone = IstraqTone.NEUTRAL,
    showDot: Boolean = false,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val (fg, bg, border) = toneColors(tone)
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(fg),
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(IstraqRadius.pill),
            color = bg,
            border = BorderStroke(1.dp, border),
            modifier = modifier.height(IstraqSpacing.touchTarget),
        ) {
            Box(contentAlignment = Alignment.Center) {
                content()
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(IstraqRadius.pill),
            color = bg,
            border = BorderStroke(1.dp, border),
            modifier = modifier,
        ) {
            content()
        }
    }
}

@Composable
fun IstraqPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    height: Dp = 56.dp,
    tone: IstraqTone = IstraqTone.GOLD,
    fillWidth: Boolean = true,
) {
    val c = IstraqTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "primary_btn_scale",
    )

    val containerColor = when (tone) {
        IstraqTone.ERROR -> c.error
        IstraqTone.SUCCESS -> c.success
        IstraqTone.GOLD -> c.textPrimary
        else -> c.textPrimary
    }
    val contentColor = when (tone) {
        IstraqTone.ERROR, IstraqTone.SUCCESS -> Color.White
        IstraqTone.GOLD -> c.background
        else -> c.background
    }

    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(IstraqRadius.control),
        color = if (enabled) containerColor else c.surfaceSoft,
        border = if (enabled) null else BorderStroke(1.dp, c.hairline),
        modifier = (if (fillWidth) modifier.fillMaxWidth() else modifier)
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = IstraqSpacing.lg),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = if (enabled) contentColor else c.textMuted,
                )
                Spacer(modifier = Modifier.width(IstraqSpacing.sm))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) contentColor else c.textMuted,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(IstraqSpacing.sm))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) contentColor else c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun IstraqSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    height: Dp = 48.dp,
    tone: IstraqTone = IstraqTone.GOLD,
) {
    val c = IstraqTheme.colors
    val (fg, softBg, border) = toneColors(tone)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "secondary_btn_scale",
    )

    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(IstraqRadius.control),
        color = if (enabled) softBg.copy(alpha = if (c.isDark) 0.55f else 0.72f) else c.surfaceSoft,
        border = BorderStroke(1.dp, if (enabled) border else c.hairline),
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 14.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = fg,
                )
                Spacer(modifier = Modifier.width(6.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) fg else c.textMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) fg else c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun IstraqQuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: IstraqTone = IstraqTone.GOLD,
) {
    val c = IstraqTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "quick_tile_scale",
    )

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(IstraqRadius.card),
        color = c.surface,
        border = BorderStroke(1.dp, c.hairline),
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IstraqIconBadge(
                icon = icon,
                tone = tone,
                size = 36.dp,
                iconSize = 18.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun IstraqFeedbackBanner(
    message: String,
    modifier: Modifier = Modifier,
    tone: IstraqTone = IstraqTone.INFO,
    title: String? = null,
    icon: ImageVector? = null,
) {
    val (fg, bg, border) = toneColors(tone)
    val resolvedIcon = icon ?: when (tone) {
        IstraqTone.SUCCESS -> Icons.Outlined.CheckCircle
        IstraqTone.WARNING -> Icons.Outlined.WarningAmber
        IstraqTone.ERROR -> Icons.Outlined.ErrorOutline
        else -> Icons.Outlined.Info
    }

    Surface(
        shape = RoundedCornerShape(IstraqRadius.control),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = resolvedIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = fg,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg.copy(alpha = 0.92f),
                )
            }
        }
    }
}

@Composable
fun IstraqTrustNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val c = IstraqTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(c.surfaceSoft)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = c.gold,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = c.textSecondary,
        )
    }
}

@Composable
fun IstraqEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = IstraqTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(IstraqRadius.card))
            .background(c.surface)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IstraqIconBadge(
            icon = icon,
            tone = IstraqTone.GOLD,
            size = 48.dp,
            iconSize = 24.dp,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = c.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            IstraqSecondaryButton(
                text = actionLabel,
                onClick = onAction,
            )
        }
    }
}

@Composable
fun IstraqToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val c = IstraqTheme.colors
    val borderColor by animateColorAsState(
        targetValue = if (checked) c.goldBorder else c.hairline,
        animationSpec = tween(180),
        label = "toggle_border",
    )
    val bgColor by animateColorAsState(
        targetValue = if (checked) c.goldSoft.copy(alpha = if (c.isDark) 0.48f else 0.55f) else c.surfaceSoft,
        animationSpec = tween(180),
        label = "toggle_bg",
    )

    Surface(
        shape = RoundedCornerShape(IstraqRadius.control),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) c.gold else c.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = c.textPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = c.onGold,
                    checkedTrackColor = c.gold,
                    uncheckedThumbColor = c.textSecondary,
                    uncheckedTrackColor = c.surface,
                    uncheckedBorderColor = c.hairlineStrong,
                ),
            )
        }
    }
}

fun AiProvider.summaryAr(): String = when (this) {
    AiProvider.OPENROUTER -> "موصى به للبداية — بوابة واحدة لعشرات النماذج المجانية (:free) والمدفوعة بمفتاح واحد. يعتمد على STT للصوت."
    AiProvider.GEMINI -> "يدعم الصوت المباشر، تحليل الصور، وبحث Google المباشر مع باقة مجانية سخية."
    AiProvider.GROQ -> "استجابة فائقة السرعة مثالية للأسئلة اللحظية، ويوفر حصة مجانية يومية."
    AiProvider.OPENAI -> "دقة عالية جداً في التحليل واللغة العربية مع دعم قوي للصور، يتطلب رصيداً مدفوعاً."
    AiProvider.ANTHROPIC -> "قوي في الفهم الدقيق والاستدلال المعقّد وتحليل الصور، يتطلب مفتاحاً مدفوعاً."
    AiProvider.CUSTOM -> "اتصل بأي خادم متوافق مع واجهة OpenAI عبر رابط Base URL مخصّص."
}

fun AiProvider.capabilityTagsAr(): List<String> = buildList {
    if (isFreeTier) add("باقة مجانية") else add("مدفوع")
    if (supportsDirectAudio) add("صوت مباشر") else add("STT أولاً")
    if (supportsVision) add("تحليل صور")
    if (supportsWebSearch) add("بحث مباشر")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IstraqProviderSummaryCard(
    provider: AiProvider,
    modifier: Modifier = Modifier,
    onOpenApiKeyUrl: ((String) -> Unit)? = null,
) {
    val c = IstraqTheme.colors
    Surface(
        shape = RoundedCornerShape(IstraqRadius.control),
        color = c.surfaceSoft,
        border = BorderStroke(1.dp, c.hairline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = provider.summaryAr(),
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                provider.capabilityTagsAr().forEach { tag ->
                    val tone = when (tag) {
                        "باقة مجانية", "بحث مباشر" -> IstraqTone.SUCCESS
                        "صوت مباشر" -> IstraqTone.GOLD
                        "تحليل صور" -> IstraqTone.INFO
                        else -> IstraqTone.NEUTRAL
                    }
                    IstraqStatusPill(label = tag, tone = tone)
                }
            }
            if (provider.apiKeyUrl.isNotBlank() && onOpenApiKeyUrl != null) {
                Surface(
                    onClick = { onOpenApiKeyUrl(provider.apiKeyUrl) },
                    shape = RoundedCornerShape(10.dp),
                    color = c.goldSoft,
                    border = BorderStroke(1.dp, c.goldBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_get_key_link_${provider.prefValue.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "احصل على مفتاح ${provider.displayNameAr}",
                                style = MaterialTheme.typography.labelLarge,
                                color = c.gold,
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = provider.apiKeyUrl.removePrefix("https://"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Outlined.OpenInBrowser,
                            contentDescription = "فتح رابط المفتاح",
                            tint = c.gold,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Ensures topic accent hues from ManageSessionContextUseCase maintain readable
 * WCAG contrast on both dark Obsidian and light Ivory card surfaces.
 */
fun themeAwareTopicAccent(accentHex: Long, isDark: Boolean): Color {
    if (isDark) return Color(accentHex)
    return when (accentHex) {
        0xFFD4AF37L -> Color(0xFF8A6712) // Burnished Gold
        0xFF2DD4BFL -> Color(0xFF0F766E) // Deep Teal
        0xFF60A5FAL -> Color(0xFF1D4ED8) // Deep Sapphire
        0xFF34D399L -> Color(0xFF047857) // Deep Emerald
        0xFFFB923CL -> Color(0xFFB45309) // Deep Amber
        0xFFA78BFAL -> Color(0xFF6D28D9) // Deep Violet
        else -> Color(accentHex)
    }
}

@Composable
fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = IstraqTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(IstraqRadius.pill),
        color = if (selected) c.goldSoft else c.surfaceSoft,
        border = BorderStroke(1.dp, if (selected) c.gold else c.hairlineStrong),
        modifier = modifier.height(IstraqSpacing.touchTarget),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) c.gold else c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Approved Concept 3 brand mark: "Split Capsule" (الكبسولة المقسومة — مساحة سالبة).
 * Crisp theme-aware geometric vector with a contained steep diagonal channel
 * and a suspended muted matte gold sliver.
 */
@Composable
fun IstraqBrandMark(
    modifier: Modifier = Modifier,
    capsuleColor: Color = IstraqTheme.colors.textPrimary,
    accentColor: Color = IstraqTheme.colors.gold,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val scale = minOf(w / 60f, h / 30f)
        val ox = (w - 60f * scale) / 2f
        val oy = (h - 30f * scale) / 2f

        fun tx(x: Float): Float = ox + (x - 24f) * scale
        fun ty(y: Float): Float = oy + (y - 39f) * scale

        val leftPath = Path().apply {
            moveTo(tx(39f), ty(39f))
            lineTo(tx(55.5f), ty(39f))
            lineTo(tx(46.5f), ty(69f))
            lineTo(tx(39f), ty(69f))
            arcTo(
                rect = androidx.compose.ui.geometry.Rect(
                    left = tx(24f),
                    top = ty(39f),
                    right = tx(54f),
                    bottom = ty(69f),
                ),
                startAngleDegrees = 90f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false,
            )
            close()
        }

        val rightPath = Path().apply {
            moveTo(tx(61.5f), ty(39f))
            lineTo(tx(69f), ty(39f))
            arcTo(
                rect = androidx.compose.ui.geometry.Rect(
                    left = tx(54f),
                    top = ty(39f),
                    right = tx(84f),
                    bottom = ty(69f),
                ),
                startAngleDegrees = -90f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false,
            )
            lineTo(tx(52.5f), ty(69f))
            close()
        }

        val sliverPath = Path().apply {
            moveTo(tx(56.05f), ty(43.5f))
            lineTo(tx(58.25f), ty(43.5f))
            lineTo(tx(51.95f), ty(64.5f))
            lineTo(tx(49.75f), ty(64.5f))
            close()
        }

        drawPath(path = leftPath, color = capsuleColor)
        drawPath(path = rightPath, color = capsuleColor)
        drawPath(path = sliverPath, color = accentColor)
    }
}


