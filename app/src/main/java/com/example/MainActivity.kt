package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.ui.IstraqDashboardScreen
import com.example.ui.MainViewModel
import com.example.ui.SplashScreen
import com.example.ui.theme.IstraqTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureAppCheck(this, intent)

        val darkBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(
            statusBarStyle = darkBarStyle,
            navigationBarStyle = darkBarStyle,
        )

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val isDarkTheme = uiState.isDarkTheme
            androidx.compose.runtime.SideEffect {
                val style = if (isDarkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            IstraqTheme(darkTheme = isDarkTheme) {
                val fetchedModels by viewModel.fetchedModels.collectAsStateWithLifecycle()
                val modelsFetchError by viewModel.modelsFetchError.collectAsStateWithLifecycle()
                val isFetchingModels by viewModel.isFetchingModels.collectAsStateWithLifecycle()
                val connectionTestState by viewModel.connectionTestState.collectAsStateWithLifecycle()
                val accountSessionState by viewModel.accountSessionState.collectAsStateWithLifecycle()
                val isAccountBusy by viewModel.isAccountBusy.collectAsStateWithLifecycle()
                val accountActionMessage by viewModel.accountActionMessage.collectAsStateWithLifecycle()
                val requiresReauthForDelete by viewModel.requiresReauthForDelete.collectAsStateWithLifecycle()
                val syncPreferences by viewModel.syncPreferences.collectAsStateWithLifecycle()
                val syncUiState by viewModel.syncUiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                var pendingAutoStart by remember { mutableStateOf(false) }
                var showSplash by rememberSaveable { mutableStateOf(true) }

                val documentPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val result = viewModel.importQuestionGuideFromUri(uri)
                        scope.launch {
                            if (result.success) {
                                snackbarHostState.showSnackbar(
                                    "تم استيراد حزمة ${result.fileName} (${result.count} نوع)"
                                )
                            } else {
                                snackbarHostState.showSnackbar(
                                    result.errorMessage.ifBlank { "صيغة الملف غير مدعومة، يُقبل ملف .json فقط" }
                                )
                            }
                        }
                    }
                }

                val exportMemoryLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri != null) {
                        val exportedCount = viewModel.exportLearnedMemoryToUri(uri)
                        scope.launch {
                            if (exportedCount >= 0) {
                                snackbarHostState.showSnackbar("تم تصدير $exportedCount مثالاً بنجاح")
                            } else {
                                snackbarHostState.showSnackbar("تعذر تصدير الذاكرة")
                            }
                        }
                    }
                }

                val importMemoryLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val result = viewModel.importLearnedMemoryFromUri(uri)
                        scope.launch {
                            if (result.success) {
                                snackbarHostState.showSnackbar(
                                    "تم استيراد ${result.count} مثالاً إلى الذاكرة"
                                )
                            } else {
                                snackbarHostState.showSnackbar("تعذر استيراد ملف الذاكرة (JSON)")
                            }
                        }
                    }
                }

                fun launchOverlaySettings(
                    overlayLauncher: androidx.activity.result.ActivityResultLauncher<Intent>
                ) {
                    val overlayIntent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    overlayLauncher.launch(overlayIntent)
                }

                val overlayLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    viewModel.refreshPermissions()
                    if (Settings.canDrawOverlays(this@MainActivity) && pendingAutoStart) {
                        pendingAutoStart = false
                        viewModel.startFloatingService()
                    } else {
                        pendingAutoStart = false
                    }
                }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissions()
                    if (pendingAutoStart) {
                        if (!Settings.canDrawOverlays(this@MainActivity)) {
                            launchOverlaySettings(overlayLauncher)
                        } else {
                            pendingAutoStart = false
                            viewModel.startFloatingService()
                        }
                    }
                }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.refreshPermissions()
                    if (granted && pendingAutoStart) {
                        val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        if (needsNotif) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else if (!Settings.canDrawOverlays(this@MainActivity)) {
                            launchOverlaySettings(overlayLauncher)
                        } else {
                            pendingAutoStart = false
                            viewModel.startFloatingService()
                        }
                    } else if (!granted) {
                        pendingAutoStart = false
                        Toast.makeText(
                            this@MainActivity,
                            "صلاحية الميكروفون مطلوبة لالتقاط السؤال الصوتي",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                fun startFloatingFlow() {
                    val hasMic = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!hasMic) {
                        pendingAutoStart = true
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        return
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val hasNotif = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!hasNotif) {
                            pendingAutoStart = true
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            return
                        }
                    }

                    if (!Settings.canDrawOverlays(this@MainActivity)) {
                        pendingAutoStart = true
                        launchOverlaySettings(overlayLauncher)
                        return
                    }

                    pendingAutoStart = false
                    viewModel.startFloatingService()
                }

                if (showSplash) {
                    SplashScreen(onFinished = { showSplash = false })
                } else {
                    IstraqDashboardScreen(
                        uiState = uiState,
                        fetchedModels = fetchedModels,
                        isFetchingModels = isFetchingModels,
                        connectionTestState = connectionTestState,
                        sessionContextUseCase = viewModel.sessionContextUseCase,
                        snackbarHostState = snackbarHostState,
                        onStartFloatingClick = { startFloatingFlow() },
                        onStopFloatingClick = { viewModel.stopFloatingService() },
                        onRequestMicPermission = {
                            pendingAutoStart = false
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onRequestOverlayPermission = {
                            pendingAutoStart = false
                            launchOverlaySettings(overlayLauncher)
                        },
                        onOpenAccessibilitySettings = {
                            // Accessibility service removed for Play Protect compliance.
                        },
                        onOpenAppInfoSettings = {
                            runCatching {
                                startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:$packageName")
                                    )
                                )
                            }
                        },
                        onImportFileClick = {
                            documentPickerLauncher.launch(
                                arrayOf("text/*", "application/json", "application/octet-stream")
                            )
                        },
                        onExportMemoryClick = {
                            exportMemoryLauncher.launch("istraq_memory.json")
                        },
                        onImportMemoryClick = {
                            importMemoryLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                        },
                        onSelectMode = { mode -> viewModel.selectMode(mode) },
                        onClearLearnedTopics = { viewModel.clearLearnedTopics() },
                        onUpdateLearnedExample = { example -> viewModel.updateLearnedExample(example) },
                        onDeleteLearnedExample = { id -> viewModel.deleteLearnedExample(id) },
                        onClearLearnedExamples = { viewModel.clearLearnedExamples() },
                        onClearHistory = { viewModel.clearHistoryAndResetContext() },
                        onCopyText = { text -> viewModel.copyTextToClipboard(text) },
                        onClearCrashLog = { viewModel.clearCrashLog() },
                        modelsFetchError = modelsFetchError,
                        accountBackendLabel = viewModel.accountBackendLabel,
                        accountSessionState = accountSessionState,
                        isGoogleSignInAvailable = viewModel.isGoogleSignInAvailable,
                        isAccountBusy = isAccountBusy,
                        accountActionMessage = accountActionMessage,
                        requiresReauthForDelete = requiresReauthForDelete,
                        syncPreferences = syncPreferences,
                        syncUiState = syncUiState,
                        onUpdateSyncPreferences = { updated -> viewModel.updateSyncPreferences(updated) },
                        onSyncNow = {
                            viewModel.syncNow { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            }
                        },
                        onRestoreFromCloud = {
                            viewModel.restoreFromCloud { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            }
                        },
                        onSignInWithGoogle = {
                            viewModel.signInWithGoogle(this@MainActivity) { message ->
                                scope.launch {
                                    snackbarHostState.showSnackbar(message)
                                }
                            }
                        },
                        onSignOutAccount = {
                            viewModel.signOutAccount { message ->
                                scope.launch {
                                    snackbarHostState.showSnackbar(message)
                                }
                            }
                        },
                        onDeleteAccountAndAllData = {
                            viewModel.deleteAccountAndAllData { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            }
                        },
                        onReauthAndDeleteAccount = {
                            viewModel.reauthenticateAndDeleteAccount(this@MainActivity) { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            }
                        },
                        onDeleteAllLocalData = { viewModel.deleteAllLocalData() },
                        onFetchModels = { provider, key, baseUrl ->
                            viewModel.fetchModels(provider, key, baseUrl)
                        },
                        onTestConnection = { provider, key, model, baseUrl ->
                            viewModel.testConnection(provider, key, model, baseUrl)
                        },
                        onClearConnectionTest = { viewModel.clearConnectionTest() },
                        onSkipOnboarding = { viewModel.completeOnboarding() },
                        onOpenAiStudioKeyPage = {
                            runCatching {
                                startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://openrouter.ai/keys"),
                                    )
                                )
                            }.onFailure {
                                Toast.makeText(
                                    this@MainActivity,
                                    "تعذر فتح المتصفح، افتح openrouter.ai/keys يدوياً",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        onOpenProviderKeyUrl = { url ->
                            val clean = url.trim()
                            if (clean.startsWith("https://")) {
                                runCatching {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean)))
                                }.onFailure {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "تعذر فتح المتصفح، انسخ الرابط يدوياً",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                        onReadClipboard = { viewModel.readClipboardText() },
                        onSaveOnboardingProviderConfig = { tier, provider, key, baseUrl ->
                            viewModel.saveOnboardingProviderConfig(tier, provider, key, baseUrl)
                        },
                        onFinishOnboarding = { viewModel.completeOnboarding() },
                        onReplayOnboarding = { viewModel.openOnboardingReplay() },
                        onToggleRiddlesMode = { enabled -> viewModel.setRiddlesModeEnabled(enabled) },
                        onToggleMultiAnswerMode = { enabled -> viewModel.setMultiAnswerModeEnabled(enabled) },
                        onSaveAllSettings = { providerTier, provider, key, model, baseUrl, voiceMode, captureMode, showShot, pillScale, pillAlpha, removeHamza, riddlesModeEnabled, multiAnswerModeEnabled, useSearch, thinkingMode, autoStop, manualTopic ->
                            viewModel.saveAllSettings(
                                providerTier = providerTier,
                                provider = provider,
                                apiKey = key,
                                modelName = model,
                                customBaseUrl = baseUrl,
                                voiceInputMode = voiceMode,
                                screenCaptureMode = captureMode,
                                showScreenshotInPill = showShot,
                                pillScale = pillScale,
                                pillAlpha = pillAlpha,
                                removeHamza = removeHamza,
                                riddlesModeEnabled = riddlesModeEnabled,
                                multiAnswerModeEnabled = multiAnswerModeEnabled,
                                useGoogleSearch = useSearch,
                                thinkingMode = thinkingMode,
                                autoStopOnSilence = autoStop,
                                manualTopic = manualTopic,
                            )
                        },
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = { viewModel.setDarkTheme(!isDarkTheme) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }
}
