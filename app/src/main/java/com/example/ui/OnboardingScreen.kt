package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.ui.components.IstraqBrandMark
import com.example.ui.components.IstraqCard
import com.example.ui.components.IstraqFeedbackBanner
import com.example.ui.components.IstraqIconBadge
import com.example.ui.components.IstraqPrimaryButton
import com.example.ui.components.IstraqProviderSummaryCard
import com.example.ui.components.IstraqSecondaryButton
import com.example.ui.components.IstraqStatusPill
import com.example.ui.components.IstraqTone
import com.example.ui.components.IstraqTrustNote
import com.example.ui.theme.IstraqRadius
import com.example.ui.theme.IstraqSpacing
import com.example.ui.theme.IstraqTheme
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    uiState: MainUiState,
    onSkipAll: () -> Unit,
    onOpenApiKeyPage: () -> Unit,
    onOpenProviderKeyUrl: (String) -> Unit = { _ -> onOpenApiKeyPage() },
    onReadClipboard: () -> String,
    onSaveProviderConfig: (ProviderTier, AiProvider, String, String) -> Unit,
    onFinish: () -> Unit,
) {
    val c = IstraqTheme.colors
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
                        .fillMaxSize()
                        .widthIn(max = IstraqSpacing.maxContentWidth)
                        .padding(horizontal = IstraqSpacing.screenHorizontal, vertical = 14.dp),
                ) {
                    // Progress header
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
                                        .height(6.dp)
                                        .width(if (active) 28.dp else 10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                active -> c.gold
                                                completed -> c.success
                                                else -> c.hairlineStrong
                                            }
                                        ),
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$currentStep / 3",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textSecondary,
                            )
                        }

                        TextButton(
                            onClick = onSkipAll,
                            modifier = Modifier.testTag("onboarding_skip_top_button"),
                        ) {
                            Text(
                                text = "تجاوز",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = c.gold,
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
                            transitionSpec = {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                            },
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
                                    onSelectTier = { selectedTier = it },
                                    onSelectProvider = { provider ->
                                        selectedProvider = provider
                                        apiKeyInput = uiState.providerApiKeys[provider].orEmpty()
                                    },
                                    onApiKeyChange = { apiKeyInput = it },
                                    onCustomBaseUrlChange = { customBaseUrlInput = it },
                                    onToggleShowKey = { showKey = !showKey },
                                    onOpenBrowser = {
                                        val url = selectedProvider.apiKeyUrl
                                        if (url.isNotBlank()) onOpenProviderKeyUrl(url) else onOpenApiKeyPage()
                                    },
                                    onPasteFromClipboard = {
                                        val pasted = onReadClipboard().trim()
                                        if (pasted.isNotEmpty()) {
                                            apiKeyInput = pasted
                                            scope.launch { snackbarHostState.showSnackbar("تم اللصق") }
                                        } else {
                                            scope.launch { snackbarHostState.showSnackbar("الحافظة فارغة") }
                                        }
                                    },
                                    onSaveAndContinue = {
                                        val clean = apiKeyInput.trim()
                                        if (clean.isEmpty()) {
                                            scope.launch { snackbarHostState.showSnackbar("أدخل المفتاح أو اضغط تخطي") }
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
    val c = IstraqTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IstraqBrandMark(
                modifier = Modifier
                    .width(96.dp)
                    .height(48.dp),
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary,
                textAlign = TextAlign.Center,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "إجابة سريعة، دون تشويش",
                style = MaterialTheme.typography.headlineMedium,
                color = c.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "مساعدك الصوتي والبصري العائم المصمّم للغة العربية بسرعة ودقة عالية.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
        }

        IstraqCard {
            OnboardingPillarRow(
                icon = Icons.Outlined.GraphicEq,
                title = "اسأل بصوتك فوراً",
                subtitle = "اضغط الكبسولة العائمة واحصل على أقصر إجابة مباشرة مع نسخ تلقائي.",
            )
            OnboardingPillarRow(
                icon = Icons.Outlined.PhotoCamera,
                title = "تحليل لقطة الشاشة",
                subtitle = "التقط أي سؤال أو صورة من الشاشة، ثم ناقش الإجابة صوتياً أو نصياً.",
            )
            OnboardingPillarRow(
                icon = Icons.Outlined.Lock,
                title = "محلي وآمن بالكامل",
                subtitle = "تعمل جميع الميزات دون تسجيل دخول، ومفاتيحك مشفّرة داخل جهازك.",
            )
        }

        IstraqPrimaryButton(
            text = "متابعة الإعداد",
            onClick = onNext,
            modifier = Modifier.testTag("onboarding_next_step_1"),
        )
    }
}

@Composable
private fun OnboardingPillarRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    val c = IstraqTheme.colors
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IstraqIconBadge(icon = icon, tone = IstraqTone.GOLD, size = 40.dp, iconSize = 20.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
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
    val c = IstraqTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IstraqIconBadge(icon = Icons.Outlined.Key, tone = IstraqTone.GOLD, size = 44.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "اختر المزوّد والمفتاح",
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.textPrimary,
                )
                Text(
                    text = "يمكنك تغييره أو إضافة مزوّد آخر لاحقاً من الإعدادات.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
            }
        }

        // Segmented Tier Switch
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
                            .testTag("onboarding_tier_${tier.prefValue.lowercase()}"),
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
                            text = "مفتاح واحد للوصول لنماذج مجانية (:free) ومدفوعة",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    IstraqSecondaryButton(
                        text = "احصل عليه",
                        icon = Icons.Outlined.OpenInBrowser,
                        onClick = onOpenBrowser,
                        modifier = Modifier.testTag("onboarding_open_aistudio_button"),
                    )
                }
            }
        }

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

        IstraqProviderSummaryCard(
            provider = selectedProvider,
            onOpenApiKeyUrl = { onOpenBrowser() },
        )

        IstraqCard {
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
                        .testTag("onboarding_custom_url_input"),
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
                    .testTag("onboarding_api_key_input"),
            )

            IstraqSecondaryButton(
                text = "لصق من الحافظة",
                icon = Icons.Outlined.ContentPaste,
                onClick = onPasteFromClipboard,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("onboarding_paste_clipboard_button"),
            )

            IstraqTrustNote(
                text = "يُشفّر مفتاحك محلياً عبر Android Keystore ولا يُرسل أو يُزامَن مع السحابة إطلاقاً.",
            )
        }

        IstraqPrimaryButton(
            text = "حفظ ومتابعة",
            onClick = onSaveAndContinue,
            modifier = Modifier.testTag("onboarding_save_key_button"),
        )

        TextButton(
            onClick = onSkipStep,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("onboarding_skip_step_2_button"),
        ) {
            Text(
                text = "تخطي وإضافة المفتاح لاحقاً",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = c.textSecondary,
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
    val c = IstraqTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(IstraqRadius.control),
        color = if (selected) c.goldSoft else c.surface,
        border = BorderStroke(1.dp, if (selected) c.gold else c.hairline),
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
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) c.gold else c.textPrimary,
                maxLines = 1,
            )
            if (showFreeBadge) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = c.successSoft,
                ) {
                    Text(
                        text = "مجاني",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = c.success,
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
    val c = IstraqTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IstraqIconBadge(
            icon = Icons.Outlined.CheckCircle,
            tone = IstraqTone.SUCCESS,
            size = 64.dp,
            iconSize = 34.dp,
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "كل شيء جاهز للانطلاق",
                style = MaterialTheme.typography.headlineMedium,
                color = c.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "يمكنك تخصيص الصوت، الكبسولة، والأدلة في أي وقت.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
        }

        IstraqCard {
            OnboardingStatusRow(
                icon = Icons.Outlined.GraphicEq,
                title = "الصوت المحلي (Vosk)",
                subtitle = if (uiState.voskReady) "محرك Vosk العربي جاهز دون إنترنت" else "يعمل التفريغ الفوري أو عبر المزوّد النشط",
                tone = if (uiState.voskReady) IstraqTone.SUCCESS else IstraqTone.INFO,
            )
            OnboardingStatusRow(
                icon = Icons.Outlined.PhotoCamera,
                title = "التقاط الشاشة داخل الكبسولة",
                subtitle = "متاح مباشرة من الكبسولة العائمة مع مناقشة الإجابة",
                tone = IstraqTone.GOLD,
            )
            OnboardingStatusRow(
                icon = Icons.Outlined.CloudOff,
                title = "العمل دون حساب",
                subtitle = "تعمل جميع ميزات التطبيق دون حساب، وتسجيل دخول Google اختياري للمزامنة.",
                tone = IstraqTone.GOLD,
            )
        }

        if (!hasSavedKey) {
            IstraqFeedbackBanner(
                message = "لم تُضف مفتاح API بعد. يمكنك إضافته واختباره من تبويب «الذكاء الاصطناعي» داخل الإعدادات.",
                tone = IstraqTone.WARNING,
            )
        }

        IstraqPrimaryButton(
            text = "ابدأ استخدام استراق",
            onClick = onStartNow,
            modifier = Modifier.testTag("onboarding_start_now_button"),
        )
    }
}

@Composable
private fun OnboardingStatusRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tone: IstraqTone,
) {
    val c = IstraqTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IstraqIconBadge(icon = icon, tone = tone, size = 40.dp, iconSize = 20.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
            )
        }
        IstraqStatusPill(
            label = if (tone == IstraqTone.SUCCESS) "جاهز" else "نشط",
            tone = tone,
        )
    }
}
