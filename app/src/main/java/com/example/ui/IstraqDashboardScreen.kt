package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AiProvider
import com.example.domain.model.LearnedExample
import com.example.domain.model.ProviderTier
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.SessionState
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.sync.SyncPreferences
import com.example.domain.sync.SyncUiState
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.ui.components.InlineImageAnalysisCard
import com.example.ui.components.IstraqPrimaryButton
import com.example.ui.components.IstraqQuickActionTile
import com.example.ui.components.IstraqSecondaryButton
import com.example.ui.components.IstraqStatusPill
import com.example.ui.components.IstraqTone
import com.example.ui.components.LargeHistorySection
import com.example.ui.components.PendingImageNoteCard
import com.example.ui.components.PermissionPromptRow
import com.example.ui.components.StreamingImagePreviewCard
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqSpacing
import com.example.ui.theme.IstraqTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IstraqDashboardScreen(
    uiState: MainUiState,
    fetchedModels: List<String>,
    isFetchingModels: Boolean,
    connectionTestState: ConnectionTestUiState,
    sessionContextUseCase: ManageSessionContextUseCase,
    snackbarHostState: SnackbarHostState,
    onStartFloatingClick: () -> Unit,
    onStopFloatingClick: () -> Unit,
    onAnalyzeImageClick: () -> Unit,
    onSubmitPendingImage: (String) -> Unit,
    onCancelPendingImage: () -> Unit,
    onTogglePendingVoice: ((String) -> Unit) -> Unit = {},
    onDiscussImageResult: (String) -> Unit,
    onToggleDiscussionVoice: () -> Unit = {},
    onAttachExtraDiscussionImage: () -> Unit = {},
    onRemoveExtraDiscussionImage: (Int) -> Unit = {},
    onDismissImageAnalysisResult: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onImportFileClick: () -> Unit,
    onImportLexiconClick: () -> Unit,
    onDeleteLexiconClick: () -> Unit,
    onImportTessDataClick: () -> Unit,
    onExportMemoryClick: () -> Unit,
    onImportMemoryClick: () -> Unit,
    onSelectMode: (String) -> Unit,
    onClearLearnedTopics: () -> Unit,
    onUpdateLearnedExample: (LearnedExample) -> Unit,
    onDeleteLearnedExample: (String) -> Unit,
    onClearLearnedExamples: () -> Unit,
    onClearHistory: () -> Unit,
    onCopyText: (String) -> Unit,
    onClearCrashLog: () -> Unit,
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
    onFetchModels: (AiProvider, String, String) -> Unit,
    onTestConnection: (AiProvider, String, String, String) -> Unit,
    onClearConnectionTest: () -> Unit,
    onSkipOnboarding: () -> Unit,
    onOpenAiStudioKeyPage: () -> Unit,
    onReadClipboard: () -> String,
    onSaveOnboardingProviderConfig: (ProviderTier, AiProvider, String, String) -> Unit,
    onFinishOnboarding: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onSaveAllSettings: (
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
    isDarkTheme: Boolean = true,
    onToggleTheme: (() -> Unit)? = null,
) {
    val c = IstraqTheme.colors
    val scope = rememberCoroutineScope()
    var showSettingsScreen by remember { mutableStateOf(false) }
    var initialSettingsTabIndex by remember { mutableIntStateOf(0) }
    var showKnowledgeSheet by remember { mutableStateOf(false) }
    var editingExample by remember { mutableStateOf<LearnedExample?>(null) }

    fun openSettingsTab(tabIndex: Int) {
        initialSettingsTabIndex = tabIndex.coerceIn(0, 3)
        showSettingsScreen = true
    }

    if (!uiState.isOnboardingCompleted || uiState.showOnboardingReplay) {
        OnboardingScreen(
            uiState = uiState,
            onSkipAll = onSkipOnboarding,
            onOpenApiKeyPage = onOpenAiStudioKeyPage,
            onReadClipboard = onReadClipboard,
            onSaveProviderConfig = onSaveOnboardingProviderConfig,
            onFinish = onFinishOnboarding,
        )
        return
    }

    if (showSettingsScreen) {
        SettingsScreen(
            uiState = uiState,
            fetchedModels = fetchedModels,
            isFetchingModels = isFetchingModels,
            connectionTestState = connectionTestState,
            snackbarHostState = snackbarHostState,
            initialTabIndex = initialSettingsTabIndex,
            isDarkTheme = isDarkTheme,
            onToggleTheme = onToggleTheme,
            onBack = { showSettingsScreen = false },
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onOpenAppInfoSettings = onOpenAppInfoSettings,
            onImportGuideClick = onImportFileClick,
            onClearGuideClick = {
                onClearLearnedTopics()
                scope.launch { snackbarHostState.showSnackbar("تم مسح الدليل والعودة للوضع العام") }
            },
            onImportLexiconClick = onImportLexiconClick,
            onDeleteLexiconClick = {
                onDeleteLexiconClick()
                scope.launch { snackbarHostState.showSnackbar("تم حذف المعجم المحلي") }
            },
            onImportTessDataClick = onImportTessDataClick,
            onOpenKnowledgeMemory = { showKnowledgeSheet = true },
            onReplayOnboarding = {
                showSettingsScreen = false
                onReplayOnboarding()
            },
            onCopyCrashLog = { log ->
                onCopyText(log)
                scope.launch { snackbarHostState.showSnackbar("تم نسخ سجل الأعطال") }
            },
            onClearCrashLog = {
                onClearCrashLog()
                scope.launch { snackbarHostState.showSnackbar("تم مسح سجل الأعطال") }
            },
            accountBackendLabel = accountBackendLabel,
            accountSessionState = accountSessionState,
            isGoogleSignInAvailable = isGoogleSignInAvailable,
            isAccountBusy = isAccountBusy,
            accountActionMessage = accountActionMessage,
            requiresReauthForDelete = requiresReauthForDelete,
            syncPreferences = syncPreferences,
            syncUiState = syncUiState,
            onUpdateSyncPreferences = onUpdateSyncPreferences,
            onSyncNow = onSyncNow,
            onRestoreFromCloud = onRestoreFromCloud,
            onSignInWithGoogle = onSignInWithGoogle,
            onSignOutAccount = onSignOutAccount,
            onDeleteAccountAndAllData = onDeleteAccountAndAllData,
            onReauthAndDeleteAccount = onReauthAndDeleteAccount,
            onDeleteAllLocalData = {
                onDeleteAllLocalData()
                scope.launch { snackbarHostState.showSnackbar("تم حذف جميع البيانات المحلية") }
            },
            onOpenAiStudioKeyPage = onOpenAiStudioKeyPage,
            onReadClipboard = onReadClipboard,
            onFetchModels = onFetchModels,
            onTestConnection = onTestConnection,
            onProviderChanged = onClearConnectionTest,
            onSave = { providerTier, provider, key, model, baseUrl, voiceMode, captureMode, showShot, pillScale, pillAlpha, removeHamza, riddlesModeEnabled, useSearch, useLocalOcr, thinkingMode, autoStop, manualTopic ->
                onSaveAllSettings(
                    providerTier,
                    provider,
                    key,
                    model,
                    baseUrl,
                    voiceMode,
                    captureMode,
                    showShot,
                    pillScale,
                    pillAlpha,
                    removeHamza,
                    riddlesModeEnabled,
                    useSearch,
                    useLocalOcr,
                    thinkingMode,
                    autoStop,
                    manualTopic,
                )
                showSettingsScreen = false
                scope.launch { snackbarHostState.showSnackbar("تم حفظ الإعدادات") }
            },
        )
    } else {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Scaffold(
                containerColor = c.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
                            .padding(horizontal = IstraqSpacing.screenHorizontal, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        DashboardHeroHeader(
                            isServiceRunning = uiState.isServiceRunning,
                            isSignedIn = accountSessionState is SessionState.Active,
                            syncEnabled = syncPreferences.syncEnabled,
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = onToggleTheme,
                            onOpenAccount = { openSettingsTab(3) },
                            onOpenSettings = { openSettingsTab(0) },
                        )

                        DashboardPrimaryDeck(
                            uiState = uiState,
                            isSignedIn = accountSessionState is SessionState.Active,
                            syncEnabled = syncPreferences.syncEnabled,
                            onStartFloatingClick = onStartFloatingClick,
                            onStopFloatingClick = onStopFloatingClick,
                            onAnalyzeImageClick = onAnalyzeImageClick,
                            onSubmitPendingImage = onSubmitPendingImage,
                            onCancelPendingImage = onCancelPendingImage,
                            onTogglePendingVoice = onTogglePendingVoice,
                            onDiscussImageResult = onDiscussImageResult,
                            onToggleDiscussionVoice = onToggleDiscussionVoice,
                            onAttachExtraDiscussionImage = onAttachExtraDiscussionImage,
                            onRemoveExtraDiscussionImage = onRemoveExtraDiscussionImage,
                            onDismissImageResult = onDismissImageAnalysisResult,
                            onCopyText = { text ->
                                onCopyText(text)
                                scope.launch { snackbarHostState.showSnackbar("تم النسخ") }
                            },
                            onRequestMicPermission = onRequestMicPermission,
                            onRequestOverlayPermission = onRequestOverlayPermission,
                        )

                        DashboardQuickHub(
                            uiState = uiState,
                            accountSessionState = accountSessionState,
                            syncEnabled = syncPreferences.syncEnabled,
                            onOpenMemory = { showKnowledgeSheet = true },
                            onOpenAiTab = { openSettingsTab(0) },
                            onOpenFilesTab = { openSettingsTab(1) },
                            onOpenAccountTab = { openSettingsTab(3) },
                        )

                        LargeHistorySection(
                            history = uiState.history,
                            sessionContextUseCase = sessionContextUseCase,
                            onClearHistory = {
                                onClearHistory()
                                scope.launch { snackbarHostState.showSnackbar("تم مسح السجل") }
                            },
                            onCopyItem = { answer ->
                                onCopyText(answer)
                                scope.launch { snackbarHostState.showSnackbar("تم النسخ") }
                            },
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showKnowledgeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showKnowledgeSheet = false },
            sheetState = sheetState,
            containerColor = c.surface,
            contentColor = c.textPrimary,
            shape = RoundedCornerShape(topStart = IstraqRadius.sheet, topEnd = IstraqRadius.sheet),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                KnowledgeMemorySheetContent(
                    learnedTopics = uiState.learnedTopics,
                    learnedExamples = uiState.learnedExamples,
                    importedFileName = uiState.importedFileName,
                    manualTopic = uiState.manualTopic,
                    sessionContextUseCase = sessionContextUseCase,
                    onImportGuideClick = {
                        showKnowledgeSheet = false
                        onImportFileClick()
                    },
                    onClearGuideClick = {
                        onClearLearnedTopics()
                        scope.launch { snackbarHostState.showSnackbar("تم مسح الدليل والعودة للوضع العام") }
                    },
                    onSelectMode = onSelectMode,
                    onExportMemoryClick = onExportMemoryClick,
                    onImportMemoryClick = onImportMemoryClick,
                    onEditExample = { editingExample = it },
                    onDeleteExample = { id ->
                        onDeleteLearnedExample(id)
                        scope.launch { snackbarHostState.showSnackbar("تم حذف المثال") }
                    },
                    onClearExamples = {
                        onClearLearnedExamples()
                        scope.launch { snackbarHostState.showSnackbar("تم مسح ذاكرة التعلّم") }
                    },
                )
            }
        }
    }

    editingExample?.let { target ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            EditLearnedExampleDialog(
                example = target,
                onDismiss = { editingExample = null },
                onSave = { updated ->
                    onUpdateLearnedExample(updated)
                    editingExample = null
                    scope.launch { snackbarHostState.showSnackbar("تم تحديث المثال") }
                },
            )
        }
    }
}

@Composable
private fun DashboardHeroHeader(
    isServiceRunning: Boolean,
    isSignedIn: Boolean,
    syncEnabled: Boolean,
    isDarkTheme: Boolean,
    onToggleTheme: (() -> Unit)?,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val c = IstraqTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                    label = if (isServiceRunning) "يعمل الآن" else "جاهز",
                    tone = if (isServiceRunning) IstraqTone.SUCCESS else IstraqTone.GOLD,
                    showDot = true,
                )
                IstraqStatusPill(
                    label = when {
                        isSignedIn && syncEnabled -> "متزامن"
                        isSignedIn -> "حساب متصل"
                        else -> "محلي"
                    },
                    tone = when {
                        isSignedIn && syncEnabled -> IstraqTone.INFO
                        isSignedIn -> IstraqTone.GOLD
                        else -> IstraqTone.NEUTRAL
                    },
                    icon = if (isSignedIn && syncEnabled) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                    onClick = onOpenAccount,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onToggleTheme != null) {
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("theme_toggle_button"),
                    ) {
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = if (isDarkTheme) "الوضع النهاري" else "الوضع الليلي",
                            tint = c.textSecondary,
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("api_settings_header"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "الإعدادات",
                        tint = c.gold,
                    )
                }
            }
        }

        // Refined brand banner with subtle radial halo
        Surface(
            shape = RoundedCornerShape(IstraqRadius.card),
            color = c.surface,
            border = BorderStroke(1.dp, c.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                c.gold.copy(alpha = if (c.isDark) 0.08f else 0.06f),
                                Color.Transparent,
                            )
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.istraq_wordmark_transparent),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.54f)
                            .height(62.dp)
                            .testTag("brand_logo"),
                    )
                    Text(
                        text = stringResource(R.string.hero_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardPrimaryDeck(
    uiState: MainUiState,
    isSignedIn: Boolean,
    syncEnabled: Boolean,
    onStartFloatingClick: () -> Unit,
    onStopFloatingClick: () -> Unit,
    onAnalyzeImageClick: () -> Unit,
    onSubmitPendingImage: (String) -> Unit,
    onCancelPendingImage: () -> Unit,
    onTogglePendingVoice: ((String) -> Unit) -> Unit,
    onDiscussImageResult: (String) -> Unit,
    onToggleDiscussionVoice: () -> Unit,
    onAttachExtraDiscussionImage: () -> Unit,
    onRemoveExtraDiscussionImage: (Int) -> Unit,
    onDismissImageResult: () -> Unit,
    onCopyText: (String) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
) {
    val c = IstraqTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedVisibility(
            visible = !uiState.permissions.allCoreGranted,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!uiState.permissions.hasMic) {
                    PermissionPromptRow(
                        label = "صلاحية الميكروفون مطلوبة للالتقاط الصوتي",
                        modifier = Modifier.testTag("mic_permission_badge"),
                        onClick = onRequestMicPermission,
                    )
                }
                if (!uiState.permissions.hasOverlay) {
                    PermissionPromptRow(
                        label = "صلاحية الظهور فوق التطبيقات مطلوبة",
                        modifier = Modifier.testTag("overlay_permission_badge"),
                        onClick = onRequestOverlayPermission,
                    )
                }
            }
        }

        if (!uiState.isServiceRunning) {
            IstraqPrimaryButton(
                text = "تشغيل استراق",
                icon = Icons.Rounded.PlayArrow,
                height = 62.dp,
                onClick = onStartFloatingClick,
                modifier = Modifier.testTag("start_floating_button"),
            )
        } else {
            IstraqSecondaryButton(
                text = "إيقاف استراق",
                icon = Icons.Rounded.Stop,
                tone = IstraqTone.ERROR,
                height = 62.dp,
                onClick = onStopFloatingClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stop_floating_button"),
            )
        }

        IstraqSecondaryButton(
            text = if (uiState.isAnalyzingImage) "جاري تحليل الصورة..." else stringResource(R.string.action_analyze_image),
            icon = Icons.Outlined.ImageSearch,
            loading = uiState.isAnalyzingImage,
            enabled = !uiState.isAnalyzingImage,
            height = 50.dp,
            onClick = onAnalyzeImageClick,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("analyze_image_button"),
        )

        AnimatedVisibility(
            visible = uiState.hasPendingImage,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            PendingImageNoteCard(
                imageBytes = uiState.pendingImageBytes,
                isRecordingVoice = uiState.isRecordingPendingVoice,
                voiceMessage = uiState.discussionVoiceMessage,
                onToggleVoice = onTogglePendingVoice,
                onSend = onSubmitPendingImage,
                onCancel = onCancelPendingImage,
            )
        }

        AnimatedVisibility(
            visible = uiState.isAnalyzingImage && uiState.imageAnalysisResult == null && uiState.streamingImageAnswer.isNotBlank(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            StreamingImagePreviewCard(streamingAnswer = uiState.streamingImageAnswer)
        }

        AnimatedVisibility(
            visible = uiState.imageAnalysisResult != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            uiState.imageAnalysisResult?.let { result ->
                InlineImageAnalysisCard(
                    result = result,
                    isUpdating = uiState.isAnalyzingImage,
                    streamingAnswer = uiState.streamingImageAnswer,
                    extraImages = uiState.extraDiscussionImages,
                    isRecordingVoice = uiState.isRecordingDiscussionVoice,
                    voiceMessage = uiState.discussionVoiceMessage,
                    onCopy = {
                        val toCopy = if (result.isError) result.technicalDetails.ifBlank { result.answer } else result.answer
                        onCopyText(toCopy)
                    },
                    onDiscussSubmit = onDiscussImageResult,
                    onToggleDiscussionVoice = onToggleDiscussionVoice,
                    onAttachExtraImage = onAttachExtraDiscussionImage,
                    onRemoveExtraImage = onRemoveExtraDiscussionImage,
                    onDismiss = onDismissImageResult,
                )
            }
        }

        // Scannable status strip (preserves compact_status_bar testTag)
        Surface(
            shape = RoundedCornerShape(IstraqRadius.control),
            color = c.surface,
            border = BorderStroke(1.dp, c.hairline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("compact_status_bar"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IstraqStatusPill(label = uiState.manualTopic, tone = IstraqTone.GOLD)
                IstraqStatusPill(label = uiState.activeGuideLabel, tone = IstraqTone.NEUTRAL)
                IstraqStatusPill(label = "${uiState.learnedExamples.size} مثال", tone = IstraqTone.NEUTRAL)
                if (uiState.lexiconStatus.isLoaded) {
                    IstraqStatusPill(label = "معجم محلي", tone = IstraqTone.SUCCESS)
                }
                if (uiState.riddlesModeEnabled) {
                    IstraqStatusPill(label = "وضع الألغاز", tone = IstraqTone.INFO)
                }
                if (isSignedIn && syncEnabled) {
                    IstraqStatusPill(label = "مزامنة", tone = IstraqTone.INFO)
                }
            }
        }
    }
}

@Composable
private fun DashboardQuickHub(
    uiState: MainUiState,
    accountSessionState: SessionState,
    syncEnabled: Boolean,
    onOpenMemory: () -> Unit,
    onOpenAiTab: () -> Unit,
    onOpenFilesTab: () -> Unit,
    onOpenAccountTab: () -> Unit,
) {
    val activeKeyCount = remember(uiState.providerApiKeys) {
        uiState.providerApiKeys.values.count { it.isNotBlank() }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IstraqQuickActionTile(
                title = "المزوّد والمفتاح",
                subtitle = if (activeKeyCount > 0) "${uiState.selectedProvider.displayNameAr} • جاهز" else "أضف مفتاح API",
                icon = Icons.Outlined.Key,
                tone = if (activeKeyCount > 0) IstraqTone.GOLD else IstraqTone.WARNING,
                onClick = onOpenAiTab,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_tile_ai"),
            )
            IstraqQuickActionTile(
                title = "الذاكرة المتعلّمة",
                subtitle = "${uiState.learnedExamples.size} مثال محفوظ",
                icon = Icons.Outlined.AutoStories,
                tone = IstraqTone.SUCCESS,
                onClick = onOpenMemory,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_tile_memory"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IstraqQuickActionTile(
                title = "الدليل والمعجم",
                subtitle = if (uiState.lexiconStatus.isLoaded) "معجم .db متصل" else uiState.activeGuideLabel,
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                tone = IstraqTone.GOLD,
                onClick = onOpenFilesTab,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_tile_files"),
            )
            IstraqQuickActionTile(
                title = "الحساب والمزامنة",
                subtitle = when {
                    accountSessionState is SessionState.Active && syncEnabled -> "مزامنة مفعّلة"
                    accountSessionState is SessionState.Active -> "متصل • محلي"
                    else -> "محلي دون حساب"
                },
                icon = if (accountSessionState is SessionState.Active) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                tone = if (accountSessionState is SessionState.Active) IstraqTone.INFO else IstraqTone.NEUTRAL,
                onClick = onOpenAccountTab,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_tile_account"),
            )
        }
    }
}
