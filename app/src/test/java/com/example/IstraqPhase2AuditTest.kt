package com.example

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.domain.model.AccountUser
import com.example.domain.model.AiProvider
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.LexiconStatus
import com.example.domain.model.SessionState
import com.example.domain.model.VoiceQueryResult
import com.example.domain.sync.SyncPreferences
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.ui.ConnectionTestUiState
import com.example.ui.EditLearnedExampleDialog
import com.example.ui.IstraqDashboardScreen
import com.example.ui.KnowledgeMemorySheetContent
import com.example.ui.MainUiState
import com.example.ui.OverlayController
import com.example.ui.PillState
import com.example.ui.SettingsScreen
import com.example.ui.components.AccountSyncAndDiagnosticsSection
import com.example.ui.components.InlineImageAnalysisCard
import com.example.ui.components.themeAwareTopicAccent
import com.example.ui.theme.IstraqTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class IstraqPhase2AuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        return (max(l1, l2) + 0.05f) / (min(l1, l2) + 0.05f)
    }

    @Test
    fun topicAccents_meetWcagAaContrastInLightTheme() {
        val accents = listOf(
            0xFFD4AF37L,
            0xFF2DD4BFL,
            0xFF60A5FAL,
            0xFF34D399L,
            0xFFFB923CL,
            0xFFA78BFAL,
        )
        accents.forEach { hex ->
            val lightColor = themeAwareTopicAccent(hex, isDark = false)
            val ratio = contrastRatio(lightColor, Color.White)
            assertTrue(
                "Expected Light theme accent 0x${hex.toString(16)} to have >= 4.5:1 contrast on white, got $ratio",
                ratio >= 4.5f,
            )
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h640dp-mdpi")
    fun compactPhoneWithLargeFontScale_rendersAllSettingsTabsAndLongNamesWithoutCrash() {
        val longFileUiState = MainUiState(
            isOnboardingCompleted = true,
            selectedProvider = AiProvider.GEMINI,
            importedFileName = "super_long_arabic_competition_guide_pack_version_2026_final_edition.json",
            learnedTopics = listOf(
                LearnedTopic(
                    name = "موضوع طويل جداً لاختبار التفاف النص داخل البطاقات الصغيرة",
                    answerFormat = "كلمة واحدة فقط",
                    fromFile = true,
                )
            ),
            lexiconStatus = LexiconStatus(
                isLoaded = true,
                wordCount = 125_400,
                fileName = "lisan_al_arab_complete_extended_dictionary_database_v4.db",
            ),
            history = listOf(
                HistoryItem(
                    topic = "ألغاز",
                    answer = "جواب طويل نسبياً لاختبار عرض السجل على شاشة صغيرة مع تكبير الخط",
                    elapsedMs = 1420L,
                    heard = "ما هو الشيء الذي يمشي بلا قدمين ويبكي بلا عينين؟",
                )
            ),
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)) {
                IstraqTheme(darkTheme = false) {
                    SettingsScreen(
                        uiState = longFileUiState,
                        fetchedModels = emptyList(),
                        isFetchingModels = false,
                        connectionTestState = ConnectionTestUiState.Idle,
                        snackbarHostState = remember { SnackbarHostState() },
                        onBack = {},
                        onOpenAccessibilitySettings = {},
                        onOpenAppInfoSettings = {},
                        onImportGuideClick = {},
                        onClearGuideClick = {},
                        onImportLexiconClick = {},
                        onDeleteLexiconClick = {},
                        onImportTessDataClick = {},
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
                        initialTabIndex = 1,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hamza_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("lexicon_status_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("خارجي").assertExists()
        composeRule.onNodeWithText("مخصّص").assertExists()
        composeRule.onNodeWithTag("save_settings_button").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h1000dp-xxhdpi")
    fun tabletViewport_dashboardNavigationAndCallbacksWorkEndToEnd() {
        var startClicks = 0
        var stopClicks = 0
        var imageClicks = 0
        var themeToggles = 0
        val contextUseCase = ManageSessionContextUseCase()

        composeRule.setContent {
            IstraqTheme(darkTheme = false) {
                IstraqDashboardScreen(
                    uiState = MainUiState(
                        isOnboardingCompleted = true,
                        isServiceRunning = false,
                    ),
                    fetchedModels = emptyList(),
                    isFetchingModels = false,
                    connectionTestState = ConnectionTestUiState.Idle,
                    sessionContextUseCase = contextUseCase,
                    snackbarHostState = remember { SnackbarHostState() },
                    onStartFloatingClick = { startClicks++ },
                    onStopFloatingClick = { stopClicks++ },
                    onAnalyzeImageClick = { imageClicks++ },
                    onSubmitPendingImage = {},
                    onCancelPendingImage = {},
                    onDiscussImageResult = {},
                    onDismissImageAnalysisResult = {},
                    onRequestMicPermission = {},
                    onRequestOverlayPermission = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfoSettings = {},
                    onImportFileClick = {},
                    onImportLexiconClick = {},
                    onDeleteLexiconClick = {},
                    onImportTessDataClick = {},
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
                    onToggleTheme = { themeToggles++ },
                )
            }
        }

        composeRule.onNodeWithTag("start_floating_button").performClick()
        composeRule.onNodeWithTag("analyze_image_button").performClick()
        composeRule.onNodeWithTag("theme_toggle_button").performClick()
        assertEquals(1, startClicks)
        assertEquals(1, imageClicks)
        assertEquals(1, themeToggles)
        assertEquals(0, stopClicks)

        // Navigate into Settings via quick tile, switch providers, verify CUSTOM URL field & Gemini search toggle
        composeRule.onNodeWithTag("quick_tile_ai").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_google_search_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("provider_chip_custom").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("custom_base_url_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("fetch_models_button").assertExists()

        // Navigate back to Dashboard
        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brand_logo").assertIsDisplayed()
    }

    @Test
    fun inlineImageAnalysisCard_supportsVoiceTextDiscussionAndErrorCopyMeta() {
        var submittedNote = ""
        var copiedError = false
        var voiceToggled = false
        val answerResult = VoiceQueryResult(
            answer = "البحر الأحمر",
            topic = "جغرافيا",
            heard = "ما اسم البحر الفاصل بين آسيا وأفريقيا؟",
            elapsedMs = 890L,
            isError = false,
        )
        val errorResult = VoiceQueryResult(
            answer = "انتهى حد الطلبات مؤقتاً",
            topic = "خطأ",
            elapsedMs = 1230L,
            isError = true,
            modelUsed = "gemini-2.5-flash",
            technicalDetails = "HTTP 429 • gemini-2.5-flash • 1230ms",
        )

        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Column {
                    InlineImageAnalysisCard(
                        result = answerResult,
                        isUpdating = false,
                        streamingAnswer = "",
                        extraImages = emptyList(),
                        isRecordingVoice = false,
                        voiceMessage = "",
                        onCopy = {},
                        onDiscussSubmit = { submittedNote = it },
                        onToggleDiscussionVoice = { voiceToggled = true },
                        onAttachExtraImage = {},
                        onRemoveExtraImage = {},
                        onDismiss = {},
                    )
                    InlineImageAnalysisCard(
                        result = errorResult,
                        isUpdating = false,
                        streamingAnswer = "",
                        extraImages = emptyList(),
                        isRecordingVoice = false,
                        voiceMessage = "",
                        onCopy = { copiedError = true },
                        onDiscussSubmit = {},
                        onToggleDiscussionVoice = {},
                        onAttachExtraImage = {},
                        onRemoveExtraImage = {},
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("inline_discuss_button").performClick()
        composeRule.onNodeWithTag("inline_discuss_voice_button").performClick()
        composeRule.onNodeWithTag("inline_discuss_toggle_text_button").performClick()
        composeRule.onNodeWithTag("inline_discuss_input").performTextInput("اقصد القريب من اليمن")
        composeRule.onNodeWithTag("inline_discuss_send_button").performClick()
        assertTrue(voiceToggled)
        assertEquals("اقصد القريب من اليمن", submittedNote)

        composeRule.onNodeWithTag("inline_error_meta").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_copy_error_button").performClick()
        assertTrue(copiedError)
    }

    @Test
    fun accountSyncAndDialogs_showReauthAndConfirmDeleteSafely() {
        var cloudDeleteConfirmed = false
        var localDeleteConfirmed = false
        var reauthClicked = false
        val activeSession = SessionState.Active(
            user = AccountUser(
                userId = "u1",
                email = "t***@example.com",
                displayName = "سالم",
                emailVerified = true,
            ),
            sessionId = "s1",
            expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
        )

        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Box {
                    androidx.compose.foundation.layout.Column {
                        AccountSyncAndDiagnosticsSection(
                            learnedExamplesCount = 2,
                            lastCrashLog = "IllegalStateException: sample crash",
                            accountBackendLabel = "Firebase Auth (Google)",
                            accountSessionState = activeSession,
                            isGoogleSignInAvailable = true,
                            isAccountBusy = false,
                            accountActionMessage = "يلزم إعادة المصادقة قبل الحذف النهائي",
                            requiresReauthForDelete = true,
                            syncPreferences = SyncPreferences(syncEnabled = true),
                            syncUiState = com.example.domain.sync.SyncUiState(),
                            onOpenKnowledgeMemory = {},
                            onCopyCrashLog = {},
                            onClearCrashLog = {},
                            onUpdateSyncPreferences = {},
                            onSyncNow = {},
                            onRestoreFromCloud = {},
                            onSignInWithGoogle = {},
                            onSignOutAccount = {},
                            onDeleteAccountAndAllData = { cloudDeleteConfirmed = true },
                            onReauthAndDeleteAccount = { reauthClicked = true },
                            onDeleteAllLocalData = { localDeleteConfirmed = true },
                            onReplayOnboarding = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("reauth_delete_account_button").assertExists().performClick()
        assertTrue(reauthClicked)

        composeRule.onNodeWithTag("delete_cloud_account_button").performClick()
        composeRule.onNodeWithTag("confirm_delete_cloud_account_button").assertIsDisplayed().performClick()
        assertTrue(cloudDeleteConfirmed)

        composeRule.onNodeWithTag("delete_all_local_data_button").performClick()
        composeRule.onNodeWithTag("confirm_delete_all_data_button").assertIsDisplayed().performClick()
        assertTrue(localDeleteConfirmed)
    }

    @Test
    fun memorySheetAndEditDialog_handleLongTopicAndSaveUpdatedExample() {
        val contextUseCase = ManageSessionContextUseCase()
        var savedExample: LearnedExample? = null
        val example = LearnedExample(
            id = "ex1",
            heard = "جمع كلمة كتاب",
            topic = "لغة عربية",
            answer = "كتب",
            rejectedAnswers = listOf("كتابة"),
            isCorrection = true,
        )

        composeRule.setContent {
            IstraqTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    KnowledgeMemorySheetContent(
                        learnedTopics = listOf(
                            LearnedTopic(
                                name = "تصنيف طويل جداً لا يجب أن يزيح شارة الصيغة خارج الشاشة",
                                answerFormat = "كلمة",
                                fromFile = true,
                            )
                        ),
                        learnedExamples = listOf(example),
                        importedFileName = "guide.json",
                        manualTopic = "تلقائي",
                        sessionContextUseCase = contextUseCase,
                        onImportGuideClick = {},
                        onClearGuideClick = {},
                        onSelectMode = {},
                        onExportMemoryClick = {},
                        onImportMemoryClick = {},
                        onEditExample = {},
                        onDeleteExample = {},
                        onClearExamples = {},
                    )
                    EditLearnedExampleDialog(
                        example = example,
                        onDismiss = {},
                        onSave = { savedExample = it },
                    )
                }
            }
        }

        composeRule.onNodeWithText("كلمة").assertExists()
        composeRule.onNodeWithText("حفظ").performClick()
        assertEquals("كتب", savedExample?.answer)
    }

    @Test
    fun overlayController_resetsStaleExpandAndErrorMetaAndCleansAllRefsOnDestroy() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = OverlayController(
            context = context,
            sessionContextUseCase = ManageSessionContextUseCase(),
            amplitudeProvider = { 0 },
            onPillClick = {},
            onCopyClick = {},
            onApproveClick = {},
            onRejectClick = {},
            onMisheardIgnoreClick = {},
            onAlternativeClick = {},
            onToggleHamzaClick = {},
            onScreenshotClick = {},
        )

        fun field(name: String): Any? {
            val f = OverlayController::class.java.getDeclaredField(name)
            f.isAccessible = true
            return f.get(controller)
        }

        // 1. Show pill & cycle states
        controller.showPill(showScreenshot = true, scale = 1.1f, alpha = 0.9f)
        controller.setState(PillState.RECORDING)
        controller.setState(PillState.SENDING)
        controller.setState(PillState.IDLE)

        // 2. Show long answer -> expand chip visible and toggles text
        val longAnswer = "هذا جواب طويل جداً يتجاوز تسعين حرفاً لاختبار زر التوسيع والتصغير داخل بطاقة المساعد العائم بكل دقة وسلاسة دون تقطيع."
        controller.showResult(
            answer = longAnswer,
            topic = "معرفة",
            elapsedMs = 1500L,
            isError = false,
            removeHamza = false,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val expandChip = field("expandToggleChip") as TextView
        assertEquals(View.VISIBLE, expandChip.visibility)
        assertEquals("توسيع", expandChip.text.toString())
        expandChip.performClick()
        assertEquals("تصغير", expandChip.text.toString())

        // 3. Show error -> errorMeta visible
        controller.showResult(
            answer = "تعذر الاتصال بالخادم",
            topic = "خطأ",
            elapsedMs = 950L,
            isError = true,
            removeHamza = false,
            technicalDetails = "HTTP 503 • gemini-2.5-flash • 950ms",
        )
        shadowOf(Looper.getMainLooper()).idle()
        val errorMeta = field("errorMetaTextView") as TextView
        assertEquals(View.VISIBLE, errorMeta.visibility)

        // 4. Transition to EVERY non-result card state and ensure stale views are hidden
        controller.showCorrectionListeningState()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, expandChip.visibility)
        assertEquals(View.GONE, errorMeta.visibility)
        assertFalse(field("isCardExpanded") as Boolean)

        controller.showLearnedFlashAndClose("الرياض")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, expandChip.visibility)
        assertEquals(View.GONE, errorMeta.visibility)

        controller.showAccessibilityActivationAlert {}
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, expandChip.visibility)
        assertEquals(View.GONE, errorMeta.visibility)

        controller.showStreamingPartial("جاري الكتابة")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, expandChip.visibility)
        assertEquals(View.GONE, errorMeta.visibility)

        // 5. Destroy cleans up ALL view references & waveBars
        controller.destroy()
        shadowOf(Looper.getMainLooper()).idle()
        val viewFields = listOf(
            "pillView", "pillParams", "pillBackground", "micSection", "statusDot",
            "micIconView", "pillLabel", "pillDivider", "pillVisionButton", "barsContainer",
            "resultCardView", "resultCardParams", "topicBadge", "latencyText", "hamzaChip",
            "screenshotBtn", "correctionBanner", "answerTextView", "heardTextView",
            "alternativesScroll", "alternativesContainer", "accessibilityCtaButton",
            "feedbackRow", "actionsRow", "copyActionButton", "ignoreActionButton",
            "answerScrollView", "expandToggleChip", "errorMetaTextView",
            "discussInputRow", "discussTextRow", "discussVoiceBtn", "discussAttachImgBtn",
            "discussTextToggleBtn", "discussEditText", "dismissTargetView",
            "dismissTargetBg", "dismissTargetIcon", "pendingAccessibilityAction",
        )
        viewFields.forEach { name ->
            assertNull("Expected $name to be nulled in destroy()", field(name))
        }
        val bars = field("waveBars") as List<*>
        assertTrue("Expected waveBars to be cleared", bars.isEmpty())
    }
}
