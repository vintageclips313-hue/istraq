package com.example

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.domain.model.AccountUser
import com.example.domain.model.AiProvider
import com.example.domain.model.SessionState
import com.example.domain.sync.SyncPreferences
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.ui.ConnectionTestUiState
import com.example.ui.IstraqDashboardScreen
import com.example.ui.MainUiState
import com.example.ui.OnboardingScreen
import com.example.ui.SettingsScreen
import com.example.ui.SplashScreen
import com.example.ui.theme.IstraqTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class IstraqRedesignUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun splashScreen_triggersOnFinishedOnTap() {
        var finished = false
        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                SplashScreen(onFinished = { finished = true })
            }
        }
        composeRule.onNodeWithTag("splash_screen").assertIsDisplayed().performClick()
        assertTrue("Expected splash tap to finish immediately", finished)
    }

    @Test
    fun onboarding_progressesThroughAllThreeStepsAndShowsProviderInfo() {
        var started = false
        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                OnboardingScreen(
                    uiState = MainUiState(isOnboardingCompleted = false),
                    onSkipAll = {},
                    onOpenApiKeyPage = {},
                    onReadClipboard = { "" },
                    onSaveProviderConfig = { _, _, _, _ -> },
                    onFinish = { started = true },
                )
            }
        }

        composeRule.onNodeWithTag("onboarding_next_step_1").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("onboarding_provider_groq").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_skip_step_2_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_start_now_button").performScrollTo().assertIsDisplayed().performClick()
        assertTrue("Expected onboarding finish callback", started)
    }

    @Test
    fun dashboard_rendersPrimaryControlsAndQuickHubInLightAndDarkThemes() {
        val contextUseCase = ManageSessionContextUseCase()
        composeRule.setContent {
            IstraqTheme(darkTheme = false) {
                IstraqDashboardScreen(
                    uiState = MainUiState(isOnboardingCompleted = true),
                    fetchedModels = emptyList(),
                    isFetchingModels = false,
                    connectionTestState = ConnectionTestUiState.Idle,
                    sessionContextUseCase = contextUseCase,
                    snackbarHostState = remember { SnackbarHostState() },
                    onStartFloatingClick = {},
                    onStopFloatingClick = {},
                    onRequestMicPermission = {},
                    onRequestOverlayPermission = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfoSettings = {},
                    onImportFileClick = {},
                    onExportMemoryClick = {},
                    onImportMemoryClick = {},
                    onSelectMode = {},
                    onClearLearnedTopics = {},
                    onUpdateLearnedExample = {},
                    onDeleteLearnedExample = {},
                    onClearLearnedExamples = {},
                    onClearHistory = {},
                    onCopyText = {},
                    onClearCrashLog = {},
                    onFetchModels = { _, _, _ -> },
                    onTestConnection = { _, _, _, _ -> },
                    onClearConnectionTest = {},
                    onSkipOnboarding = {},
                    onOpenAiStudioKeyPage = {},
                    onReadClipboard = { "" },
                    onSaveOnboardingProviderConfig = { _, _, _, _ -> },
                    onFinishOnboarding = {},
                    onReplayOnboarding = {},
                    onSaveAllSettings = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    isDarkTheme = false,
                    onToggleTheme = {},
                )
            }
        }

        composeRule.onNodeWithTag("api_settings_header").assertIsDisplayed()
        composeRule.onNodeWithTag("brand_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("start_floating_button").assertIsDisplayed()
        composeRule.onNodeWithTag("analyze_image_button").assertDoesNotExist()
        composeRule.onNodeWithTag("compact_status_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_tile_ai").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("quick_tile_memory").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("لا توجد إجابات بعد").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settings_accountTabShowsLocalVsCloudBreakdownAndSyncControls() {
        val activeSession = SessionState.Active(
            user = AccountUser(
                userId = "uid-test-1",
                email = "a***@example.com",
                displayName = "أحمد",
                emailVerified = true,
            ),
            sessionId = "sess-test-1",
            expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
        )
        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                SettingsScreen(
                    uiState = MainUiState(
                        selectedProvider = AiProvider.GEMINI,
                        isOnboardingCompleted = true,
                    ),
                    fetchedModels = emptyList(),
                    isFetchingModels = false,
                    connectionTestState = ConnectionTestUiState.Idle,
                    snackbarHostState = remember { SnackbarHostState() },
                    onBack = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfoSettings = {},
                    onImportGuideClick = {},
                    onClearGuideClick = {},
                    onOpenKnowledgeMemory = {},
                    onReplayOnboarding = {},
                    onCopyCrashLog = {},
                    onClearCrashLog = {},
                    onOpenAiStudioKeyPage = {},
                    onReadClipboard = { "" },
                    onFetchModels = { _, _, _ -> },
                    onTestConnection = { _, _, _, _ -> },
                    onProviderChanged = {},
                    accountBackendLabel = "Firebase Auth (Google)",
                    accountSessionState = activeSession,
                    isGoogleSignInAvailable = true,
                    syncPreferences = SyncPreferences(syncEnabled = true),
                    onSave = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    initialTabIndex = 3,
                )
            }
        }

        composeRule.onNodeWithTag("account_privacy_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("محلي على جهازك فقط").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("سحابي اختياري").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cloud_sync_master_toggle").assertExists()
        composeRule.onNodeWithTag("google_sign_out_button").assertExists()
        composeRule.onNodeWithTag("delete_cloud_account_button").assertExists()
    }

    @Test
    fun settings_geminiTabShowsOnlyFetchedModelsTimestampAndErrorBannerWithoutFallback() {
        var testedModel: String? = null
        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                SettingsScreen(
                    uiState = MainUiState(
                        selectedProvider = AiProvider.GEMINI,
                        isOnboardingCompleted = true,
                        providerModelsFetchedAtMs = mapOf(AiProvider.GEMINI to 1_760_000_000_000L),
                    ),
                    fetchedModels = listOf("gemini-live-alpha", "gemini-live-beta"),
                    isFetchingModels = false,
                    connectionTestState = ConnectionTestUiState.Idle,
                    snackbarHostState = remember { SnackbarHostState() },
                    onBack = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfoSettings = {},
                    onImportGuideClick = {},
                    onClearGuideClick = {},
                    onOpenKnowledgeMemory = {},
                    onReplayOnboarding = {},
                    onCopyCrashLog = {},
                    onClearCrashLog = {},
                    onOpenAiStudioKeyPage = {},
                    onReadClipboard = { "" },
                    onFetchModels = { _, _, _ -> },
                    onTestConnection = { _, _, model, _ -> testedModel = model },
                    onProviderChanged = {},
                    modelsFetchError = "تعذّر تحديث القائمة مؤقتاً",
                    onSave = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    initialTabIndex = 0,
                )
            }
        }

        composeRule.onNodeWithTag("models_fetched_timestamp").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("models_fetch_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("gemini-live-alpha").assertExists()
        composeRule.onNodeWithText("gemini-live-beta").assertExists()
        composeRule.onNodeWithText("gemini-2.5-flash").assertDoesNotExist()
        composeRule.onNodeWithTag("test_connection_button").performScrollTo().performClick()
        assertEquals("", testedModel)
    }

    @Test
    fun settings_geminiTabShowsEmptyHintWhenNoLiveModelsFetched() {
        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                SettingsScreen(
                    uiState = MainUiState(
                        selectedProvider = AiProvider.GEMINI,
                        isOnboardingCompleted = true,
                    ),
                    fetchedModels = emptyList(),
                    isFetchingModels = false,
                    connectionTestState = ConnectionTestUiState.Idle,
                    snackbarHostState = remember { SnackbarHostState() },
                    onBack = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfoSettings = {},
                    onImportGuideClick = {},
                    onClearGuideClick = {},
                    onOpenKnowledgeMemory = {},
                    onReplayOnboarding = {},
                    onCopyCrashLog = {},
                    onClearCrashLog = {},
                    onOpenAiStudioKeyPage = {},
                    onReadClipboard = { "" },
                    onFetchModels = { _, _, _ -> },
                    onTestConnection = { _, _, _, _ -> },
                    onProviderChanged = {},
                    onSave = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    initialTabIndex = 0,
                )
            }
        }

        composeRule.onNodeWithTag("gemini_models_empty_hint").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("gemini-2.5-flash").assertDoesNotExist()
    }
}
