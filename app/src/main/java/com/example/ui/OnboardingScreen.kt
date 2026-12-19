package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.AiProvider
import com.example.domain.model.ProviderTier
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    uiState: MainUiState,
    onSkipAll: () -> Unit,
    onOpenApiKeyPage: () -> Unit,
    onReadClipboard: () -> String,
    onSaveProviderConfig: (ProviderTier, AiProvider, String, String) -> Unit,
    onFinish: () -> Unit,
) {
    var currentStep by rememberSaveable { mutableIntStateOf(1) }
    var selectedTier by rememberSaveable(uiState.providerTier) { mutableStateOf(uiState.providerTier) }
    var selectedProvider by remember(uiState.selectedProvider) { mutableStateOf(uiState.selectedProvider) }
    var apiKeyInput by remember(uiState.selectedProvider, uiState.providerApiKeys) {
        mutableStateOf(uiState.providerApiKeys[uiState.selectedProvider].orEmpty())
    }
    var customBaseUrlInput by remember(uiState.customBaseUrl) { mutableStateOf(uiState.customBaseUrl) }
    var showKey by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = uiState.showOnboardingReplay) {
        onSkipAll()
    }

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
                        .fillMaxSize()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 21.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            (1..3).forEach { step ->
                                val active = step == currentStep
                                val completed = step < currentStep
                                Box(
                                    modifier = Modifier
                                        .height(8.dp)
                                        .width(if (active) 28.dp else 12.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                active -> MaterialTheme.colorScheme.primary
                                                completed -> MaterialTheme.colorScheme.secondary
                                                else -> MaterialTheme.colorScheme.outline
                                            }
                                        )
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$currentStep / 3",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        TextButton(
                            onClick = onSkipAll,
                            modifier = Modifier.testTag("onboarding_skip_top_button"),
                        ) {
                            Text(
                                text = "تجاوز",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = currentStep,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "onboarding_step_transition",
                        ) { step ->
                            when (step) {
                                1 -> OnboardingWelcomeStep(
                                    onNext = { currentStep = 2 },
                                )

                                2 -> OnboardingApiKeyStep(
                                    selectedTier = selectedTier,
                                    selectedProvider = selectedProvider,
                                    apiKeyInput = apiKeyInput,
                                    customBaseUrlInput = customBaseUrlInput,
                                    showKey = showKey,
                                    onSelectTier = { tier ->
                                        selectedTier = tier
                                    },
                                    onSelectProvider = { provider ->
                                        selectedProvider = provider
                                        apiKeyInput = uiState.providerApiKeys[provider].orEmpty()
                                    },
                                    onApiKeyChange = { apiKeyInput = it },
                                    onCustomBaseUrlChange = { customBaseUrlInput = it },
                                    onToggleShowKey = { showKey = !showKey },
                                    onOpenBrowser = onOpenApiKeyPage,
                                    onPasteFromClipboard = {
                                        val pasted = onReadClipboard().trim()
                                        if (pasted.isNotEmpty()) {
                                            apiKeyInput = pasted
                                            scope.launch {
                                                snackbarHostState.showSnackbar("تم اللصق")
                                            }
                                        } else {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("الحافظة فارغة")
                                            }
                                        }
                                    },
                                    onSaveAndContinue = {
                                        val clean = apiKeyInput.trim()
                                        if (clean.isEmpty()) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("أدخل المفتاح أو اضغط تخطي")
                                            }
                                        } else {
                                            onSaveProviderConfig(
                                                selectedTier,
                                                selectedProvider,
                                                clean,
                                                customBaseUrlInput.trim(),
                                            )
                                            currentStep = 3
                                        }
                                    },
                                    onSkipStep = { currentStep = 3 },
                                )

                                else -> OnboardingReadyStep(
                                    uiState = uiState,
                                    hasSavedKey = apiKeyInput.isNotBlank() ||
                                        uiState.providerApiKeys.values.any { it.isNotBlank() },
                                    onStartNow = onFinish,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingWelcomeStep(
    onNext: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Image(
            painter = painterResource(id = R.drawable.istraq_wordmark_transparent),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .height(92.dp),
        )

        Text(
            text = "مرحباً بك في استراق",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "مساعد صوتي وبصري فوري",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = "اسأل بصوتك أو التقط الشاشة بضغطة واحدة للحصول على أقصر إجابة مباشرة مع النسخ التلقائي والتعلّم من تصحيحاتك.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Button(
            onClick = onNext,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("onboarding_next_step_1"),
        ) {
            Text(
                text = "التالي",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingApiKeyStep(
    selectedTier: ProviderTier,
    selectedProvider: AiProvider,
    apiKeyInput: String,
    customBaseUrlInput: String,
    showKey: Boolean,
    onSelectTier: (ProviderTier) -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onCustomBaseUrlChange: (String) -> Unit,
    onToggleShowKey: () -> Unit,
    onOpenBrowser: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onSaveAndContinue: () -> Unit,
    onSkipStep: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Key,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
            Text(
                text = "إعداد المزوّد والمفتاح",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Clean 2-button tier choice: مجاني / مدفوع
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ProviderTier.entries.forEach { tier ->
                val selected = selectedTier == tier
                Surface(
                    onClick = { onSelectTier(tier) },
                    shape = MaterialTheme.shapes.small,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("onboarding_tier_${tier.prefValue.lowercase()}"),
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

        // Free tier Gemini suggestion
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
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "ابدأ بـ Gemini مجاناً",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedButton(
                        onClick = onOpenBrowser,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("onboarding_open_aistudio_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInBrowser,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "احصل على مفتاح",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        // All providers shown with clear free-tier badge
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
                    testTag = "onboarding_provider_${provider.prefValue.lowercase()}",
                    onClick = { onSelectProvider(provider) },
                )
            }
        }

        // Key & optional Custom Base URL card
        Surface(
            shape = MaterialTheme.shapes.medium,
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
                        onValueChange = onCustomBaseUrlChange,
                        label = { Text("Base URL") },
                        placeholder = { Text("https://example.com/v1") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_custom_url_input"),
                    )
                }

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = onApiKeyChange,
                    label = { Text("مفتاح ${selectedProvider.displayNameAr}") },
                    placeholder = { Text(if (selectedProvider == AiProvider.GEMINI) "AIza..." else "API Key") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = onToggleShowKey) {
                            Icon(
                                imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showKey) "إخفاء" else "إظهار",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_api_key_input"),
                )

                OutlinedButton(
                    onClick = onPasteFromClipboard,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("onboarding_paste_clipboard_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "لصق",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        Button(
            onClick = onSaveAndContinue,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("onboarding_save_key_button"),
        ) {
            Text(
                text = "حفظ ومتابعة",
                style = MaterialTheme.typography.labelLarge,
            )
        }

        TextButton(
            onClick = onSkipStep,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("onboarding_skip_step_2_button"),
        ) {
            Text(
                text = "تخطي",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ProviderSelectionChip(
    provider: AiProvider,
    selected: Boolean,
    showFreeBadge: Boolean,
    testTag: String,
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
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = provider.displayNameAr,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (showFreeBadge) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = "مجاني",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingReadyStep(
    uiState: MainUiState,
    hasSavedKey: Boolean,
    onStartNow: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(56.dp),
        )

        Text(
            text = "أنت جاهز",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )

        OnboardingStatusRowCard(
            icon = Icons.Outlined.MenuBook,
            title = "المعجم العربي المدمج",
            subtitle = "جاهز (${uiState.lexiconStatus.bundledEntryCount} مدخل)",
            isHighlighted = uiState.lexiconStatus.isSeedLoaded,
        )

        OnboardingStatusRowCard(
            icon = Icons.Outlined.DocumentScanner,
            title = "قارئ النصوص (OCR)",
            subtitle = if (uiState.tessOcrReady) {
                "ara.traineddata جاهز ✓"
            } else {
                "التحليل البصري جاهز"
            },
            isHighlighted = uiState.tessOcrReady,
        )

        if (!hasSavedKey) {
            Text(
                text = "يمكنك إضافة مفتاح API لاحقاً من الإعدادات.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Button(
            onClick = onStartNow,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("onboarding_start_now_button"),
        ) {
            Text(
                text = "ابدأ الآن",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun OnboardingStatusRowCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    isHighlighted: Boolean,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isHighlighted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isHighlighted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
