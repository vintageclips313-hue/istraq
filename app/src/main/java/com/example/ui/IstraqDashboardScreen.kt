package com.example.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.ProviderTier
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.usecase.ManageSessionContextUseCase
import android.graphics.BitmapFactory
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.ImeAction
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
) {
    val scope = rememberCoroutineScope()
    var showSettingsScreen by remember { mutableStateOf(false) }
    var showKnowledgeSheet by remember { mutableStateOf(false) }
    var editingExample by remember { mutableStateOf<LearnedExample?>(null) }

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
            onBack = { showSettingsScreen = false },
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onOpenAppInfoSettings = onOpenAppInfoSettings,
            onImportGuideClick = onImportFileClick,
            onClearGuideClick = {
                onClearLearnedTopics()
                scope.launch {
                    snackbarHostState.showSnackbar("تم مسح الدليل والعودة للوضع العام")
                }
            },
            onImportLexiconClick = onImportLexiconClick,
            onDeleteLexiconClick = {
                onDeleteLexiconClick()
                scope.launch {
                    snackbarHostState.showSnackbar("تم حذف المعجم المحلي")
                }
            },
            onImportTessDataClick = onImportTessDataClick,
            onOpenKnowledgeMemory = {
                showKnowledgeSheet = true
            },
            onReplayOnboarding = {
                showSettingsScreen = false
                onReplayOnboarding()
            },
            onCopyCrashLog = { log ->
                onCopyText(log)
                scope.launch {
                    snackbarHostState.showSnackbar("تم نسخ سجل الأعطال")
                }
            },
            onClearCrashLog = {
                onClearCrashLog()
                scope.launch {
                    snackbarHostState.showSnackbar("تم مسح سجل الأعطال")
                }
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
                scope.launch {
                    snackbarHostState.showSnackbar("تم حفظ الإعدادات")
                }
            },
        )
    } else {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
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
                            .widthIn(max = 560.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 21.dp, vertical = 13.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        // 1 & 2: Top bar (single settings gear) + Brand logo & tagline
                        HeroHeader(
                            isServiceRunning = uiState.isServiceRunning,
                            onOpenSettings = { showSettingsScreen = true },
                        )

                        // 3 & 4: Primary CTA (+ Analyze Image button) + Single-line non-wrapping status bar
                        PrimaryControlBlock(
                            uiState = uiState,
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
                                scope.launch {
                                    snackbarHostState.showSnackbar("تم النسخ")
                                }
                            },
                            onRequestMicPermission = onRequestMicPermission,
                            onRequestOverlayPermission = onRequestOverlayPermission,
                        )

                        // 5: Latest Answers
                        LargeHistorySection(
                            history = uiState.history,
                            sessionContextUseCase = sessionContextUseCase,
                            onClearHistory = {
                                onClearHistory()
                                scope.launch {
                                    snackbarHostState.showSnackbar("تم مسح السجل")
                                }
                            },
                            onCopyItem = { answer ->
                                onCopyText(answer)
                                scope.launch {
                                    snackbarHostState.showSnackbar("تم النسخ")
                                }
                            },
                        )

                        Spacer(modifier = Modifier.height(21.dp))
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
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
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
                        scope.launch {
                            snackbarHostState.showSnackbar("تم مسح الدليل والعودة للوضع العام")
                        }
                    },
                    onSelectMode = { mode -> onSelectMode(mode) },
                    onExportMemoryClick = onExportMemoryClick,
                    onImportMemoryClick = onImportMemoryClick,
                    onEditExample = { ex -> editingExample = ex },
                    onDeleteExample = { id ->
                        onDeleteLearnedExample(id)
                        scope.launch {
                            snackbarHostState.showSnackbar("تم حذف المثال")
                        }
                    },
                    onClearExamples = {
                        onClearLearnedExamples()
                        scope.launch {
                            snackbarHostState.showSnackbar("تم مسح ذاكرة التعلّم")
                        }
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
                    scope.launch {
                        snackbarHostState.showSnackbar("تم تحديث المثال")
                    }
                },
            )
        }
    }
}

@Composable
private fun HeroHeader(
    isServiceRunning: Boolean,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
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
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(
                            if (isServiceRunning) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.primary
                        )
                )
                Text(
                    text = if (isServiceRunning) "يعمل الآن" else "جاهز",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = if (isServiceRunning) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("api_settings_header"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "الإعدادات",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Spacer(modifier = Modifier.height(21.dp))

        Image(
            painter = painterResource(id = R.drawable.istraq_wordmark_transparent),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .height(84.dp)
                .testTag("brand_logo"),
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.hero_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PrimaryControlBlock(
    uiState: MainUiState,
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
                        label = "صلاحية الميكروفون مطلوبة",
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
            Button(
                onClick = onStartFloatingClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .testTag("start_floating_button"),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "تشغيل استراق",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        } else {
            OutlinedButton(
                onClick = onStopFloatingClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .testTag("stop_floating_button"),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "إيقاف استراق",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }

        OutlinedButton(
            onClick = onAnalyzeImageClick,
            enabled = !uiState.isAnalyzingImage,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("analyze_image_button"),
        ) {
            if (uiState.isAnalyzingImage) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "جاري تحليل الصورة...",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.ImageSearch,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_analyze_image),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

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
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("streaming_image_preview_card"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "جاري الإجابة...",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = uiState.streamingImageAnswer,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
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
                        val toCopy = if (result.isError) {
                            result.technicalDetails.ifBlank { result.answer }
                        } else {
                            result.answer
                        }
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

        val lexiconTag = if (uiState.lexiconStatus.isLoaded) " • معجم محلي" else ""
        val statusSummary = "${uiState.manualTopic} • ${uiState.activeGuideLabel} • ${uiState.learnedExamples.size} مثال$lexiconTag"
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("compact_status_bar"),
        ) {
            Text(
                text = statusSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun PendingImageNoteCard(
    imageBytes: ByteArray?,
    isRecordingVoice: Boolean,
    voiceMessage: String,
    onToggleVoice: ((String) -> Unit) -> Unit,
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var noteText by remember(imageBytes) { mutableStateOf("") }
    val previewBitmap = remember(imageBytes) {
        imageBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_image_note_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "معاينة الصورة المختارة",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(MaterialTheme.shapes.small),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.ImageSearch,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "صورة جاهزة للإرسال",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "تكلّم أو اكتب معلومة اختيارية أو أرسل مباشرة",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    label = { Text("معلومة اختيارية للسؤال") },
                    placeholder = { Text("مثال: جمع أو الحرف الثالث م") },
                    maxLines = 2,
                    singleLine = false,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend(noteText) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                        cursorColor = MaterialTheme.colorScheme.primary,
                    ),
                    shape = MaterialTheme.shapes.small,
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
                    shape = MaterialTheme.shapes.small,
                    color = if (isRecordingVoice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isRecordingVoice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("pending_image_voice_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isRecordingVoice) Icons.Rounded.StopCircle else Icons.Outlined.Mic,
                            contentDescription = if (isRecordingVoice) "إيقاف الإملاء" else "إملاء صوتي",
                            tint = if (isRecordingVoice) Color.White else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            if (voiceMessage.isNotBlank()) {
                Text(
                    text = voiceMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onSend(noteText) },
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("submit_pending_image_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "إرسال",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
                OutlinedButton(
                    onClick = onCancel,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("dismiss_pending_image_button"),
                ) {
                    Text(
                        text = "إلغاء",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineImageAnalysisCard(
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
    var showDiscussBar by remember(result.answer, result.isError) { mutableStateOf(false) }
    var showTextInput by remember(result.answer, result.isError) { mutableStateOf(false) }
    var discussNote by remember(result.answer, result.isError) { mutableStateOf("") }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (result.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("image_analysis_result_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (result.isError) "تنبيه تحليل الصورة" else result.topic,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (result.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (result.isError) {
                        TextButton(
                            onClick = onCopy,
                            modifier = Modifier.testTag("inline_copy_error_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "نسخ الخطأ",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    } else {
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "إغلاق",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                text = if (isUpdating && streamingAnswer.isNotBlank()) streamingAnswer else result.answer,
                style = MaterialTheme.typography.titleLarge,
                color = if (result.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "جاري تحديث الإجابة...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (result.heard.isNotBlank()) {
                Text(
                    text = if (result.isError) "النص: ${result.heard}" else "المستخرج: ${result.heard}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!result.isError) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { showDiscussBar = !showDiscussBar },
                        enabled = !isUpdating,
                        modifier = Modifier.testTag("inline_discuss_button"),
                    ) {
                        Icon(
                            imageVector = if (showDiscussBar) Icons.Outlined.Forum else Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (showDiscussBar) "إخفاء المناقشة" else "ناقش صوتياً",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showDiscussBar,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Voice-first primary action button
                        Button(
                            onClick = onToggleDiscussionVoice,
                            enabled = !isUpdating,
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecordingVoice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                contentColor = if (isRecordingVoice) Color.White else MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("inline_discuss_voice_button"),
                        ) {
                            Icon(
                                imageVector = if (isRecordingVoice) Icons.Rounded.StopCircle else Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isRecordingVoice) "إيقاف وإرسال الملاحظة الصوتية" else "تكلّم للمناقشة",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            )
                        }

                        // Secondary controls: Attach extra image + toggle text input
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onAttachExtraImage,
                                enabled = !isUpdating && extraImages.size < 3,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("inline_discuss_attach_image_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (extraImages.isEmpty()) "إرفاق صورة" else "صورة (+${extraImages.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                            OutlinedButton(
                                onClick = { showTextInput = !showTextInput },
                                enabled = !isUpdating,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(
                                    1.dp,
                                    if (showTextInput) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("inline_discuss_toggle_text_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Keyboard,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (showTextInput) "إخفاء الكتابة" else "كتابة",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }

                        // Preview thumbnails for attached extra images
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
                                                    .clip(MaterialTheme.shapes.small),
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
                                                color = Color(0xCC09090B),
                                                modifier = Modifier.size(20.dp),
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
                                Button(
                                    onClick = {
                                        onDiscussSubmit(discussNote.trim())
                                        discussNote = ""
                                    },
                                    enabled = !isUpdating,
                                    shape = MaterialTheme.shapes.small,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("inline_discuss_send_images_button"),
                                ) {
                                    Text("إرسال الصور", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }

                        if (voiceMessage.isNotBlank()) {
                            Text(
                                text = voiceMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        // Optional text input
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
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                        cursorColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("inline_discuss_input"),
                                )
                                Button(
                                    onClick = {
                                        val clean = discussNote.trim()
                                        if (clean.isNotEmpty() || extraImages.isNotEmpty()) {
                                            onDiscussSubmit(clean)
                                            discussNote = ""
                                            showDiscussBar = false
                                        }
                                    },
                                    enabled = (discussNote.isNotBlank() || extraImages.isNotEmpty()) && !isUpdating,
                                    shape = MaterialTheme.shapes.small,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("inline_discuss_send_button"),
                                ) {
                                    Text(
                                        text = "إرسال",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionPromptRow(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "تفعيل",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun LargeHistorySection(
    history: List<HistoryItem>,
    sessionContextUseCase: ManageSessionContextUseCase,
    onClearHistory: () -> Unit,
    onCopyItem: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "آخر الإجابات",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )

            if (history.isNotEmpty()) {
                TextButton(
                    onClick = onClearHistory,
                    modifier = Modifier.testTag("clear_history_button"),
                ) {
                    Text(
                        text = "مسح",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "شغّل استراق واضغط أيقونة الميكروفون أو لقطة الشاشة للحصول على الإجابة فوراً",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                history.forEachIndexed { index, item ->
                    val style = sessionContextUseCase.styleFor(item.topic)
                    val formattedElapsed = ElapsedTimeFormatter.formatSeconds(item.elapsedMs)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCopyItem(item.answer) }
                            .padding(vertical = 16.dp)
                            .testTag("history_item_$index"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(13.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = item.answer,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.heard.isNotBlank()) {
                                Text(
                                    text = "المسموع: ${item.heard}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = style.topic,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color(style.accentHex),
                                )
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = formattedElapsed,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    if (index < history.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}
