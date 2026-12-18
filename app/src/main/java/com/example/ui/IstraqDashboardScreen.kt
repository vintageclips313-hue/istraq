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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.usecase.ManageSessionContextUseCase
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IstraqDashboardScreen(
    uiState: MainUiState,
    sessionContextUseCase: ManageSessionContextUseCase,
    snackbarHostState: SnackbarHostState,
    onStartFloatingClick: () -> Unit,
    onStopFloatingClick: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onImportFileClick: () -> Unit,
    onSelectMode: (String) -> Unit,
    onToggleHamza: () -> Unit,
    onToggleGoogleSearch: () -> Unit,
    onClearLearnedTopics: () -> Unit,
    onClearHistory: () -> Unit,
    onCopyHistoryItem: (String) -> Unit,
    onSaveApiSettings: (String, String, Boolean, ThinkingMode) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showKnowledgeSheet by remember { mutableStateOf(false) }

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
                    verticalArrangement = Arrangement.spacedBy(34.dp),
                ) {
                    HeroHeader(
                        isServiceRunning = uiState.isServiceRunning,
                        learnedCount = uiState.learnedTopics.size,
                        onOpenKnowledge = { showKnowledgeSheet = true },
                        onOpenSettings = { showSettingsSheet = true },
                    )

                    PrimaryControlBlock(
                        uiState = uiState,
                        onStartFloatingClick = onStartFloatingClick,
                        onStopFloatingClick = onStopFloatingClick,
                        onRequestMicPermission = onRequestMicPermission,
                        onRequestOverlayPermission = onRequestOverlayPermission,
                        onImportFileClick = onImportFileClick,
                        onToggleHamza = onToggleHamza,
                        onToggleGoogleSearch = onToggleGoogleSearch,
                        onOpenKnowledge = { showKnowledgeSheet = true },
                        onOpenSettings = { showSettingsSheet = true },
                    )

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
                            onCopyHistoryItem(answer)
                            scope.launch {
                                snackbarHostState.showSnackbar("تم النسخ")
                            }
                        },
                    )

                    Spacer(modifier = Modifier.height(21.dp))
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
                    LearnedTopicsSheetContent(
                        learnedTopics = uiState.learnedTopics,
                        importedFileName = uiState.importedFileName,
                        manualTopic = uiState.manualTopic,
                        sessionContextUseCase = sessionContextUseCase,
                        onImportFileClick = {
                            showKnowledgeSheet = false
                            onImportFileClick()
                        },
                        onSelectMode = { mode ->
                            onSelectMode(mode)
                        },
                        onClearLearned = {
                            onClearLearnedTopics()
                            scope.launch {
                                snackbarHostState.showSnackbar("تم مسح الأنواع المكتسبة")
                            }
                        },
                    )
                }
            }

            if (showSettingsSheet) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showSettingsSheet = false },
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    ApiSettingsSheetContent(
                        currentApiKey = uiState.apiKey,
                        currentModelName = uiState.modelName,
                        currentUseGoogleSearch = uiState.useGoogleSearch,
                        currentThinkingMode = uiState.thinkingMode,
                        onSave = { key, model, useSearch, thinkingMode ->
                            onSaveApiSettings(key, model, useSearch, thinkingMode)
                            showSettingsSheet = false
                            scope.launch {
                                snackbarHostState.showSnackbar("تم حفظ الإعدادات")
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroHeader(
    isServiceRunning: Boolean,
    learnedCount: Int,
    onOpenKnowledge: () -> Unit,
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

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = onOpenKnowledge,
                    modifier = Modifier.testTag("knowledge_sheet_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoStories,
                        contentDescription = "أنواع الأسئلة المتعلمة ($learnedCount)",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("api_settings_header"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "إعدادات النموذج",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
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

        Spacer(modifier = Modifier.height(13.dp))

        Text(
            text = "يتعلّم نوع السؤال تلقائياً ويُجيب بأقل كلمات",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PrimaryControlBlock(
    uiState: MainUiState,
    onStartFloatingClick: () -> Unit,
    onStopFloatingClick: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onImportFileClick: () -> Unit,
    onToggleHamza: () -> Unit,
    onToggleGoogleSearch: () -> Unit,
    onOpenKnowledge: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(13.dp),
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Surface(
                onClick = onImportFileClick,
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1.618f)
                    .height(54.dp)
                    .testTag("import_guide_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (uiState.learnedTopics.isEmpty()) {
                            "استيراد ملف أسئلة"
                        } else {
                            "تعلّم ${uiState.learnedTopics.size} نوع"
                        },
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                onClick = onToggleHamza,
                shape = MaterialTheme.shapes.small,
                color = if (uiState.removeHamza) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    1.dp,
                    if (uiState.removeHamza) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .testTag("hamza_toggle"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = if (uiState.removeHamza) "بلا همزات" else "مع همزات",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = if (uiState.removeHamza) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Surface(
                onClick = onToggleGoogleSearch,
                shape = MaterialTheme.shapes.small,
                color = if (uiState.useGoogleSearch) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    1.dp,
                    if (uiState.useGoogleSearch) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .weight(1.618f)
                    .height(50.dp)
                    .testTag("google_search_toggle"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = if (uiState.useGoogleSearch) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (uiState.useGoogleSearch) "بحث Google: مفعّل" else "بحث Google: متوقف",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (uiState.useGoogleSearch) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                onClick = onOpenSettings,
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("thinking_mode_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = uiState.thinkingMode.labelAr,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (uiState.learnedTopics.isNotEmpty() || uiState.manualTopic != PreferencesSnapshot.MODE_AUTO) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClick = onOpenKnowledge)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val activeLabel = if (uiState.manualTopic == PreferencesSnapshot.MODE_AUTO) {
                    "التصنيف: تلقائي من أسئلتك"
                } else {
                    "مثبّت على: ${uiState.manualTopic}"
                }
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "عرض الأنواع ←",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    .padding(vertical = 34.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "اسأل بصوتك وسيتعلّم استراق أسلوبك تلقائياً",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                history.forEachIndexed { index, item ->
                    val style = sessionContextUseCase.styleFor(item.topic)
                    val seconds = String.format(Locale.US, "%.1f", item.elapsedMs / 1000.0)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCopyItem(item.answer) }
                            .padding(vertical = 18.dp)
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
                                    text = "${seconds} ث",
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

@Composable
private fun LearnedTopicsSheetContent(
    learnedTopics: List<LearnedTopic>,
    importedFileName: String,
    manualTopic: String,
    sessionContextUseCase: ManageSessionContextUseCase,
    onImportFileClick: () -> Unit,
    onSelectMode: (String) -> Unit,
    onClearLearned: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 21.dp, end = 21.dp, bottom = 34.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "الأنواع المتعلمة ودليل الأسئلة",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (learnedTopics.isNotEmpty()) {
                IconButton(onClick = onClearLearned) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "مسح المكتسب",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Button(
            onClick = onImportFileClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Icon(imageVector = Icons.Outlined.UploadFile, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "إضافة ملف أنواع الأسئلة (.txt / .json / .csv)",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            )
        }

        if (importedFileName.isNotBlank()) {
            Text(
                text = "الملف المستورد: $importedFileName",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val isAuto = manualTopic == PreferencesSnapshot.MODE_AUTO
                Surface(
                    onClick = { onSelectMode(PreferencesSnapshot.MODE_AUTO) },
                    shape = MaterialTheme.shapes.small,
                    color = if (isAuto) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.height(48.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = "تلقائي (يتعلّم مباشرة)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            items(learnedTopics) { topic ->
                val selected = manualTopic == topic.name
                Surface(
                    onClick = { onSelectMode(topic.name) },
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
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = topic.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        if (learnedTopics.isEmpty()) {
            Text(
                text = "لم يتم استيراد ملف أو تسجيل أسئلة بعد. أضف ملفاً يحتوي أسماء الأنواع وأمثلة لصياغة الأسئلة، أو اطرح سؤالاً صوتياً وسيتعلّم التطبيق تلقائياً.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(learnedTopics) { entry ->
                    val style = sessionContextUseCase.styleFor(entry.name)
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color(style.accentHex),
                                )
                                Text(
                                    text = if (entry.fromFile) "من ملف" else "${entry.hitCount} سؤال",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (entry.patterns.isNotEmpty()) {
                                Text(
                                    text = "كيف يُسأل: ${entry.patterns.joinToString(" • ")}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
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
private fun ApiSettingsSheetContent(
    currentApiKey: String,
    currentModelName: String,
    currentUseGoogleSearch: Boolean,
    currentThinkingMode: ThinkingMode,
    onSave: (String, String, Boolean, ThinkingMode) -> Unit,
) {
    var apiKeyInput by remember(currentApiKey) { mutableStateOf(currentApiKey) }
    var modelInput by remember(currentModelName) { mutableStateOf(currentModelName) }
    var useGoogleSearchInput by remember(currentUseGoogleSearch) { mutableStateOf(currentUseGoogleSearch) }
    var thinkingModeInput by remember(currentThinkingMode) { mutableStateOf(currentThinkingMode) }
    var showKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 21.dp, end = 21.dp, bottom = 34.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "إعدادات النموذج والبحث",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "v2.0",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Text(
            text = if (currentApiKey.isBlank()) {
                "الوضع الافتراضي: Firebase AI Logic يعمل مباشرة بدون مفتاح"
            } else {
                "الوضع الحالي: مفتاح Gemini مخصص"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                1.dp,
                if (useGoogleSearchInput) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "البحث المباشر في Google",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "التحقق اللحظي من الحقائق مع تراجع تلقائي عند الحاجة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = useGoogleSearchInput,
                    onCheckedChange = { useGoogleSearchInput = it },
                    modifier = Modifier.testTag("settings_google_search_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "مستوى التفكير والفهم",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThinkingMode.entries.forEach { mode ->
                    val selected = thinkingModeInput == mode
                    Surface(
                        onClick = {
                            thinkingModeInput = mode
                            if (mode == ThinkingMode.BALANCED) {
                                useGoogleSearchInput = true
                            }
                        },
                        shape = MaterialTheme.shapes.small,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("thinking_mode_${mode.prefValue.lowercase()}"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        ) {
                            Text(
                                text = mode.labelAr,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it },
            label = { Text("مفتاح Gemini API (اختياري)") },
            placeholder = { Text("اتركه فارغاً لاستخدام Firebase الافتراضي") },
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

        OutlinedTextField(
            value = modelInput,
            onValueChange = { modelInput = it },
            label = { Text("اسم النموذج") },
            supportingText = {
                Text(text = "الأسرع: ${PreferencesSnapshot.DEFAULT_MODEL}")
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("model_name_input"),
        )

        Button(
            onClick = {
                val cleanModel = modelInput.trim().ifEmpty { PreferencesSnapshot.DEFAULT_MODEL }
                onSave(apiKeyInput.trim(), cleanModel, useGoogleSearchInput, thinkingModeInput)
            },
            modifier = Modifier
                .fillMaxWidth()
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
            )
        }
    }
}
