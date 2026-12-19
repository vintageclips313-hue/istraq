package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AppSettingsAlt
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProvider
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsTab(val titleAr: String, val tag: String) {
    INTELLIGENCE("الذكاء", "tab_intelligence"),
    AUDIO_VISION("الصوت والصورة", "tab_audio_vision"),
    KNOWLEDGE("المعرفة", "tab_knowledge"),
    DISPLAY_SYSTEM("العرض والنظام", "tab_display_system"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    fetchedModels: List<String>,
    isFetchingModels: Boolean,
    connectionTestState: ConnectionTestUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onImportGuideClick: () -> Unit,
    onClearGuideClick: () -> Unit,
    onImportLexiconClick: () -> Unit,
    onDeleteLexiconClick: () -> Unit,
    onOpenKnowledgeMemory: () -> Unit,
    onCopyCrashLog: (String) -> Unit,
    onClearCrashLog: () -> Unit,
    onFetchModels: (AiProvider, String, String) -> Unit,
    onTestConnection: (AiProvider, String, String, String) -> Unit,
    onProviderChanged: () -> Unit,
    onSave: (
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
        voiceInputMode: VoiceInputMode,
        showScreenshotInPill: Boolean,
        pillScale: Float,
        pillAlpha: Float,
        removeHamza: Boolean,
        useGoogleSearch: Boolean,
        thinkingMode: ThinkingMode,
        autoStopOnSilence: Boolean,
        manualTopic: String,
    ) -> Unit,
) {
    BackHandler(onBack = onBack)

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedProvider by remember(uiState.selectedProvider) { mutableStateOf(uiState.selectedProvider) }
    var apiKeyInput by remember(uiState.selectedProvider, uiState.providerApiKeys) {
        mutableStateOf(uiState.providerApiKeys[uiState.selectedProvider].orEmpty())
    }
    var modelInput by remember(uiState.selectedProvider, uiState.providerModels) {
        mutableStateOf(
            uiState.providerModels[uiState.selectedProvider]
                ?.ifBlank { uiState.selectedProvider.defaultModel }
                ?: uiState.selectedProvider.defaultModel
        )
    }
    var customBaseUrlInput by remember(uiState.customBaseUrl) { mutableStateOf(uiState.customBaseUrl) }
    var voiceModeInput by remember(uiState.voiceInputMode) { mutableStateOf(uiState.voiceInputMode) }
    var showScreenshotInput by remember(uiState.showScreenshotInPill) { mutableStateOf(uiState.showScreenshotInPill) }
    var pillScaleInput by remember(uiState.pillScale) { mutableFloatStateOf(uiState.pillScale) }
    var pillAlphaInput by remember(uiState.pillAlpha) { mutableFloatStateOf(uiState.pillAlpha) }
    var removeHamzaInput by remember(uiState.removeHamza) { mutableStateOf(uiState.removeHamza) }
    var useGoogleSearchInput by remember(uiState.useGoogleSearch) { mutableStateOf(uiState.useGoogleSearch) }
    var thinkingModeInput by remember(uiState.thinkingMode) { mutableStateOf(uiState.thinkingMode) }
    var autoStopInput by remember(uiState.autoStopOnSilence) { mutableStateOf(uiState.autoStopOnSilence) }
    var manualTopicInput by remember(uiState.manualTopic) { mutableStateOf(uiState.manualTopic) }
    var showKey by remember { mutableStateOf(false) }

    val availableModelChoices = remember(selectedProvider, fetchedModels) {
        val base = if (fetchedModels.isNotEmpty()) fetchedModels else selectedProvider.suggestedModels
        (base + selectedProvider.suggestedModels).distinct()
    }

    LaunchedEffect(uiState.learnedTopics.size) {
        if (manualTopicInput != PreferencesSnapshot.MODE_AUTO &&
            uiState.learnedTopics.none { it.name == manualTopicInput }
        ) {
            manualTopicInput = PreferencesSnapshot.MODE_AUTO
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("settings_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "رجوع",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        title = {
                            Text(
                                text = "إعدادات استراق",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )

                    SecondaryScrollableTabRow(
                        selectedTabIndex = selectedTabIndex,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                        edgePadding = 16.dp,
                        indicator = {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(selectedTabIndex),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                    ) {
                        SettingsTab.entries.forEachIndexed { index, tab ->
                            val selected = selectedTabIndex == index
                            Tab(
                                selected = selected,
                                onClick = { selectedTabIndex = index },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag(tab.tag),
                                text = {
                                    Text(
                                        text = tab.titleAr,
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                },
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Button(
                            onClick = {
                                val cleanModel = modelInput.trim().ifEmpty { selectedProvider.defaultModel }
                                onSave(
                                    selectedProvider,
                                    apiKeyInput.trim(),
                                    cleanModel,
                                    customBaseUrlInput.trim(),
                                    voiceModeInput,
                                    showScreenshotInput,
                                    pillScaleInput,
                                    pillAlphaInput,
                                    removeHamzaInput,
                                    useGoogleSearchInput,
                                    thinkingModeInput,
                                    autoStopInput,
                                    manualTopicInput,
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 560.dp)
                                .height(54.dp)
                                .testTag("save_settings_button"),
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(
                                text = "حفظ الإعدادات",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    when (SettingsTab.entries[selectedTabIndex]) {
                        SettingsTab.INTELLIGENCE -> IntelligenceTabContent(
                            uiState = uiState,
                            selectedProvider = selectedProvider,
                            apiKeyInput = apiKeyInput,
                            customBaseUrlInput = customBaseUrlInput,
                            modelInput = modelInput,
                            availableModelChoices = availableModelChoices,
                            isFetchingModels = isFetchingModels,
                            connectionTestState = connectionTestState,
                            thinkingModeInput = thinkingModeInput,
                            useGoogleSearchInput = useGoogleSearchInput,
                            showKey = showKey,
                            onSelectProvider = { provider ->
                                selectedProvider = provider
                                apiKeyInput = uiState.providerApiKeys[provider].orEmpty()
                                modelInput = uiState.providerModels[provider]
                                    ?.ifBlank { provider.defaultModel }
                                    ?: provider.defaultModel
                                onProviderChanged()
                            },
                            onApiKeyChange = { apiKeyInput = it },
                            onToggleShowKey = { showKey = !showKey },
                            onCustomBaseUrlChange = { customBaseUrlInput = it },
                            onModelChange = { modelInput = it },
                            onFetchModels = { onFetchModels(selectedProvider, apiKeyInput, customBaseUrlInput) },
                            onTestConnection = {
                                onTestConnection(
                                    selectedProvider,
                                    apiKeyInput,
                                    modelInput.ifBlank { selectedProvider.defaultModel },
                                    customBaseUrlInput,
                                )
                            },
                            onThinkingModeChange = { thinkingModeInput = it },
                            onGoogleSearchChange = { useGoogleSearchInput = it },
                        )

                        SettingsTab.AUDIO_VISION -> AudioVisionTabContent(
                            uiState = uiState,
                            voiceModeInput = voiceModeInput,
                            autoStopInput = autoStopInput,
                            showScreenshotInput = showScreenshotInput,
                            onVoiceModeChange = { voiceModeInput = it },
                            onAutoStopChange = { autoStopInput = it },
                            onShowScreenshotChange = { showScreenshotInput = it },
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        )

                        SettingsTab.KNOWLEDGE -> KnowledgeTabContent(
                            uiState = uiState,
                            manualTopicInput = manualTopicInput,
                            onManualTopicChange = { manualTopicInput = it },
                            onImportGuideClick = onImportGuideClick,
                            onClearGuideClick = {
                                manualTopicInput = PreferencesSnapshot.MODE_AUTO
                                onClearGuideClick()
                            },
                            onImportLexiconClick = onImportLexiconClick,
                            onDeleteLexiconClick = onDeleteLexiconClick,
                            onOpenKnowledgeMemory = onOpenKnowledgeMemory,
                        )

                        SettingsTab.DISPLAY_SYSTEM -> DisplaySystemTabContent(
                            uiState = uiState,
                            removeHamzaInput = removeHamzaInput,
                            pillScaleInput = pillScaleInput,
                            pillAlphaInput = pillAlphaInput,
                            onRemoveHamzaChange = { removeHamzaInput = it },
                            onPillScaleChange = { pillScaleInput = it },
                            onPillAlphaChange = { pillAlphaInput = it },
                            onOpenAppInfoSettings = onOpenAppInfoSettings,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onCopyCrashLog = onCopyCrashLog,
                            onClearCrashLog = onClearCrashLog,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun IntelligenceTabContent(
    uiState: MainUiState,
    selectedProvider: AiProvider,
    apiKeyInput: String,
    customBaseUrlInput: String,
    modelInput: String,
    availableModelChoices: List<String>,
    isFetchingModels: Boolean,
    connectionTestState: ConnectionTestUiState,
    thinkingModeInput: ThinkingMode,
    useGoogleSearchInput: Boolean,
    showKey: Boolean,
    onSelectProvider: (AiProvider) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onToggleShowKey: () -> Unit,
    onCustomBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onFetchModels: () -> Unit,
    onTestConnection: () -> Unit,
    onThinkingModeChange: (ThinkingMode) -> Unit,
    onGoogleSearchChange: (Boolean) -> Unit,
) {
    SectionHeader("مزوّد الذكاء الاصطناعي")

    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(AiProvider.entries) { provider ->
            val selected = selectedProvider == provider
            Surface(
                onClick = { onSelectProvider(provider) },
                shape = MaterialTheme.shapes.small,
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("provider_chip_${provider.prefValue.lowercase()}"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Text(
                        text = provider.displayNameAr,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    OutlinedTextField(
        value = apiKeyInput,
        onValueChange = onApiKeyChange,
        label = { Text("مفتاح ${selectedProvider.displayNameAr} (مشفّر محلياً)") },
        placeholder = {
            Text(
                if (selectedProvider == AiProvider.GEMINI) "اتركه فارغاً لاستخدام Firebase الافتراضي"
                else "أدخل مفتاح API الخاص بك"
            )
        },
        singleLine = true,
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = onToggleShowKey) {
                Icon(
                    imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (showKey) "إخفاء المفتاح" else "إظهار المفتاح",
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("api_key_input"),
    )

    if (selectedProvider == AiProvider.CUSTOM) {
        OutlinedTextField(
            value = customBaseUrlInput,
            onValueChange = onCustomBaseUrlChange,
            label = { Text("Base URL (OpenAI-Compatible)") },
            placeholder = { Text("https://example.com/v1") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("custom_base_url_input"),
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = modelInput,
            onValueChange = onModelChange,
            label = { Text("اسم النموذج") },
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .testTag("model_name_input"),
        )
        if (selectedProvider.supportsModelsFetch) {
            OutlinedButton(
                onClick = onFetchModels,
                enabled = !isFetchingModels,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.height(54.dp),
            ) {
                if (isFetchingModels) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "تحديث قائمة النماذج",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }

    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(availableModelChoices) { candidateModel ->
            TopicChoiceChip(
                label = candidateModel,
                selected = modelInput.trim() == candidateModel,
                onClick = { onModelChange(candidateModel) },
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(
            onClick = onTestConnection,
            enabled = connectionTestState !is ConnectionTestUiState.Testing,
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .height(48.dp)
                .testTag("test_connection_button"),
        ) {
            if (connectionTestState is ConnectionTestUiState.Testing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = "اختبار الاتصال",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }

        when (connectionTestState) {
            is ConnectionTestUiState.Success -> Text(
                text = "✓ ${connectionTestState.message}",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )

            is ConnectionTestUiState.Error -> Text(
                text = "✕ ${connectionTestState.message}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )

            else -> Unit
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    SectionHeader("جودة التفكير والبحث")

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "مستوى التفكير اللغوي والمنطقي",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThinkingMode.entries.forEach { mode ->
                val selected = thinkingModeInput == mode
                val titlePart = when (mode) {
                    ThinkingMode.FAST -> "سريع"
                    ThinkingMode.MEDIUM -> "دقيق"
                    ThinkingMode.HIGH -> "عميق"
                }
                Surface(
                    onClick = { onThinkingModeChange(mode) },
                    shape = MaterialTheme.shapes.small,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("thinking_mode_${mode.prefValue.lowercase()}"),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = titlePart,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                        Text(
                            text = mode.prefValue,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    SettingsToggleRow(
        title = "البحث المباشر في Google",
        subtitle = if (selectedProvider.supportsWebSearch) {
            "التحقق من المعاني والمعاجم العربية (لسان العرب، القاموس المحيط، الوسيط)"
        } else {
            "يعمل مع Gemini ويُتجاوز تلقائياً مع المزوّد الحالي"
        },
        checked = useGoogleSearchInput,
        testTag = "settings_google_search_switch",
        onCheckedChange = onGoogleSearchChange,
    )
}

@Composable
private fun AudioVisionTabContent(
    uiState: MainUiState,
    voiceModeInput: VoiceInputMode,
    autoStopInput: Boolean,
    showScreenshotInput: Boolean,
    onVoiceModeChange: (VoiceInputMode) -> Unit,
    onAutoStopChange: (Boolean) -> Unit,
    onShowScreenshotChange: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
) {
    SectionHeader("إدخال الصوت والتحويل لنص (STT)")

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VoiceInputMode.entries.forEach { mode ->
            val selected = voiceModeInput == mode
            Surface(
                onClick = { onVoiceModeChange(mode) },
                shape = MaterialTheme.shapes.small,
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_mode_${mode.prefValue.lowercase()}"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = mode.labelAr,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = mode.subtitleAr,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    val whisperActive = uiState.providerApiKeys[AiProvider.GROQ]?.isNotBlank() == true ||
        uiState.providerApiKeys[AiProvider.OPENAI]?.isNotBlank() == true
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (whisperActive) "تفريغ Whisper السريع: جاهز (Groq / OpenAI)" else "تفريغ الكلام الاحتياطي: تفريغ أندرويد + Gemini",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = if (whisperActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "للحصول على أدق تفريغ عبر Whisper، أدخل مفتاح Groq أو OpenAI في تبويب «الذكاء».",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    SettingsToggleRow(
        title = "الإيقاف التلقائي عند الصمت (VAD)",
        subtitle = "إرسال التسجيل تلقائياً بعد ~1.5 ثانية من الصمت",
        checked = autoStopInput,
        testTag = "settings_vad_switch",
        onCheckedChange = onAutoStopChange,
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    SectionHeader("لقطة الشاشة السريعة (Accessibility فقط)")

    SettingsToggleRow(
        title = "إظهار زر لقطة الشاشة في الأيقونة العائمة",
        subtitle = "يقسم الكبسولة العائمة إلى ميكروفون + لقطة شاشة فورية",
        checked = showScreenshotInput,
        testTag = "settings_screenshot_pill_switch",
        onCheckedChange = onShowScreenshotChange,
    )

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (uiState.isAccessibilityEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (uiState.isAccessibilityEnabled) {
                        "إمكانية الوصول: مفعّلة ✓"
                    } else {
                        "إمكانية الوصول: غير مفعّلة"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (uiState.isAccessibilityEnabled) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Text(
                    text = "تُلتقط الشاشة بضغطة واحدة دون نافذة مشاركة الشاشة ودون قراءة أي عناصر واجهة.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onOpenAccessibilitySettings,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("settings_open_accessibility_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccessibilityNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (uiState.isAccessibilityEnabled) "إدارة" else "تفعيل",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun KnowledgeTabContent(
    uiState: MainUiState,
    manualTopicInput: String,
    onManualTopicChange: (String) -> Unit,
    onImportGuideClick: () -> Unit,
    onClearGuideClick: () -> Unit,
    onImportLexiconClick: () -> Unit,
    onDeleteLexiconClick: () -> Unit,
    onOpenKnowledgeMemory: () -> Unit,
) {
    val importedTopics = remember(uiState.learnedTopics) {
        uiState.learnedTopics.filter { it.fromFile }
    }
    val countFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    SectionHeader("دليل التخصيص المخصّص (JSON)")

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (uiState.importedFileName.isNotBlank()) {
                    "الحزمة النشطة: ${uiState.activeGuideLabel} (${importedTopics.size} نوع)"
                } else {
                    "الوضع العام (بدون حزمة أسئلة مخصّصة)"
                },
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onImportGuideClick,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_import_guide_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "استيراد دليل",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }

                if (uiState.importedFileName.isNotBlank() || uiState.learnedTopics.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearGuideClick,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_clear_guide_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "مسح الدليل",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                    }
                }
            }

            val selectableTopics = remember(uiState.learnedTopics) {
                uiState.learnedTopics.map { it.name }.distinct()
            }
            if (selectableTopics.isNotEmpty()) {
                Text(
                    text = "تحديد النوع النشط",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        TopicChoiceChip(
                            label = "تلقائي",
                            selected = manualTopicInput == PreferencesSnapshot.MODE_AUTO,
                            onClick = { onManualTopicChange(PreferencesSnapshot.MODE_AUTO) },
                        )
                    }
                    items(selectableTopics) { topicName ->
                        TopicChoiceChip(
                            label = topicName,
                            selected = manualTopicInput == topicName,
                            onClick = { onManualTopicChange(topicName) },
                        )
                    }
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    SectionHeader("المعجم العربي المحلي (.db)")

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (uiState.lexiconStatus.isLoaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lexicon_status_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = if (uiState.lexiconStatus.isLoaded) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = if (uiState.lexiconStatus.isLoaded) {
                        "متصل: ${uiState.lexiconStatus.fileName} (${countFmt.format(uiState.lexiconStatus.wordCount)} كلمة)"
                    } else {
                        "غير محمّل (اختياري)"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (uiState.lexiconStatus.isLoaded) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            Text(
                text = "يدعم ملفات SQLite (.db) بجدول words المفهرس للتطابق الحرفي السريع (< 5 مللي ثانية)، ويختار الذكاء أدق كلمة ويضع الباقي كبدائل.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onImportLexiconClick,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("import_lexicon_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "استيراد معجم (.db)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }

                if (uiState.lexiconStatus.isLoaded) {
                    OutlinedButton(
                        onClick = onDeleteLexiconClick,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("delete_lexicon_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "حذف المعجم",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "حذف",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    SectionHeader("ذاكرة التعلّم الذاتي")

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "الأمثلة المحفوظة: ${uiState.learnedExamples.size}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "تصدير واستيراد الذاكرة وتعديلها (دون تضمين مفاتيح API)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onOpenKnowledgeMemory,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("settings_open_memory_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoStories,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "فتح الذاكرة",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DisplaySystemTabContent(
    uiState: MainUiState,
    removeHamzaInput: Boolean,
    pillScaleInput: Float,
    pillAlphaInput: Float,
    onRemoveHamzaChange: (Boolean) -> Unit,
    onPillScaleChange: (Float) -> Unit,
    onPillAlphaChange: (Float) -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCopyCrashLog: (String) -> Unit,
    onClearCrashLog: () -> Unit,
) {
    SectionHeader("تنسيق النص العربي")

    SettingsToggleRow(
        title = if (removeHamzaInput) "الكتابة بدون همزات (مفعّل)" else "الكتابة مع همزات (مفعّل)",
        subtitle = "تحويل أ إ آ ٱ ← ا تلقائياً في الإجابة والنسخ",
        checked = removeHamzaInput,
        testTag = "settings_hamza_switch",
        onCheckedChange = onRemoveHamzaChange,
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    SectionHeader("الكبسولة العائمة")

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "حجم الأيقونة العائمة",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${(pillScaleInput * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = pillScaleInput,
                onValueChange = onPillScaleChange,
                valueRange = 0.75f..1.35f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.testTag("pill_scale_slider"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "شفافية الأيقونة العائمة",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${(pillAlphaInput * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = pillAlphaInput,
                onValueChange = onPillAlphaChange,
                valueRange = 0.40f..1.00f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.testTag("pill_alpha_slider"),
            )
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    SectionHeader("تجاوز الإعدادات المقيدة (Android 13+)")

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("restricted_settings_guide_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "خطوات تفعيل إمكانية الوصول بعد تثبيت APK",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "1. اضغط «معلومات التطبيق» بالأسفل.\n" +
                    "2. افتح القائمة ثلاثية النقاط ⋮ في الزاوية العليا واختر «السماح بالإعدادات المقيدة».\n" +
                    "3. افتح «إمكانية الوصول» وفعّل خدمة «استراق».",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenAppInfoSettings,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_app_info_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AppSettingsAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "معلومات التطبيق",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onOpenAccessibilitySettings,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_accessibility_guide_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccessibilityNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "إمكانية الوصول",
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    SectionHeader("مسجّل الأعطال الداخلي")

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("crash_log_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.BugReport,
                    contentDescription = null,
                    tint = if (uiState.lastCrashLog.isNotBlank()) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = if (uiState.lastCrashLog.isNotBlank()) "آخر خطأ مسجّل (last_crash.txt)" else "سجل الأعطال نظيف ✓",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (uiState.lastCrashLog.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = uiState.lastCrashLog.take(1500),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(10.dp)
                            .horizontalScroll(rememberScrollState()),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onCopyCrashLog(uiState.lastCrashLog) },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_crash_log_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("نسخ السجل", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onClearCrashLog,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("clear_crash_log_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مسح", color = MaterialTheme.colorScheme.error, maxLines = 1)
                    }
                }
            } else {
                Text(
                    text = "لا توجد أعطال مسجّلة حتى الآن. يتم حفظ أي خطأ تلقائياً هنا لسهولة التشخيص.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}

@Composable
private fun TopicChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.height(48.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
