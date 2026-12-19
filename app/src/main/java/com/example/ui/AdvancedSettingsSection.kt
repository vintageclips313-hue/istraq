package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AppSettingsAlt
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProvider
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceInputMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AdvancedSettingsSectionContent(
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
    voiceModeInput: VoiceInputMode,
    autoStopInput: Boolean,
    useLocalOcrInput: Boolean,
    manualTopicInput: String,
    pillScaleInput: Float,
    pillAlphaInput: Float,
    onSelectProvider: (AiProvider) -> Unit,
    onCustomBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onFetchModels: () -> Unit,
    onTestConnection: () -> Unit,
    onThinkingModeChange: (ThinkingMode) -> Unit,
    onGoogleSearchChange: (Boolean) -> Unit,
    onVoiceModeChange: (VoiceInputMode) -> Unit,
    onAutoStopChange: (Boolean) -> Unit,
    onUseLocalOcrChange: (Boolean) -> Unit,
    onImportTessDataClick: () -> Unit,
    onManualTopicChange: (String) -> Unit,
    onImportLexiconClick: () -> Unit,
    onDeleteLexiconClick: () -> Unit,
    onPillScaleChange: (Float) -> Unit,
    onPillAlphaChange: (Float) -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCopyCrashLog: (String) -> Unit,
    onClearCrashLog: () -> Unit,
) {
    val countFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Multi-Provider & Model
        SettingsSectionHeader("مزوّد الذكاء الاصطناعي والنموذج")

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
                SettingsChoiceChip(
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

        // 2. Thinking Mode & Web Search
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        SettingsSectionHeader("مستوى التفكير والبحث")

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
                title = "البحث المباشر في Google",
                subtitle = "التحقق من المعاني والمعاجم العربية الموثوقة مع تراجع تلقائي عند الخطأ",
                checked = useGoogleSearchInput,
                testTag = "settings_google_search_switch",
                onCheckedChange = onGoogleSearchChange,
            )
        } else {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "بحث Google المباشر متاح حصراً مع Gemini، ويُتجاوز تلقائياً مع ${selectedProvider.displayNameAr}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        // 3. Voice / Offline STT & VAD
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        SettingsSectionHeader("الصوت والتفريغ المحلي (STT)")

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
                    text = buildString {
                        append(if (uiState.voskReady) "محرك Vosk العربي: جاهز بدون نت ✓" else "محرك STT الاحتياطي: أندرويد الفوري (0 MB)")
                        if (whisperActive) append(" • Whisper جاهز")
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (uiState.voskReady || whisperActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "عند تفعيل STT يتم تفريغ الكلام محلياً وإرسال النص الصافي فقط مع إظهاره في «المسموع».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SettingsToggleCard(
            title = "الإيقاف التلقائي عند الصمت (VAD)",
            subtitle = "إرسال التسجيل تلقائياً بعد ~1.5 ثانية من الصمت",
            checked = autoStopInput,
            testTag = "settings_vad_switch",
            onCheckedChange = onAutoStopChange,
        )

        // 4. Local Arabic OCR (Tesseract4Android)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        SettingsSectionHeader("قراءة النصوص محلياً (Tesseract OCR)")

        SettingsToggleCard(
            title = "استخراج نص الصورة محلياً أولاً",
            subtitle = if (uiState.tessOcrReady) {
                "ara.traineddata جاهز ✓ — يُرسل النص فقط عند نجاح الاستخراج"
            } else {
                "يلزم ملف ara.traineddata، وإلا تُرسل الصورة مباشرة للتحليل البصري"
            },
            checked = useLocalOcrInput,
            testTag = "settings_local_ocr_switch",
            onCheckedChange = onUseLocalOcrChange,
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
            Icon(
                imageVector = Icons.Outlined.DocumentScanner,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (uiState.tessOcrReady) "تحديث ملف ara.traineddata" else "استيراد ملف ara.traineddata",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }

        // 5. Topic Pinning (if imported/learned topics exist)
        val selectableTopics = remember(uiState.learnedTopics) {
            uiState.learnedTopics.map { it.name }.distinct()
        }
        if (selectableTopics.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            SettingsSectionHeader("تحديد النوع النشط")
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

        // 6. Floating Pill Appearance
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        SettingsSectionHeader("حجم وشفافية الكبسولة العائمة")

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

        // 7. SQLite Arabic Lexicon (.db)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        SettingsSectionHeader("المعجم العربي المحلي (.db)")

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
                        tint = if (uiState.lexiconStatus.isLoaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (uiState.lexiconStatus.isLoaded) {
                            "متصل: ${uiState.lexiconStatus.fileName} (${countFmt.format(uiState.lexiconStatus.wordCount)} كلمة)"
                        } else {
                            "الفهرس المدمج (فصحى + لهجات + نادرة) نشط • .db اختياري"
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

        // 8. Restricted Settings Guide (Android 13+)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        SettingsSectionHeader("تجاوز الإعدادات المقيدة (Android 13+)")

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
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

        // 9. Crash Log Viewer
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        SettingsSectionHeader("آخر خطأ مسجّل")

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
                        tint = if (uiState.lastCrashLog.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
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
                        text = "لا توجد أعطال مسجّلة حتى الآن.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
fun SettingsToggleCard(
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
fun SettingsChoiceChip(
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
