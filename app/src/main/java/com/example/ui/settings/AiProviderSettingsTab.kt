package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProvider
import com.example.domain.model.ProviderTier
import com.example.domain.model.ThinkingMode
import com.example.ui.ConnectionTestUiState
import com.example.ui.MainUiState
import com.example.ui.ProviderSelectionChip
import com.example.ui.components.IstraqCard
import com.example.ui.components.IstraqFeedbackBanner
import com.example.ui.components.IstraqProviderSummaryCard
import com.example.ui.components.IstraqSecondaryButton
import com.example.ui.components.IstraqSectionHeader
import com.example.ui.components.IstraqStatusPill
import com.example.ui.components.IstraqToggleRow
import com.example.ui.components.IstraqTone
import com.example.ui.components.IstraqTrustNote
import com.example.ui.components.SettingsChoiceChip
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiProviderSettingsTab(
    uiState: MainUiState,
    selectedTier: ProviderTier,
    selectedProvider: AiProvider,
    apiKeyInput: String,
    customBaseUrlInput: String,
    modelInput: String,
    showKey: Boolean,
    availableModelChoices: List<String>,
    modelsFetchedAtMs: Long,
    modelsFetchError: String?,
    isFetchingModels: Boolean,
    connectionTestState: ConnectionTestUiState,
    thinkingModeInput: ThinkingMode,
    useGoogleSearchInput: Boolean,
    onSelectTier: (ProviderTier) -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onCustomBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onToggleShowKey: () -> Unit,
    onPasteKey: () -> Unit,
    onOpenAiStudioKeyPage: () -> Unit,
    onOpenProviderKeyUrl: (String) -> Unit = { _ -> onOpenAiStudioKeyPage() },
    onModelChange: (String) -> Unit,
    onFetchModels: () -> Unit,
    onTestConnection: () -> Unit,
    onThinkingModeChange: (ThinkingMode) -> Unit,
    onUseGoogleSearchChange: (Boolean) -> Unit,
) {
    val c = IstraqTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Tier selector
        Surface(
            shape = RoundedCornerShape(IstraqRadius.control),
            color = c.surfaceSoft,
            border = BorderStroke(1.dp, c.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ProviderTier.entries.forEach { tier ->
                    val selected = selectedTier == tier
                    Surface(
                        onClick = { onSelectTier(tier) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) c.gold else c.surfaceSoft,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_tier_${tier.prefValue.lowercase()}"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = tier.labelAr,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) c.onGold else c.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        if (selectedTier == ProviderTier.FREE) {
            Surface(
                shape = RoundedCornerShape(IstraqRadius.control),
                color = c.goldSoft,
                border = BorderStroke(1.dp, c.goldBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "مقترح للبداية: OpenRouter",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = c.gold,
                        )
                        Text(
                            text = "مفتاح واحد للوصول لعشرات النماذج المجانية (:free)",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    IstraqSecondaryButton(
                        text = "احصل على مفتاح",
                        icon = Icons.Outlined.OpenInBrowser,
                        onClick = { onOpenProviderKeyUrl(AiProvider.OPENROUTER.apiKeyUrl) },
                        modifier = Modifier.testTag("settings_open_aistudio_button"),
                    )
                }
            }
        }

        // Provider grid + live comparison card
        IstraqSectionHeader(
            title = "المزوّد النشط",
            subtitle = "قارن بين المزايا واختر الأنسب لاستخدامك.",
            icon = Icons.Outlined.AutoAwesome,
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AiProvider.entries.forEach { provider ->
                ProviderSelectionChip(
                    provider = provider,
                    selected = selectedProvider == provider,
                    showFreeBadge = selectedTier == ProviderTier.FREE && provider.isFreeTier,
                    testTag = "provider_chip_${provider.prefValue.lowercase()}",
                    onClick = { onSelectProvider(provider) },
                )
            }
        }

        IstraqProviderSummaryCard(
            provider = selectedProvider,
            onOpenApiKeyUrl = onOpenProviderKeyUrl,
        )

        // API Key Card
        IstraqCard {
            IstraqSectionHeader(
                title = "مفتاح ${selectedProvider.displayNameAr}",
                subtitle = if (apiKeyInput.isNotBlank()) "تم إدخال مفتاح — احفظ الإعدادات لتثبيته." else "أضف مفتاح API أو الصقه من الحافظة.",
                icon = Icons.Outlined.Key,
                trailing = {
                    IstraqStatusPill(
                        label = if (uiState.providerApiKeys[selectedProvider]?.isNotBlank() == true) "محفوظ" else "فارغ",
                        tone = if (uiState.providerApiKeys[selectedProvider]?.isNotBlank() == true) IstraqTone.SUCCESS else IstraqTone.WARNING,
                    )
                },
            )

            if (selectedProvider == AiProvider.CUSTOM) {
                OutlinedTextField(
                    value = customBaseUrlInput,
                    onValueChange = onCustomBaseUrlChange,
                    label = { Text("Base URL") },
                    placeholder = { Text("https://example.com/v1") },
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
                        .testTag("custom_base_url_input"),
                )
            }

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = onApiKeyChange,
                label = { Text("مفتاح ${selectedProvider.displayNameAr}") },
                placeholder = { Text(if (selectedProvider == AiProvider.GEMINI) "AIza..." else "API Key") },
                singleLine = true,
                shape = RoundedCornerShape(IstraqRadius.control),
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = onToggleShowKey) {
                        Icon(
                            imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showKey) "إخفاء" else "إظهار",
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.gold,
                    unfocusedBorderColor = c.hairlineStrong,
                    focusedLabelColor = c.gold,
                    cursorColor = c.gold,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("api_key_input"),
            )

            IstraqSecondaryButton(
                text = "لصق من الحافظة",
                icon = Icons.Outlined.ContentPaste,
                onClick = onPasteKey,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_paste_key_button"),
            )

            IstraqTrustNote(
                text = "يُخزّن المفتاح مشفّراً محلياً في Android Keystore ولا يُرفع للسحابة أبداً.",
            )
        }

        // Model & Connection Test Card
        IstraqCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = onModelChange,
                    label = { Text("النموذج") },
                    placeholder = {
                        if (selectedProvider == AiProvider.GEMINI) {
                            Text("اجلب النماذج واختر نموذجاً")
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(IstraqRadius.control),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = c.gold,
                        unfocusedBorderColor = c.hairlineStrong,
                        focusedLabelColor = c.gold,
                        cursorColor = c.gold,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("model_name_input"),
                )
                if (selectedProvider.supportsModelsFetch) {
                    Surface(
                        onClick = onFetchModels,
                        enabled = !isFetchingModels,
                        shape = RoundedCornerShape(IstraqRadius.control),
                        color = c.surfaceSoft,
                        border = BorderStroke(1.dp, c.hairlineStrong),
                        modifier = Modifier
                            .size(54.dp)
                            .testTag("fetch_models_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isFetchingModels) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = c.gold,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "تحديث النماذج",
                                    tint = c.gold,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (modelsFetchedAtMs > 0L) {
                val timeText = remember(modelsFetchedAtMs) {
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(modelsFetchedAtMs))
                }
                Text(
                    text = "آخر جلب مباشر: $timeText (${availableModelChoices.size} نموذج)",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textMuted,
                    modifier = Modifier.testTag("models_fetched_timestamp"),
                )
            }

            if (!modelsFetchError.isNullOrBlank()) {
                IstraqFeedbackBanner(
                    title = "تعذّر جلب النماذج",
                    message = modelsFetchError,
                    tone = IstraqTone.ERROR,
                    modifier = Modifier.testTag("models_fetch_error_banner"),
                )
            }

            var freeOnlyFilter by remember(selectedProvider) {
                mutableStateOf(selectedProvider == AiProvider.OPENROUTER)
            }
            val displayedModelChoices = remember(selectedProvider, availableModelChoices, freeOnlyFilter) {
                if (selectedProvider == AiProvider.OPENROUTER && freeOnlyFilter) {
                    availableModelChoices.filter { it.endsWith(":free", ignoreCase = true) }
                } else {
                    availableModelChoices
                }
            }

            if (selectedProvider == AiProvider.OPENROUTER && availableModelChoices.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsChoiceChip(
                        label = "المجانية فقط (:free)",
                        selected = freeOnlyFilter,
                        onClick = { freeOnlyFilter = true },
                    )
                    SettingsChoiceChip(
                        label = "الكل (${availableModelChoices.size})",
                        selected = !freeOnlyFilter,
                        onClick = { freeOnlyFilter = false },
                    )
                }
            }

            if (displayedModelChoices.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(displayedModelChoices) { candidateModel ->
                        SettingsChoiceChip(
                            label = candidateModel,
                            selected = modelInput.trim() == candidateModel,
                            onClick = { onModelChange(candidateModel) },
                        )
                    }
                }
            } else if ((selectedProvider == AiProvider.GEMINI || selectedProvider == AiProvider.OPENROUTER) && !isFetchingModels) {
                Text(
                    text = if (selectedProvider == AiProvider.OPENROUTER) {
                        "اضغط زر تحديث النماذج لجلب نماذج OpenRouter (المجانية أولاً)."
                    } else {
                        "اضغط زر تحديث النماذج لجلب النماذج المتاحة من Google Gemini."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                    modifier = Modifier.testTag("gemini_models_empty_hint"),
                )
            }

            IstraqSecondaryButton(
                text = if (connectionTestState is ConnectionTestUiState.Testing) "جاري اختبار الاتصال..." else "اختبار الاتصال بالمزوّد",
                loading = connectionTestState is ConnectionTestUiState.Testing,
                enabled = connectionTestState !is ConnectionTestUiState.Testing,
                onClick = onTestConnection,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_connection_button"),
            )

            when (connectionTestState) {
                is ConnectionTestUiState.Success -> IstraqFeedbackBanner(
                    title = "الاتصال ناجح",
                    message = connectionTestState.message,
                    tone = IstraqTone.SUCCESS,
                )
                is ConnectionTestUiState.Error -> IstraqFeedbackBanner(
                    title = "تعذّر الاتصال",
                    message = connectionTestState.message,
                    tone = IstraqTone.ERROR,
                )
                else -> Unit
            }
        }

        // Thinking Mode & Google Search
        IstraqSectionHeader(
            title = "مستوى التفكير والبحث",
            icon = Icons.Outlined.Psychology,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ThinkingMode.entries.forEach { mode ->
                val selected = thinkingModeInput == mode
                val titlePart = when (mode) {
                    ThinkingMode.AUTO_SMART -> "تلقائي"
                    ThinkingMode.FAST -> "سريع"
                    ThinkingMode.MEDIUM -> "دقيق"
                    ThinkingMode.HIGH -> "عميق"
                }
                val subPart = when (mode) {
                    ThinkingMode.AUTO_SMART -> "ذكي"
                    ThinkingMode.FAST -> "LOW"
                    ThinkingMode.MEDIUM -> "MED"
                    ThinkingMode.HIGH -> "HIGH"
                }
                Surface(
                    onClick = { onThinkingModeChange(mode) },
                    shape = RoundedCornerShape(IstraqRadius.control),
                    color = if (selected) c.goldSoft else c.surface,
                    border = BorderStroke(1.dp, if (selected) c.gold else c.hairline),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("thinking_mode_${mode.prefValue.lowercase()}"),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = titlePart,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) c.gold else c.textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                        Text(
                            text = subPart,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) c.gold else c.textMuted,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (selectedProvider.supportsWebSearch) {
            IstraqToggleRow(
                title = "بحث Google المباشر",
                subtitle = "يتحقق من المعاني والمعلومات الحديثة مع Gemini",
                checked = useGoogleSearchInput,
                testTag = "settings_google_search_switch",
                icon = Icons.Outlined.Search,
                onCheckedChange = onUseGoogleSearchChange,
            )
        }
    }
}
