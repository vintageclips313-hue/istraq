package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AppSettingsAlt
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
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
import com.example.domain.model.SessionState
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.sync.SyncPreferences
import com.example.domain.sync.SyncUiState
import com.example.ui.components.AccountSyncAndDiagnosticsSection
import com.example.ui.components.IstraqCard
import com.example.ui.components.IstraqFeedbackBanner
import com.example.ui.components.IstraqIconBadge
import com.example.ui.components.IstraqPrimaryButton
import com.example.ui.components.IstraqProviderSummaryCard
import com.example.ui.components.IstraqSecondaryButton
import com.example.ui.components.IstraqSectionHeader
import com.example.ui.components.IstraqStatusPill
import com.example.ui.components.IstraqToggleRow
import com.example.ui.components.IstraqTone
import com.example.ui.components.IstraqTrustNote
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqSpacing
import com.example.ui.theme.IstraqTheme
import com.example.ui.theme.OverlayColors
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsTab(val labelAr: String) {
    AI("الذكاء الاصطناعي"),
    LANGUAGE_FILES("اللغة والملفات"),
    VOICE_CAPSULE("الصوت والكبسولة"),
    DIAGNOSTICS_MEMORY("الحساب والتشخيص"),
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
    accountBackendLabel: String = "غير متصل بخادم حسابات",
    accountSessionState: SessionState = SessionState.SignedOut,
    isGoogleSignInAvailable: Boolean = false,
    isAccountBusy: Boolean = false,
    accountActionMessage: String? = null,
    requiresReauthForDelete: Boolean = false,
    syncPreferences: SyncPreferences = SyncPreferences(),
    syncUiState: SyncUiState = SyncUiState(),
    onUpdateSyncPreferences: (SyncPreferences) -> Unit = {},
    onSyncNow: () -> Unit = {},
    onRestoreFromCloud: () -> Unit = {},
    onSignInWithGoogle: () -> Unit = {},
    onSignOutAccount: () -> Unit = {},
    onDeleteAccountAndAllData: () -> Unit = {},
    onReauthAndDeleteAccount: () -> Unit = {},
    onDeleteAllLocalData: () -> Unit = {},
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
    initialTabIndex: Int = 0,
    isDarkTheme: Boolean = true,
    onToggleTheme: (() -> Unit)? = null,
) {
    BackHandler(onBack = onBack)
    val c = IstraqTheme.colors
    val scope = rememberCoroutineScope()
    val countFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    var activeTabIndex by rememberSaveable(initialTabIndex) {
        mutableIntStateOf(initialTabIndex.coerceIn(0, SettingsTab.entries.lastIndex))
    }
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
            containerColor = c.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = c.surface,
                            titleContentColor = c.textPrimary,
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("settings_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "رجوع",
                                    tint = c.gold,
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
                        actions = {
                            if (onToggleTheme != null) {
                                IconButton(
                                    onClick = onToggleTheme,
                                    modifier = Modifier.testTag("settings_theme_toggle_button"),
                                ) {
                                    Icon(
                                        imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                        contentDescription = if (isDarkTheme) "الوضع النهاري" else "الوضع الليلي",
                                        tint = c.textSecondary,
                                    )
                                }
                            }
                        },
                    )
                    ScrollableTabRow(
                        selectedTabIndex = activeTabIndex,
                        containerColor = c.surface,
                        contentColor = c.gold,
                        edgePadding = 12.dp,
                        indicator = { tabPositions ->
                            if (activeTabIndex in tabPositions.indices) {
                                SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[activeTabIndex]),
                                    color = c.gold,
                                )
                            }
                        },
                        divider = { HorizontalDivider(color = c.hairline) },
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
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) c.gold else c.textSecondary,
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
                    color = c.surface,
                    border = BorderStroke(1.dp, c.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = IstraqSpacing.screenHorizontal, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        IstraqPrimaryButton(
                            text = "حفظ الإعدادات",
                            height = 52.dp,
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
                                .widthIn(max = IstraqSpacing.maxContentWidth)
                                .testTag("save_settings_button"),
                        )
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
                        .widthIn(max = IstraqSpacing.maxContentWidth)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = IstraqSpacing.screenHorizontal, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AnimatedContent(
                        targetState = SettingsTab.entries[activeTabIndex],
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "settings_tab_transition",
                    ) { activeTab ->
                        when (activeTab) {
                            SettingsTab.AI -> AiProviderSettingsTab(
                                uiState = uiState,
                                selectedTier = selectedTier,
                                selectedProvider = selectedProvider,
                                apiKeyInput = apiKeyInput,
                                customBaseUrlInput = customBaseUrlInput,
                                modelInput = modelInput,
                                showKey = showKey,
                                availableModelChoices = availableModelChoices,
                                isFetchingModels = isFetchingModels,
                                connectionTestState = connectionTestState,
                                thinkingModeInput = thinkingModeInput,
                                useGoogleSearchInput = useGoogleSearchInput,
                                onSelectTier = { selectedTier = it },
                                onSelectProvider = { provider ->
                                    selectedProvider = provider
                                    apiKeyInput = uiState.providerApiKeys[provider].orEmpty()
                                    modelInput = uiState.providerModels[provider]
                                        ?.ifBlank { provider.defaultModel }
                                        ?: provider.defaultModel
                                    onProviderChanged()
                                },
                                onCustomBaseUrlChange = { customBaseUrlInput = it },
                                onApiKeyChange = { apiKeyInput = it },
                                onToggleShowKey = { showKey = !showKey },
                                onPasteKey = {
                                    val pasted = onReadClipboard().trim()
                                    if (pasted.isNotEmpty()) {
                                        apiKeyInput = pasted
                                        scope.launch { snackbarHostState.showSnackbar("تم اللصق") }
                                    } else {
                                        scope.launch { snackbarHostState.showSnackbar("الحافظة فارغة") }
                                    }
                                },
                                onOpenAiStudioKeyPage = onOpenAiStudioKeyPage,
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
                                onUseGoogleSearchChange = { useGoogleSearchInput = it },
                            )

                            SettingsTab.LANGUAGE_FILES -> LanguageFilesSettingsTab(
                                uiState = uiState,
                                importedTopicsCount = importedTopicsCount,
                                removeHamzaInput = removeHamzaInput,
                                riddlesModeInput = riddlesModeInput,
                                useLocalOcrInput = useLocalOcrInput,
                                manualTopicInput = manualTopicInput,
                                countFmt = countFmt,
                                onRemoveHamzaChange = { removeHamzaInput = it },
                                onRiddlesModeChange = { riddlesModeInput = it },
                                onUseLocalOcrChange = { useLocalOcrInput = it },
                                onManualTopicChange = { manualTopicInput = it },
                                onImportGuideClick = onImportGuideClick,
                                onClearGuideClick = {
                                    manualTopicInput = PreferencesSnapshot.MODE_AUTO
                                    onClearGuideClick()
                                },
                                onImportLexiconClick = onImportLexiconClick,
                                onDeleteLexiconClick = onDeleteLexiconClick,
                                onImportTessDataClick = onImportTessDataClick,
                            )

                            SettingsTab.VOICE_CAPSULE -> VoiceCapsuleSettingsTab(
                                uiState = uiState,
                                voiceModeInput = voiceModeInput,
                                screenCaptureModeInput = screenCaptureModeInput,
                                showScreenshotInput = showScreenshotInput,
                                pillScaleInput = pillScaleInput,
                                pillAlphaInput = pillAlphaInput,
                                autoStopInput = autoStopInput,
                                isDarkTheme = isDarkTheme,
                                onVoiceModeChange = { voiceModeInput = it },
                                onScreenCaptureModeChange = { screenCaptureModeInput = it },
                                onShowScreenshotChange = { showScreenshotInput = it },
                                onPillScaleChange = { pillScaleInput = it },
                                onPillAlphaChange = { pillAlphaInput = it },
                                onAutoStopChange = { autoStopInput = it },
                                onToggleTheme = onToggleTheme,
                                onOpenAppInfoSettings = onOpenAppInfoSettings,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            )

                            SettingsTab.DIAGNOSTICS_MEMORY -> AccountSyncAndDiagnosticsSection(
                                learnedExamplesCount = uiState.learnedExamples.size,
                                lastCrashLog = uiState.lastCrashLog,
                                accountBackendLabel = accountBackendLabel,
                                accountSessionState = accountSessionState,
                                isGoogleSignInAvailable = isGoogleSignInAvailable,
                                isAccountBusy = isAccountBusy,
                                accountActionMessage = accountActionMessage,
                                requiresReauthForDelete = requiresReauthForDelete,
                                syncPreferences = syncPreferences,
                                syncUiState = syncUiState,
                                onOpenKnowledgeMemory = onOpenKnowledgeMemory,
                                onCopyCrashLog = onCopyCrashLog,
                                onClearCrashLog = onClearCrashLog,
                                onUpdateSyncPreferences = onUpdateSyncPreferences,
                                onSyncNow = onSyncNow,
                                onRestoreFromCloud = onRestoreFromCloud,
                                onSignInWithGoogle = onSignInWithGoogle,
                                onSignOutAccount = onSignOutAccount,
                                onDeleteAccountAndAllData = onDeleteAccountAndAllData,
                                onReauthAndDeleteAccount = onReauthAndDeleteAccount,
                                onDeleteAllLocalData = onDeleteAllLocalData,
                                onReplayOnboarding = onReplayOnboarding,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderSettingsTab(
    uiState: MainUiState,
    selectedTier: ProviderTier,
    selectedProvider: AiProvider,
    apiKeyInput: String,
    customBaseUrlInput: String,
    modelInput: String,
    showKey: Boolean,
    availableModelChoices: List<String>,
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
                            text = "مقترح: Gemini المجاني",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = c.gold,
                        )
                        Text(
                            text = "الأنسب للصوت المباشر، الصور، والبحث",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    IstraqSecondaryButton(
                        text = "احصل على مفتاح",
                        icon = Icons.Outlined.OpenInBrowser,
                        onClick = onOpenAiStudioKeyPage,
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

        IstraqProviderSummaryCard(provider = selectedProvider)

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

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(availableModelChoices) { candidateModel ->
                    SettingsChoiceChip(
                        label = candidateModel,
                        selected = modelInput.trim() == candidateModel,
                        onClick = { onModelChange(candidateModel) },
                    )
                }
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

@Composable
private fun LanguageFilesSettingsTab(
    uiState: MainUiState,
    importedTopicsCount: Int,
    removeHamzaInput: Boolean,
    riddlesModeInput: Boolean,
    useLocalOcrInput: Boolean,
    manualTopicInput: String,
    countFmt: NumberFormat,
    onRemoveHamzaChange: (Boolean) -> Unit,
    onRiddlesModeChange: (Boolean) -> Unit,
    onUseLocalOcrChange: (Boolean) -> Unit,
    onManualTopicChange: (String) -> Unit,
    onImportGuideClick: () -> Unit,
    onClearGuideClick: () -> Unit,
    onImportLexiconClick: () -> Unit,
    onDeleteLexiconClick: () -> Unit,
    onImportTessDataClick: () -> Unit,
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
            subtitle = if (riddlesModeInput) "مفعّل — يرسل تخصيصاً دقيقاً عند مطابقة نوع اللغز" else "معطّل افتراضياً للاستخدام العام",
            checked = riddlesModeInput,
            testTag = "settings_riddles_mode_switch",
            icon = Icons.Outlined.Extension,
            onCheckedChange = onRiddlesModeChange,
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

        // Arabic Lexicon
        IstraqSectionHeader(
            title = "المعجم العربي المحلي (.db)",
            icon = Icons.AutoMirrored.Outlined.MenuBook,
        )

        IstraqCard(
            borderColor = if (uiState.lexiconStatus.isLoaded) c.successBorder else c.hairline,
            modifier = Modifier.testTag("lexicon_status_card"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (uiState.lexiconStatus.isLoaded) {
                        "${uiState.lexiconStatus.fileName} (${countFmt.format(uiState.lexiconStatus.wordCount)})"
                    } else {
                        "المعجم المدمج (${uiState.lexiconStatus.bundledEntryCount} مدخل)"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (uiState.lexiconStatus.isLoaded) c.success else c.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IstraqStatusPill(
                    label = if (uiState.lexiconStatus.isLoaded) "خارجي" else "مدمج",
                    tone = if (uiState.lexiconStatus.isLoaded) IstraqTone.SUCCESS else IstraqTone.GOLD,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IstraqSecondaryButton(
                    text = "استيراد .db",
                    icon = Icons.Outlined.UploadFile,
                    onClick = onImportLexiconClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_lexicon_button"),
                )
                if (uiState.lexiconStatus.isLoaded) {
                    IstraqSecondaryButton(
                        text = "حذف",
                        icon = Icons.Outlined.DeleteOutline,
                        tone = IstraqTone.ERROR,
                        onClick = onDeleteLexiconClick,
                        modifier = Modifier.testTag("delete_lexicon_button"),
                    )
                }
            }
        }

        // Local OCR
        IstraqSectionHeader(
            title = "قراءة النصوص والصور (OCR)",
            icon = Icons.Outlined.DocumentScanner,
        )

        IstraqToggleRow(
            title = "استخراج نص الصورة محلياً أولاً",
            subtitle = if (uiState.tessOcrReady) "ara.traineddata جاهز — يُرسل النص فقط" else "يتطلب ara.traineddata، وإلا تُرسل الصورة مباشرة",
            checked = useLocalOcrInput,
            testTag = "settings_local_ocr_switch",
            icon = Icons.Outlined.DocumentScanner,
            onCheckedChange = onUseLocalOcrChange,
        )

        IstraqSecondaryButton(
            text = if (uiState.tessOcrReady) "تحديث ملف ara.traineddata" else "استيراد ملف ara.traineddata",
            icon = Icons.Outlined.DocumentScanner,
            tone = IstraqTone.NEUTRAL,
            onClick = onImportTessDataClick,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("import_tessdata_button"),
        )
    }
}

@Composable
private fun VoiceCapsuleSettingsTab(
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
    onOpenAccessibilitySettings: () -> Unit,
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
                                text = if (isDarkTheme) "الوضع الليلي (Obsidian)" else "الوضع النهاري (Ivory)",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = c.textPrimary,
                            )
                            Text(
                                text = "تبديل فوري بين المظهر الداكن والفاتح",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                            )
                        }
                    }
                    IstraqSecondaryButton(
                        text = if (isDarkTheme) "نهاري" else "ليلي",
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

        // Accessibility Card
        IstraqCard(
            borderColor = if (uiState.isAccessibilityEnabled) c.successBorder else c.goldBorder,
            modifier = Modifier.testTag("restricted_settings_guide_card"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IstraqIconBadge(
                    icon = Icons.Outlined.Security,
                    tone = if (uiState.isAccessibilityEnabled) IstraqTone.SUCCESS else IstraqTone.GOLD,
                    size = 38.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (uiState.isAccessibilityEnabled) "إمكانية الوصول مفعّلة" else "إمكانية الوصول غير مفعّلة",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (uiState.isAccessibilityEnabled) c.success else c.gold,
                    )
                    Text(
                        text = "Android 13+: معلومات التطبيق ← ⋮ ← السماح بالإعدادات المقيدة ← إمكانية الوصول ← استراق.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IstraqSecondaryButton(
                    text = "معلومات التطبيق",
                    icon = Icons.Outlined.AppSettingsAlt,
                    onClick = onOpenAppInfoSettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_app_info_button"),
                )
                IstraqSecondaryButton(
                    text = "إمكانية الوصول",
                    icon = Icons.Outlined.AccessibilityNew,
                    tone = IstraqTone.SUCCESS,
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_open_accessibility_button"),
                )
            }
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
                    color = androidx.compose.ui.graphics.Color(OverlayColors.OBSIDIAN_PILL_BG),
                    border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(OverlayColors.GOLD_STROKE_SOFT)),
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
                                .background(androidx.compose.ui.graphics.Color(OverlayColors.GOLD_PRIMARY)),
                        )
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = null,
                            tint = androidx.compose.ui.graphics.Color(OverlayColors.TEXT_PRIMARY),
                            modifier = Modifier.size(18.dp),
                        )
                        if (showScreenshotInput) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(18.dp)
                                    .background(androidx.compose.ui.graphics.Color(OverlayColors.GOLD_STROKE_SOFT)),
                            )
                            Icon(
                                imageVector = Icons.Outlined.PhotoCamera,
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color(OverlayColors.GOLD_PRIMARY),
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
