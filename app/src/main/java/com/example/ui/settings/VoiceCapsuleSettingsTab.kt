package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AppSettingsAlt
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProvider
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.VoiceInputMode
import com.example.ui.MainUiState
import com.example.ui.components.IstraqCard
import com.example.ui.components.IstraqFeedbackBanner
import com.example.ui.components.IstraqIconBadge
import com.example.ui.components.IstraqSecondaryButton
import com.example.ui.components.IstraqSectionHeader
import com.example.ui.components.IstraqToggleRow
import com.example.ui.components.IstraqTone
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqTheme
import com.example.ui.theme.OverlayColors
import kotlin.math.roundToInt

@Composable
internal fun VoiceCapsuleSettingsTab(
    uiState: MainUiState,
    voiceModeInput: VoiceInputMode,
    screenCaptureModeInput: ScreenCaptureMode,
    showScreenshotInput: Boolean,
    pillScaleInput: Float,
    pillAlphaInput: Float,
    autoStopInput: Boolean,
    isDarkTheme: Boolean,
    onVoiceModeChange: (VoiceInputMode) -> Unit,
    onScreenCaptureModeChange: (ScreenCaptureMode) -> Unit,
    onShowScreenshotChange: (Boolean) -> Unit,
    onPillScaleChange: (Float) -> Unit,
    onPillAlphaChange: (Float) -> Unit,
    onAutoStopChange: (Boolean) -> Unit,
    onToggleTheme: (() -> Unit)?,
    onOpenAppInfoSettings: () -> Unit,
) {
    val c = IstraqTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (onToggleTheme != null) {
            IstraqCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IstraqIconBadge(
                            icon = if (isDarkTheme) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                            tone = IstraqTone.GOLD,
                        )
                        Column {
                            Text(
                                text = if (isDarkTheme) "الوضع الليلي الفحمي" else "الوضع العاجي الدافئ",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = c.textPrimary,
                            )
                            Text(
                                text = "محفوظ محلياً على جهازك فقط",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                            )
                        }
                    }
                    IstraqSecondaryButton(
                        text = if (isDarkTheme) "عاجي" else "فحمي",
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("settings_theme_toggle_card_button"),
                    )
                }
            }
        }

        IstraqSectionHeader(
            title = "الصوت والتفريغ المحلي (STT)",
            icon = Icons.Outlined.GraphicEq,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VoiceInputMode.entries.forEach { mode ->
                val selected = voiceModeInput == mode
                Surface(
                    onClick = { onVoiceModeChange(mode) },
                    shape = RoundedCornerShape(IstraqRadius.control),
                    color = if (selected) c.goldSoft else c.surface,
                    border = BorderStroke(1.dp, if (selected) c.gold else c.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_mode_${mode.prefValue.lowercase()}"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = mode.labelAr,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) c.gold else c.textPrimary,
                        )
                        Text(
                            text = mode.subtitleAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                }
            }
        }

        val whisperActive = uiState.providerApiKeys[AiProvider.GROQ]?.isNotBlank() == true ||
            uiState.providerApiKeys[AiProvider.OPENAI]?.isNotBlank() == true
        IstraqFeedbackBanner(
            message = buildString {
                append(if (uiState.voskReady) "محرك Vosk العربي جاهز دون إنترنت" else "محرك STT أندرويد الفوري جاهز")
                if (whisperActive) append(" • Whisper جاهز")
            },
            tone = if (uiState.voskReady || whisperActive) IstraqTone.SUCCESS else IstraqTone.INFO,
        )

        IstraqToggleRow(
            title = "إيقاف تلقائي عند الصمت (VAD)",
            subtitle = "يرسل التسجيل تلقائياً بعد ~1.5 ث من الصمت",
            checked = autoStopInput,
            testTag = "settings_vad_switch",
            icon = Icons.Outlined.Mic,
            onCheckedChange = onAutoStopChange,
        )

        IstraqSectionHeader(
            title = "التقاط الشاشة والكبسولة",
            icon = Icons.Outlined.PhotoCamera,
        )

        IstraqToggleRow(
            title = "زر لقطة الشاشة داخل الكبسولة",
            subtitle = "يقسم الكبسولة إلى زر ميكروفون وزر لقطة فورية",
            checked = showScreenshotInput,
            testTag = "settings_screenshot_pill_switch",
            icon = Icons.Outlined.PhotoCamera,
            onCheckedChange = onShowScreenshotChange,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ScreenCaptureMode.entries.forEach { mode ->
                val selected = screenCaptureModeInput == mode
                Surface(
                    onClick = { onScreenCaptureModeChange(mode) },
                    shape = RoundedCornerShape(IstraqRadius.control),
                    color = if (selected) c.goldSoft else c.surface,
                    border = BorderStroke(1.dp, if (selected) c.gold else c.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("capture_mode_${mode.prefValue.lowercase()}"),
                ) {
                    Text(
                        text = mode.labelAr,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (selected) c.gold else c.textPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    )
                }
            }
        }

        IstraqCard(
            borderColor = c.successBorder,
            modifier = Modifier.testTag("media_projection_note_card"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IstraqIconBadge(
                    icon = Icons.Outlined.Security,
                    tone = IstraqTone.SUCCESS,
                    size = 38.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "التقاط آمن دون إمكانية الوصول",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.success,
                    )
                    Text(
                        text = "تمت إزالة خدمة إمكانية الوصول لتفادي حظر Play Protect. يتم الالتقاط عبر مشاركة الشاشة الآمنة لمرة واحدة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                    )
                }
            }
            IstraqSecondaryButton(
                text = "معلومات التطبيق والأذونات",
                icon = Icons.Outlined.AppSettingsAlt,
                onClick = onOpenAppInfoSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_app_info_button"),
            )
        }

        // Live Interactive Floating Pill Preview + Sliders
        IstraqCard {
            Text(
                text = "معاينة الكبسولة العائمة",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .clip(RoundedCornerShape(IstraqRadius.control))
                    .background(c.background),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(IstraqRadius.pill),
                    color = Color(OverlayColors.OBSIDIAN_PILL_BG),
                    border = BorderStroke(1.dp, Color(OverlayColors.GOLD_STROKE_SOFT)),
                    modifier = Modifier
                        .scale(pillScaleInput)
                        .alpha(pillAlphaInput),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(OverlayColors.GOLD_PRIMARY)),
                        )
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = null,
                            tint = Color(OverlayColors.TEXT_PRIMARY),
                            modifier = Modifier.size(18.dp),
                        )
                        if (showScreenshotInput) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(18.dp)
                                    .background(Color(OverlayColors.GOLD_STROKE_SOFT)),
                            )
                            Icon(
                                imageVector = Icons.Outlined.PhotoCamera,
                                contentDescription = null,
                                tint = Color(OverlayColors.GOLD_PRIMARY),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("حجم الكبسولة", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${(pillScaleInput * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.gold,
                )
            }
            Slider(
                value = pillScaleInput,
                onValueChange = onPillScaleChange,
                valueRange = 0.75f..1.35f,
                colors = SliderDefaults.colors(
                    thumbColor = c.gold,
                    activeTrackColor = c.gold,
                    inactiveTrackColor = c.hairlineStrong,
                ),
                modifier = Modifier.testTag("pill_scale_slider"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("شفافية الكبسولة", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${(pillAlphaInput * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.gold,
                )
            }
            Slider(
                value = pillAlphaInput,
                onValueChange = onPillAlphaChange,
                valueRange = 0.40f..1.00f,
                colors = SliderDefaults.colors(
                    thumbColor = c.gold,
                    activeTrackColor = c.gold,
                    inactiveTrackColor = c.hairlineStrong,
                ),
                modifier = Modifier.testTag("pill_alpha_slider"),
            )
        }
    }
}
