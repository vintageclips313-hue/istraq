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
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.ui.IstraqDashboardScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.IstraqTheme
import com.example.ui.theme.isNighttimeByClock
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before setContent, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)

        val isNight = isNighttimeByClock()
        val systemBarStyle = if (isNight) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = systemBarStyle,
            navigationBarStyle = systemBarStyle,
        )

        setContent {
            IstraqTheme(darkTheme = isNight) {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                var pendingAutoStart by remember { mutableStateOf(false) }

                val documentPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val result = viewModel.importQuestionGuideFromUri(uri)
                        scope.launch {
                            if (result.success) {
                                snackbarHostState.showSnackbar(
                                    "تم تعلّم ${result.count} نوع من ${result.fileName}"
                                )
                            } else {
                                snackbarHostState.showSnackbar("تعذر قراءة أنواع الأسئلة من الملف")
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

                IstraqDashboardScreen(
                    uiState = uiState,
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
                    onImportFileClick = {
                        documentPickerLauncher.launch(
                            arrayOf("text/*", "application/json", "application/octet-stream")
                        )
                    },
                    onSelectMode = { mode -> viewModel.selectMode(mode) },
                    onToggleHamza = { viewModel.toggleHamza() },
                    onToggleGoogleSearch = { viewModel.toggleGoogleSearch() },
                    onClearLearnedTopics = { viewModel.clearLearnedTopics() },
                    onClearHistory = { viewModel.clearHistoryAndResetContext() },
                    onCopyHistoryItem = { answer -> viewModel.copyTextToClipboard(answer) },
                    onSaveApiSettings = { key, model, useSearch, thinkingMode ->
                        viewModel.saveApiSettings(key, model, useSearch, thinkingMode)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }
}
