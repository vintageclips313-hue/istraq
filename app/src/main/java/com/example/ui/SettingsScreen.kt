package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.OpenInBrowser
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
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.domain.model.ProviderTier
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsTab(val labelAr: String) {
    AI("الذكاء الاصطناعي"),
    LANGUAGE_FILES("اللغة والملفات"),
    VOICE_CAPSULE("الصوت والكبسولة"),
    DIAGNOSTICS_MEMORY("التشخيص والذاكرة"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    onImportTessDataClick: () -> Unit,
    onOpenKnowledgeMemory: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onCopyCrashLog: (String) -> Unit,
    onClearCrashLog: () -> Unit,
    onOpenAiStudioKeyPage: () -> Unit,
    onReadClipboard: () -> String,
    onFetchModels: (AiProvider, String, String) -> Unit,
    onTestConnection: (AiProvider, String, String, String) -> Unit,
    onProviderChanged: () -> Unit,
    onSave: (
        providerTier: ProviderTier,
        provider: AiProvider,
        apiKey: String,
        modelName: String,
        customBaseUrl: String,
        voiceInputMode: VoiceInputMode,
        screenCaptureMode: ScreenCaptureMode,
        showScreenshotInPill: Boolean,
        pillScale: Float,
        pillAlpha: Float,
        removeHamza: Boolean,
        riddlesModeEnabled: Boolean,
        useGoogleSearch: Boolean,
        useLocalOcrForImages: Boolean,
        thinkingMode: ThinkingMode,
        autoStopOnSilence: Boolean,
        manualTopic: String,
    ) -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val countFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    var activeTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedTier by remember(uiState.providerTier) { mutableStateOf(uiState.providerTier) }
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
    var screenCaptureModeInput by remember(uiState.screenCaptureMode) { mutableStateOf(uiState.screenCaptureMode) }
    var showScreenshotInput by remember(uiState.showScreenshotInPill) { mutableStateOf(uiState.showScreenshotInPill) }
    var pillScaleInput by remember(uiState.pillScale) { mutableFloatStateOf(uiState.pillScale) }
    var pillAlphaInput by remember(uiState.pillAlpha) { mutableFloatStateOf(uiState.pillAlpha) }
    var removeHamzaInput by remember(uiState.removeHamza) { mutableStateOf(uiState.removeHamza) }
    var riddlesModeInput by remember(uiState.riddlesModeEnabled) { mutableStateOf(uiState.riddlesModeEnabled) }
    var useGoogleSearchInput by remember(uiState.useGoogleSearch) { mutableStateOf(uiState.useGoogleSearch) }
    var useLocalOcrInput by remember(uiState.useLocalOcrForImages) { mutableStateOf(uiState.useLocalOcrForImages) }
    var thinkingModeInput by remember(uiState.thinkingMode) { mutableStateOf(uiState.thinkingMode) }
    var autoStopInput by remember(uiState.autoStopOnSilence) { mutableStateOf(uiState.autoStopOnSilence) }
    var manualTopicInput by remember(uiState.manualTopic) { mutableStateOf(uiState.manualTopic) }
    var showKey by remember { mutableStateOf(false) }

    val availableModelChoices = remember(selectedProvider, fetchedModels) {
        val base = if (fetchedModels.isNotEmpty()) fetchedModels else selectedProvider.suggestedModels
        (base + selectedProvider.suggestedModels).distinct()
    }
    val importedTopicsCount = remember(uiState.learnedTopics) {
        uiState.learnedTopics.count { it.fromFile }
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
                                text = "الإعدادات",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                    ScrollableTabRow(
                        selectedTabIndex = activeTabIndex,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                        edgePadding = 12.dp,
                        indicator = { tabPositions ->
                            if (activeTabIndex in tabPositions.indices) {
                                SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[activeTabIndex]),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline) },
                    ) {
                        SettingsTab.entries.forEachIndexed { idx, tab ->
                            val selected = activeTabIndex == idx
                            Tab(
                                selected = selected,
                                onClick = { activeTabIndex = idx },
                                modifier = Modifier.testTag("settings_tab_${tab.name.lowercase()}"),
                                text = {
                                    Text(
                                        text = tab.labelAr,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }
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
                                    selectedTier,
                                    selectedProvider,
                                    apiKeyInput.trim(),
                                    cleanModel,
                                    customBaseUrlInput.trim(),
                                    voiceModeInput,
                                    screenCaptureModeInput,
                                    showScreenshotInput,
                                    pillScaleInput,
                                    pillAlphaInput,
                                    removeHamzaInput,
                                    riddlesModeInput,
                                    useGoogleSearchInput,
                                    useLocalOcrInput,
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
                                text = "حفظ",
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
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when (SettingsTab.entries[activeTabIndex]) {
                        SettingsTab.AI -> {
                            // 1. Free / Paid Tier Toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProviderTier.entries.forEach { tier ->
                                    val selected = selectedTier == tier
                                    Surface(
                                        onClick = { selectedTier = tier },
                                        shape = MaterialTheme.shapes.small,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("settings_tier_${tier.prefValue.lowercase()}"),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = tier.labelAr,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }

                            if (selectedTier == ProviderTier.FREE) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "مقترح: Gemini",
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        OutlinedButton(
                                            onClick = onOpenAiStudioKeyPage,
                                            shape = MaterialTheme.shapes.small,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("settings_open_aistudio_button"),
                                        ) {
                                            Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("احصل على مفتاح", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }

                            // 2. Provider Selector (all shown with free badge when Free tier is active)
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
                                        onClick = {
                                            selectedProvider = provider
                                            apiKeyInput = uiState.providerApiKeys[provider].orEmpty()
                                            modelInput = uiState.providerModels[provider]
                                                ?.ifBlank { provider.defaultModel }
                                                ?: provider.defaultModel
                                            onProviderChanged()
                                        },
                                    )
                                }
                            }

                            // 3. Key & Custom Base URL
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (selectedProvider == AiProvider.CUSTOM) {
                                        OutlinedTextField(
                                            value = customBaseUrlInput,
                                            onValueChange = { customBaseUrlInput = it },
                                            label = { Text("Base URL") },
                                            placeholder = { Text("https://example.com/v1") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("custom_base_url_input"),
                                        )
                                    }

                                    OutlinedTextField(
                                        value = apiKeyInput,
                                        onValueChange = { apiKeyInput = it },
                                        label = { Text("مفتاح ${selectedProvider.displayNameAr}") },
                                        placeholder = { Text(if (selectedProvider == AiProvider.GEMINI) "AIza..." else "API Key") },
                                        singleLine = true,
                                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showKey = !showKey }) {
                                                Icon(
                                                    imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                    contentDescription = if (showKey) "إخفاء" else "إظهار",
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("api_key_input"),
                                    )

                                    OutlinedButton(
                                        onClick = {
                                            val pasted = onReadClipboard().trim()
                                            if (pasted.isNotEmpty()) {
                                                apiKeyInput = pasted
                                                scope.launch { snackbarHostState.showSnackbar("تم اللصق") }
                                            } else {
                                                scope.launch { snackbarHostState.showSnackbar("الحافظة فارغة") }
                                            }
                                        },
                                        shape = MaterialTheme.shapes.small,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("settings_paste_key_button"),
                                    ) {
                                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("لصق", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }

                            // 4. Model & Test Connection
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = modelInput,
                                    onValueChange = { modelInput = it },
                                    label = { Text("النموذج") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("model_name_input"),
                                )
                                if (selectedProvider.supportsModelsFetch) {
                                    OutlinedButton(
                                        onClick = { onFetchModels(selectedProvider, apiKeyInput, customBaseUrlInput) },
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
                                                contentDescription = "تحديث النماذج",
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(availableModelChoices) { candidateModel ->
                                    SettingsChoiceChip(
                                        label = candidateModel,
                                        selected = modelInput.trim() == candidateModel,
                                        onClick = { modelInput = candidateModel },
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onTestConnection(
                                            selectedProvider,
                                            apiKeyInput,
                                            modelInput.ifBlank { selectedProvider.defaultModel },
                                            customBaseUrlInput,
                                        )
                                    },
                                    enabled = connectionTestState !is ConnectionTestUiState.Testing,
                                    shape = MaterialTheme.shapes.small,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("test_connection_button"),
                                ) {
                                    if (connectionTestState is ConnectionTestUiState.Testing) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text("اختبار الاتصال", style = MaterialTheme.typography.labelLarge, maxLines = 1)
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

                            // 5. Thinking Mode & Google Search
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            SettingsSectionHeader("التفكير والبحث")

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
                                        onClick = { thinkingModeInput = mode },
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
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                                        ) {
                                            Text(
                                                text = titlePart,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = subPart,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }

                            if (selectedProvider.supportsWebSearch) {
                                SettingsToggleCard(
                                    title = "بحث Google المباشر",
                                    subtitle = "يتحقق من المعاني والمعلومات مع Gemini",
                                    checked = useGoogleSearchInput,
                                    testTag = "settings_google_search_switch",
                                    onCheckedChange = { useGoogleSearchInput = it },
                                )
                            }
                        }

                        SettingsTab.LANGUAGE_FILES -> {
                            SettingsToggleCard(
                                title = if (removeHamzaInput) "بدون همزات (أ إ آ ٱ ← ا)" else "مع همزات",
                                subtitle = "توحيد شكل الألف في الإجابات والنسخ",
                                checked = removeHamzaInput,
                                testTag = "settings_hamza_switch",
                                onCheckedChange = { removeHamzaInput = it },
                            )

                            // Optional Riddles JSON Mode — OFF by default, placed ONLY here
                            SettingsToggleCard(
                                title = "وضع الألغاز",
                                subtitle = if (riddlesModeInput) "مفعّل — يطبّق قواعد الألغاز عند التطابق" else "معطّل افتراضياً",
                                checked = riddlesModeInput,
                                testTag = "settings_riddles_mode_switch",
                                onCheckedChange = { riddlesModeInput = it },
                            )

                            // JSON Guide Pack
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            SettingsSectionHeader("ملف الدليل (JSON)")

                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = if (uiState.importedFileName.isNotBlank()) {
                                            "النشط: ${uiState.activeGuideLabel} ($importedTopicsCount نوع)"
                                        } else {
                                            "الوضع العام"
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
                                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("استيراد JSON", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                        }
                                        if (uiState.importedFileName.isNotBlank() || uiState.learnedTopics.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = {
                                                    manualTopicInput = PreferencesSnapshot.MODE_AUTO
                                                    onClearGuideClick()
                                                },
                                                shape = MaterialTheme.shapes.small,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("settings_clear_guide_button"),
                                            ) {
                                                Icon(
                                                    Icons.Outlined.DeleteOutline,
                                                    contentDescription = "مسح",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("مسح", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }

                            val selectableTopics = remember(uiState.learnedTopics) {
                                uiState.learnedTopics.map { it.name }.distinct()
                            }
                            if (selectableTopics.isNotEmpty()) {
                                SettingsSectionHeader("تثبيت التصنيف")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item {
                                        SettingsChoiceChip(
                                            label = "تلقائي",
                                            selected = manualTopicInput == PreferencesSnapshot.MODE_AUTO,
                                            onClick = { manualTopicInput = PreferencesSnapshot.MODE_AUTO },
                                        )
                                    }
                                    items(selectableTopics) { topicName ->
                                        SettingsChoiceChip(
                                            label = topicName,
                                            selected = manualTopicInput == topicName,
                                            onClick = { manualTopicInput = topicName },
                                        )
                                    }
                                }
                            }

                            // Lexicon (.db)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            SettingsSectionHeader("المعجم العربي")

                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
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
                                            Icons.Outlined.MenuBook,
                                            contentDescription = null,
                                            tint = if (uiState.lexiconStatus.isLoaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = if (uiState.lexiconStatus.isLoaded) {
                                                "${uiState.lexiconStatus.fileName} (${countFmt.format(uiState.lexiconStatus.wordCount)})"
                                            } else {
                                                "المدمج نشط (${uiState.lexiconStatus.bundledEntryCount} مدخل)"
                                            },
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (uiState.lexiconStatus.isLoaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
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
                                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("استيراد .db", style = MaterialTheme.typography.labelLarge, maxLines = 1)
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
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("حذف", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }

                            // Local OCR (ara.traineddata)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            SettingsSectionHeader("قراءة النصوص (OCR)")

                            SettingsToggleCard(
                                title = "OCR محلي للصور أولاً",
                                subtitle = if (uiState.tessOcrReady) "ara.traineddata جاهز ✓" else "يتطلب ara.traineddata",
                                checked = useLocalOcrInput,
                                testTag = "settings_local_ocr_switch",
                                onCheckedChange = { useLocalOcrInput = it },
                            )

                            OutlinedButton(
                                onClick = onImportTessDataClick,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("import_tessdata_button"),
                            ) {
                                Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (uiState.tessOcrReady) "تحديث ara.traineddata" else "استيراد ara.traineddata",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }

                        SettingsTab.VOICE_CAPSULE -> {
                            SettingsSectionHeader("الصوت والتفريغ")

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                VoiceInputMode.entries.forEach { mode ->
                                    val selected = voiceModeInput == mode
                                    Surface(
                                        onClick = { voiceModeInput = mode },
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
                                        Text(
                                            text = mode.labelAr,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                        )
                                    }
                                }
                            }

                            val whisperActive = uiState.providerApiKeys[AiProvider.GROQ]?.isNotBlank() == true ||
                                uiState.providerApiKeys[AiProvider.OPENAI]?.isNotBlank() == true
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = buildString {
                                        append(if (uiState.voskReady) "Vosk العربي جاهز ✓" else "STT أندرويد الفوري جاهز")
                                        if (whisperActive) append(" • Whisper جاهز")
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (uiState.voskReady || whisperActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }

                            SettingsToggleCard(
                                title = "إيقاف تلقائي عند الصمت",
                                subtitle = "VAD (~1.5 ث)",
                                checked = autoStopInput,
                                testTag = "settings_vad_switch",
                                onCheckedChange = { autoStopInput = it },
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            SettingsSectionHeader("التقاط الشاشة والكبسولة")

                            SettingsToggleCard(
                                title = "زر لقطة الشاشة في الكبسولة",
                                subtitle = "يقسم الكبسولة إلى ميكروفون ولقطة شاشة",
                                checked = showScreenshotInput,
                                testTag = "settings_screenshot_pill_switch",
                                onCheckedChange = { showScreenshotInput = it },
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ScreenCaptureMode.entries.forEach { mode ->
                                    val selected = screenCaptureModeInput == mode
                                    Surface(
                                        onClick = { screenCaptureModeInput = mode },
                                        shape = MaterialTheme.shapes.small,
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("capture_mode_${mode.prefValue.lowercase()}"),
                                    ) {
                                        Text(
                                            text = mode.labelAr,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                        )
                                    }
                                }
                            }

                            // Accessibility status + restricted settings guide
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (uiState.isAccessibilityEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                                ),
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
                                            Icons.Outlined.Security,
                                            contentDescription = null,
                                            tint = if (uiState.isAccessibilityEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = if (uiState.isAccessibilityEnabled) {
                                                "تسهيل الوصول: مفعّل ✓"
                                            } else {
                                                "تسهيل الوصول: غير مفعّل"
                                            },
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                            color = if (uiState.isAccessibilityEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Text(
                                        text = "Android 13+: معلومات التطبيق ← ⋮ ← السماح بالإعدادات المقيدة ← إمكانية الوصول ← استراق.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                            Icon(Icons.Outlined.AppSettingsAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("معلومات التطبيق", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        OutlinedButton(
                                            onClick = onOpenAccessibilitySettings,
                                            shape = MaterialTheme.shapes.small,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("settings_open_accessibility_button"),
                                        ) {
                                            Icon(Icons.Outlined.AccessibilityNew, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("إمكانية الوصول", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }

                            // Pill Size & Alpha Sliders
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("حجم الكبسولة", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                                        Text(
                                            "${(pillScaleInput * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Slider(
                                        value = pillScaleInput,
                                        onValueChange = { pillScaleInput = it },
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
                                        Text("شفافية الكبسولة", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                                        Text(
                                            "${(pillAlphaInput * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Slider(
                                        value = pillAlphaInput,
                                        onValueChange = { pillAlphaInput = it },
                                        valueRange = 0.40f..1.00f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.primary,
                                            activeTrackColor = MaterialTheme.colorScheme.primary,
                                        ),
                                        modifier = Modifier.testTag("pill_alpha_slider"),
                                    )
                                }
                            }
                        }

                        SettingsTab.DIAGNOSTICS_MEMORY -> {
                            SettingsSectionHeader("ذاكرة التعلّم")

                            OutlinedButton(
                                onClick = onOpenKnowledgeMemory,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("settings_open_memory_button"),
                            ) {
                                Icon(Icons.Outlined.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "فتح الذاكرة (${uiState.learnedExamples.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            SettingsSectionHeader("سجل الأعطال والمحاولات")

                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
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
                                            Icons.Outlined.BugReport,
                                            contentDescription = null,
                                            tint = if (uiState.lastCrashLog.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = if (uiState.lastCrashLog.isNotBlank()) "السجل متوفر" else "السجل نظيف ✓",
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
                                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("نسخ", style = MaterialTheme.typography.labelLarge)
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
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("مسح", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            OutlinedButton(
                                onClick = onReplayOnboarding,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_replay_onboarding_button"),
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "إعادة الدليل الإرشادي",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            }
        }
    }
}
