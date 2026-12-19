package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AiProvider
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode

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
    onImportTessDataClick: () -> Unit,
    onOpenKnowledgeMemory: () -> Unit,
    onReplayOnboarding: () -> Unit,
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
        screenCaptureMode: ScreenCaptureMode,
        showScreenshotInPill: Boolean,
        pillScale: Float,
        pillAlpha: Float,
        removeHamza: Boolean,
        useGoogleSearch: Boolean,
        useLocalOcrForImages: Boolean,
        thinkingMode: ThinkingMode,
        autoStopOnSilence: Boolean,
        manualTopic: String,
    ) -> Unit,
) {
    BackHandler(onBack = onBack)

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
    var useGoogleSearchInput by remember(uiState.useGoogleSearch) { mutableStateOf(uiState.useGoogleSearch) }
    var useLocalOcrInput by remember(uiState.useLocalOcrForImages) { mutableStateOf(uiState.useLocalOcrForImages) }
    var thinkingModeInput by remember(uiState.thinkingMode) { mutableStateOf(uiState.thinkingMode) }
    var autoStopInput by remember(uiState.autoStopOnSilence) { mutableStateOf(uiState.autoStopOnSilence) }
    var manualTopicInput by remember(uiState.manualTopic) { mutableStateOf(uiState.manualTopic) }
    var showKey by remember { mutableStateOf(false) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }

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
                                text = "إعدادات استراق",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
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
                                    screenCaptureModeInput,
                                    showScreenshotInput,
                                    pillScaleInput,
                                    pillAlphaInput,
                                    removeHamzaInput,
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
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. Primary Card: API Key & Auto Smart Mode
                    SettingsSectionHeader("1. الذكاء والاتصال")

                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = { apiKeyInput = it },
                                label = { Text("مفتاح ${selectedProvider.displayNameAr} (مشفّر محلياً)") },
                                placeholder = {
                                    Text(
                                        if (selectedProvider == AiProvider.GEMINI) "اتركه فارغاً لاستخدام الافتراضي"
                                        else "أدخل مفتاح API الخاص بك"
                                    )
                                },
                                singleLine = true,
                                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showKey = !showKey }) {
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

                            val isSmartAuto = thinkingModeInput == ThinkingMode.AUTO_SMART
                            SettingsToggleCard(
                                title = "الوضع التلقائي الذكي",
                                subtitle = if (isSmartAuto) {
                                    "مفعّل ✓ — يوازن بين السرعة والدقة مع تراجع تلقائي عند الانقطاع (503/429)"
                                } else {
                                    "مخصّص (${thinkingModeInput.labelAr}) — فعّله للعودة للوضع التلقائي الذكي"
                                },
                                checked = isSmartAuto,
                                testTag = "settings_smart_auto_switch",
                                onCheckedChange = { enabled ->
                                    thinkingModeInput = if (enabled) ThinkingMode.AUTO_SMART else ThinkingMode.MEDIUM
                                },
                            )
                        }
                    }

                    // 2. Primary Card: Arabic Hamza Formatting
                    SettingsSectionHeader("2. تنسيق النص العربي")

                    SettingsToggleCard(
                        title = if (removeHamzaInput) "بدون همزات (أ إ آ ٱ ← ا)" else "مع همزات (كتابة قياسية)",
                        subtitle = "يوحّد شكل الألف في الإجابات والنسخ التلقائي",
                        checked = removeHamzaInput,
                        testTag = "settings_hamza_switch",
                        onCheckedChange = { removeHamzaInput = it },
                    )

                    // 3. Primary Card: Custom Pack JSON & Learning Memory
                    SettingsSectionHeader("3. التخصيص وذاكرة التعلّم")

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
                                    "الحزمة النشطة: ${uiState.activeGuideLabel} ($importedTopicsCount نوع)"
                                } else {
                                    "الوضع العام (يدعم الفصحى واللهجات بدون حزمة مقيدة)"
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
                                        text = "استيراد دليل JSON",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                    )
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
                                            text = "مسح الدليل المستورد",
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = onOpenKnowledgeMemory,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_open_memory_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoStories,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "ذاكرة التعلّم (${uiState.learnedExamples.size}) • تصدير / استيراد",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            OutlinedButton(
                                onClick = onReplayOnboarding,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_replay_onboarding_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "إعادة عرض الدليل الإرشادي",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 4. Dedicated Visible Section: Screen Capture & Sharing
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    SettingsSectionHeader(stringResource(R.string.capture_section_title))

                    SettingsToggleCard(
                        title = "إظهار زر لقطة الشاشة في الأيقونة العائمة",
                        subtitle = "يقسم الكبسولة العائمة إلى ميكروفون + لقطة شاشة فورية لمرة واحدة",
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
                                        "خدمة تسهيل الوصول: مفعّلة ✓"
                                    } else {
                                        "خدمة تسهيل الوصول: غير مفعّلة"
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (uiState.isAccessibilityEnabled) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                                Text(
                                    text = "تتيح التقاط إطار واحد فوري دون نافذة مشاركة الشاشة، مع توفر مشاركة الشاشة لمرة واحدة كبديل.",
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

                    // 5. Collapsible Advanced Settings Card (Collapsed by default)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Surface(
                        onClick = { advancedExpanded = !advancedExpanded },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (advancedExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("advanced_settings_toggle"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.advanced_settings_title),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${selectedProvider.displayNameAr} • OCR • المعجم • الكبسولة • السجل",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (advancedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (advancedExpanded) "طي الإعدادات المتقدمة" else "عرض الإعدادات المتقدمة",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = advancedExpanded,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        AdvancedSettingsSectionContent(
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
                            voiceModeInput = voiceModeInput,
                            autoStopInput = autoStopInput,
                            useLocalOcrInput = useLocalOcrInput,
                            manualTopicInput = manualTopicInput,
                            pillScaleInput = pillScaleInput,
                            pillAlphaInput = pillAlphaInput,
                            onSelectProvider = { provider ->
                                selectedProvider = provider
                                apiKeyInput = uiState.providerApiKeys[provider].orEmpty()
                                modelInput = uiState.providerModels[provider]
                                    ?.ifBlank { provider.defaultModel }
                                    ?: provider.defaultModel
                                onProviderChanged()
                            },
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
                            onVoiceModeChange = { voiceModeInput = it },
                            onAutoStopChange = { autoStopInput = it },
                            onUseLocalOcrChange = { useLocalOcrInput = it },
                            onImportTessDataClick = onImportTessDataClick,
                            onManualTopicChange = { manualTopicInput = it },
                            onImportLexiconClick = onImportLexiconClick,
                            onDeleteLexiconClick = onDeleteLexiconClick,
                            onPillScaleChange = { pillScaleInput = it },
                            onPillAlphaChange = { pillAlphaInput = it },
                            onOpenAppInfoSettings = onOpenAppInfoSettings,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onCopyCrashLog = onCopyCrashLog,
                            onClearCrashLog = onClearCrashLog,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            }
        }
    }
}
