package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProvider
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.SessionState
import com.example.domain.model.SettingsDraft
import com.example.domain.sync.SyncPreferences
import com.example.domain.sync.SyncUiState
import com.example.ui.components.AccountSyncAndDiagnosticsSection
import com.example.ui.components.IstraqPrimaryButton
import com.example.ui.settings.AiProviderSettingsTab
import com.example.ui.settings.LanguageFilesSettingsTab
import com.example.ui.settings.VoiceCapsuleSettingsTab
import com.example.ui.theme.IstraqSpacing
import com.example.ui.theme.IstraqTheme
import kotlinx.coroutines.launch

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
    onOpenKnowledgeMemory: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onCopyCrashLog: (String) -> Unit,
    onClearCrashLog: () -> Unit,
    onOpenAiStudioKeyPage: () -> Unit,
    onOpenProviderKeyUrl: (String) -> Unit = { _ -> onOpenAiStudioKeyPage() },
    onReadClipboard: () -> String,
    onFetchModels: (AiProvider, String, String) -> Unit,
    onTestConnection: (AiProvider, String, String, String) -> Unit,
    onProviderChanged: () -> Unit,
    modelsFetchError: String? = null,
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
    onSave: (SettingsDraft) -> Unit,
    initialTabIndex: Int = 0,
    isDarkTheme: Boolean = false,
    onToggleTheme: (() -> Unit)? = null,
) {
    BackHandler(onBack = onBack)
    val c = IstraqTheme.colors
    val scope = rememberCoroutineScope()

    var activeTabIndex by rememberSaveable(initialTabIndex) {
        mutableIntStateOf(initialTabIndex.coerceIn(0, SettingsTab.entries.lastIndex))
    }
    var selectedTier by remember(uiState.providerTier) { mutableStateOf(uiState.providerTier) }
    var selectedProvider by remember(uiState.selectedProvider) { mutableStateOf(uiState.selectedProvider) }
    var apiKeyInput by remember(uiState.selectedProvider, uiState.providerApiKeys) {
        mutableStateOf(uiState.providerApiKeys[uiState.selectedProvider].orEmpty())
    }
    var modelInput by remember(uiState.selectedProvider, uiState.providerModels) {
        val saved = uiState.providerModels[uiState.selectedProvider].orEmpty()
        mutableStateOf(
            if (uiState.selectedProvider == AiProvider.GEMINI || uiState.selectedProvider == AiProvider.OPENROUTER) saved.trim()
            else saved.ifBlank { uiState.selectedProvider.defaultModel }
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
    var multiAnswerModeInput by remember(uiState.multiAnswerModeEnabled) { mutableStateOf(uiState.multiAnswerModeEnabled) }
    var useGoogleSearchInput by remember(uiState.useGoogleSearch) { mutableStateOf(uiState.useGoogleSearch) }
    var thinkingModeInput by remember(uiState.thinkingMode) { mutableStateOf(uiState.thinkingMode) }
    var autoStopInput by remember(uiState.autoStopOnSilence) { mutableStateOf(uiState.autoStopOnSilence) }
    var manualTopicInput by remember(uiState.manualTopic) { mutableStateOf(uiState.manualTopic) }
    var showKey by remember { mutableStateOf(false) }

    val availableModelChoices = remember(selectedProvider, fetchedModels, uiState.providerFetchedModels) {
        val live = if (fetchedModels.isNotEmpty()) {
            fetchedModels
        } else {
            uiState.providerFetchedModels[selectedProvider].orEmpty()
        }
        if (selectedProvider == AiProvider.GEMINI || selectedProvider == AiProvider.OPENROUTER) {
            live.distinct()
        } else {
            (live + selectedProvider.suggestedModels).distinct()
        }
    }
    val modelsFetchedAtMs = uiState.providerModelsFetchedAtMs[selectedProvider] ?: 0L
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
                                val cleanModel = if (selectedProvider == AiProvider.GEMINI || selectedProvider == AiProvider.OPENROUTER) {
                                    modelInput.trim()
                                } else {
                                    modelInput.trim().ifEmpty { selectedProvider.defaultModel }
                                }
                                onSave(
                                    SettingsDraft(
                                        providerTier = selectedTier,
                                        provider = selectedProvider,
                                        apiKey = apiKeyInput.trim(),
                                        modelName = cleanModel,
                                        customBaseUrl = customBaseUrlInput.trim(),
                                        voiceInputMode = voiceModeInput,
                                        screenCaptureMode = ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME,
                                        showScreenshotInPill = showScreenshotInput,
                                        pillScale = pillScaleInput,
                                        pillAlpha = pillAlphaInput,
                                        removeHamza = removeHamzaInput,
                                        riddlesModeEnabled = riddlesModeInput,
                                        multiAnswerModeEnabled = multiAnswerModeInput,
                                        useGoogleSearch = useGoogleSearchInput,
                                        thinkingMode = thinkingModeInput,
                                        autoStopOnSilence = autoStopInput,
                                        manualTopic = manualTopicInput,
                                    )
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
                                modelsFetchedAtMs = modelsFetchedAtMs,
                                modelsFetchError = modelsFetchError,
                                isFetchingModels = isFetchingModels,
                                connectionTestState = connectionTestState,
                                thinkingModeInput = thinkingModeInput,
                                useGoogleSearchInput = useGoogleSearchInput,
                                onSelectTier = { selectedTier = it },
                                onSelectProvider = { provider ->
                                    selectedProvider = provider
                                    apiKeyInput = uiState.providerApiKeys[provider].orEmpty()
                                    val saved = uiState.providerModels[provider].orEmpty()
                                    modelInput = if (provider == AiProvider.GEMINI || provider == AiProvider.OPENROUTER) saved.trim()
                                    else saved.ifBlank { provider.defaultModel }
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
                                onOpenProviderKeyUrl = onOpenProviderKeyUrl,
                                onModelChange = { modelInput = it },
                                onFetchModels = { onFetchModels(selectedProvider, apiKeyInput, customBaseUrlInput) },
                                onTestConnection = {
                                    val targetModel = if (selectedProvider == AiProvider.GEMINI || selectedProvider == AiProvider.OPENROUTER) {
                                        modelInput.trim()
                                    } else {
                                        modelInput.trim().ifBlank { selectedProvider.defaultModel }
                                    }
                                    onTestConnection(
                                        selectedProvider,
                                        apiKeyInput,
                                        targetModel,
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
                                multiAnswerModeInput = multiAnswerModeInput,
                                manualTopicInput = manualTopicInput,
                                onRemoveHamzaChange = { removeHamzaInput = it },
                                onRiddlesModeChange = { riddlesModeInput = it },
                                onMultiAnswerModeChange = { multiAnswerModeInput = it },
                                onManualTopicChange = { manualTopicInput = it },
                                onImportGuideClick = onImportGuideClick,
                                onClearGuideClick = {
                                    manualTopicInput = PreferencesSnapshot.MODE_AUTO
                                    onClearGuideClick()
                                },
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
