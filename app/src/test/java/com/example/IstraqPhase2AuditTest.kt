package com.example

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performTextClearance
import com.example.ui.EditLearnedExampleDialogContent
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
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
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

        composeRule.onNodeWithTag("reauth_delete_account_button").performScrollTo().performClick()
        assertTrue("Expected reauth click callback", reauthClicked)

        composeRule.onNodeWithTag("delete_cloud_account_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("confirm_delete_cloud_account_button").assertIsDisplayed().performClick()
        assertTrue("Expected cloud delete confirm callback", cloudDeleteConfirmed)

        composeRule.onNodeWithTag("delete_all_local_data_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("confirm_delete_all_data_button").assertIsDisplayed().performClick()
        assertTrue("Expected local delete confirm callback", localDeleteConfirmed)
    }

    @Test
    fun memorySheet_handlesLongTopicWithoutOverflow() {
        val contextUseCase = ManageSessionContextUseCase()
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
            }
        }

        composeRule.onNodeWithText("كلمة").assertExists()
        composeRule.onNodeWithText("المرفوض: كتابة").performScrollTo().assertIsDisplayed()
    }

    /**
     * NOTE: The original Dialog-wrapped test (`editLearnedExampleDialog_savesUpdatedExample`)
     * fails in Robolectric 4.16.1 + Compose BOM 2024.09.00 with `AppNotIdleException` inside
     * `RobolectricIdlingStrategy.runUntilIdle` (verified independently with a minimal
     * LTR `MaterialTheme` + `Dialog` + `OutlinedTextField` reproducer, while plain `Dialog`
     * without `OutlinedTextField` passed). The `Dialog` window wrapper itself still requires
     * real device/emulator verification.
     *
     * These tests exercise the exact production `EditLearnedExampleDialogContent` composable
     * rendered inside `EditLearnedExampleDialog`.
     */
    @Test
    fun editLearnedExampleDialogContent_editsValidatesAndSavesExample() {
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
                EditLearnedExampleDialogContent(
                    example = example,
                    onDismiss = {},
                    onSave = { savedExample = it },
                )
            }
        }

        // Blank answer disables Save button
        composeRule.onNodeWithTag("edit_example_answer_input").performTextClearance()
        composeRule.onNodeWithTag("edit_example_save_button").assertIsNotEnabled()

        // Edit fields and verify trimmed save
        composeRule.onNodeWithTag("edit_example_topic_input").performTextClearance()
        composeRule.onNodeWithTag("edit_example_topic_input").performTextInput("  نحو  ")
        composeRule.onNodeWithTag("edit_example_heard_input").performTextClearance()
        composeRule.onNodeWithTag("edit_example_heard_input").performTextInput("  ما جمع كتاب؟  ")
        composeRule.onNodeWithTag("edit_example_answer_input").performTextInput("  كُتب  ")

        composeRule.onNodeWithTag("edit_example_save_button").assertIsEnabled().performClick()
        assertEquals("نحو", savedExample?.topic)
        assertEquals("ما جمع كتاب؟", savedExample?.heard)
        assertEquals("كُتب", savedExample?.answer)
        assertEquals("ex1", savedExample?.id)
    }

    @Test
    fun editLearnedExampleDialogContent_blankTopicAndHeardFallbackAndCancelDismisses() {
        var savedExample: LearnedExample? = null
        var dismissed = false
        val example = LearnedExample(
            id = "ex2",
            heard = "عاصمة المملكة",
            topic = "جغرافيا",
            answer = "الرياض",
            rejectedAnswers = emptyList(),
            isCorrection = false,
        )

        composeRule.setContent {
            IstraqTheme(darkTheme = true) {
                EditLearnedExampleDialogContent(
                    example = example,
                    onDismiss = { dismissed = true },
                    onSave = { savedExample = it },
                )
            }
        }

        // Clearing optional topic/heard falls back to original values
        composeRule.onNodeWithTag("edit_example_topic_input").performTextClearance()
        composeRule.onNodeWithTag("edit_example_heard_input").performTextClearance()
        composeRule.onNodeWithTag("edit_example_save_button").assertIsEnabled().performClick()
        assertEquals("جغرافيا", savedExample?.topic)
        assertEquals("عاصمة المملكة", savedExample?.heard)
        assertEquals("الرياض", savedExample?.answer)

        // Cancel triggers dismiss callback
        composeRule.onNodeWithTag("edit_example_cancel_button").performClick()
        assertTrue(dismissed)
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
        controller.setShowScreenshotButton(true)
        controller.setPillStyle(scale = 1.1f, alpha = 0.9f)
        controller.showPill()
        controller.setPillState(PillState.RECORDING)
        controller.setPillState(PillState.SENDING)
        controller.setPillState(PillState.IDLE)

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

    @Test
    fun themePreference_defaultsToDarkPersistsAcrossRepositoryInstancesAndDoesNotTriggerSync() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("istraq_prefs", Context.MODE_PRIVATE)
        prefs.edit().remove("is_dark_theme").remove("settings_sync_pending").commit()

        val firstRepo = com.example.data.PreferencesRepositoryImpl(context)
        assertTrue("Default theme must remain dark for new users", firstRepo.currentSnapshot().isDarkTheme)
        assertFalse(firstRepo.isSettingsSyncPending())

        firstRepo.setDarkTheme(false)
        assertFalse(firstRepo.currentSnapshot().isDarkTheme)
        assertFalse("Theme toggle must stay local and never mark sync pending", firstRepo.isSettingsSyncPending())

        val secondRepo = com.example.data.PreferencesRepositoryImpl(context)
        assertFalse("Light theme choice must survive cold restart", secondRepo.currentSnapshot().isDarkTheme)

        secondRepo.setDarkTheme(true)
        val thirdRepo = com.example.data.PreferencesRepositoryImpl(context)
        assertTrue("Dark theme choice must survive cold restart", thirdRepo.currentSnapshot().isDarkTheme)
        assertFalse(thirdRepo.isSettingsSyncPending())
    }

    @Test
    fun overlayController_recalculatesCardWidthAndClampsPillOnlyWhenOutsideNewBounds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val metrics = context.resources.displayMetrics
        val origWidth = metrics.widthPixels
        val origHeight = metrics.heightPixels
        val density = metrics.density

        fun dp(value: Int): Int = (value * density).toInt()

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

        try {
            // Start in portrait
            metrics.widthPixels = 1080
            metrics.heightPixels = 2200
            controller.showPill()
            controller.showResult(
                answer = "جواب لاختبار تدوير الشاشة",
                topic = "اختبار",
                elapsedMs = 320L,
                isError = false,
                removeHamza = false,
            )
            shadowOf(Looper.getMainLooper()).idle()

            val pillView = field("pillView") as View
            val pillParams = field("pillParams") as android.view.WindowManager.LayoutParams
            val cardView = field("resultCardView") as View
            val cardParams = field("resultCardParams") as android.view.WindowManager.LayoutParams
            val scrollView = field("answerScrollView") as android.widget.ScrollView

            assertTrue("Expected pillView to be attached in Robolectric WindowManager", pillView.isAttachedToWindow)
            assertTrue("Expected resultCardView to be attached in Robolectric WindowManager", cardView.isAttachedToWindow)

            // 1. Place pill well inside future landscape bounds -> position MUST NOT move
            pillParams.x = 200
            pillParams.y = 300
            metrics.widthPixels = 2200
            metrics.heightPixels = 1080
            controller.onConfigurationChanged()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals((2200 - dp(24)).coerceAtLeast(dp(270)), cardParams.width)
            assertEquals("Pill X must stay unchanged when already inside bounds", 200, pillParams.x)
            assertEquals("Pill Y must stay unchanged when already inside bounds", 300, pillParams.y)

            // Verify scrollView dynamic height cap uses updated landscape heightPixels (1080)
            val hugeHeightSpec = View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.AT_MOST)
            val cardWidthSpec = View.MeasureSpec.makeMeasureSpec(cardParams.width, View.MeasureSpec.EXACTLY)
            val answerTv = field("answerTextView") as TextView
            answerTv.text = (1..80).joinToString("\n") { "سطر رقم $it لاختبار الحد الأقصى للتمرير" }
            scrollView.measure(cardWidthSpec, hugeHeightSpec)
            val expectedCompactCap = (1080 * 0.22f).toInt().coerceAtLeast(dp(90))
            assertTrue(
                "ScrollView measuredHeight (${scrollView.measuredHeight}) must not exceed dynamic compact cap ($expectedCompactCap)",
                scrollView.measuredHeight <= expectedCompactCap,
            )

            // 2. Move pill outside smaller viewport bounds -> MUST clamp inside new bounds
            pillParams.x = 1950
            pillParams.y = 950
            metrics.widthPixels = 1080
            metrics.heightPixels = 800
            controller.onConfigurationChanged()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals((1080 - dp(24)).coerceAtLeast(dp(270)), cardParams.width)
            assertTrue("Pill X must be clamped within 1080", pillParams.x <= 1080 - pillView.width)
            assertTrue("Pill Y must be clamped within 800 - dp(24)", pillParams.y <= 800 - pillView.height - dp(24))
        } finally {
            metrics.widthPixels = origWidth
            metrics.heightPixels = origHeight
            controller.destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun overlayColors_unifiedTokensMeetContrastExpectations() {
        val textPrimary = Color(com.example.ui.theme.OverlayColors.TEXT_PRIMARY)
        val textSecondary = Color(com.example.ui.theme.OverlayColors.TEXT_SECONDARY)
        val oldTextSecondary = Color(0xFF9E998E)
        val cardBg = Color(com.example.ui.theme.OverlayColors.OBSIDIAN_CARD_BG and 0x00FFFFFF or 0xFF000000.toInt())
        val surfaceSoft = Color(com.example.ui.theme.OverlayColors.OBSIDIAN_SURFACE_SOFT)
        val goldPrimary = Color(com.example.ui.theme.OverlayColors.GOLD_PRIMARY)
        val onGold = Color(com.example.ui.theme.OverlayColors.ON_GOLD)
        val emeraldBg = Color(com.example.ui.theme.OverlayColors.EMERALD_BG)
        val crimsonBg = Color(com.example.ui.theme.OverlayColors.CRIMSON_BG)
        val crimsonSoft = Color(com.example.ui.theme.OverlayColors.CRIMSON_TEXT_SOFT)
        val crimsonSurface = Color(com.example.ui.theme.OverlayColors.CRIMSON_SURFACE and 0x00FFFFFF or 0xFF000000.toInt())

        assertTrue("TEXT_PRIMARY on cardBg", contrastRatio(textPrimary, cardBg) >= 4.5f)
        assertTrue("TEXT_SECONDARY on surfaceSoft", contrastRatio(textSecondary, surfaceSoft) >= 4.5f)
        assertTrue(
            "Unified TEXT_SECONDARY should improve/preserve contrast vs old #9E998E",
            contrastRatio(textSecondary, surfaceSoft) >= contrastRatio(oldTextSecondary, surfaceSoft),
        )
        assertTrue("GOLD_PRIMARY on cardBg", contrastRatio(goldPrimary, cardBg) >= 4.5f)
        assertTrue("GOLD_PRIMARY on surfaceSoft", contrastRatio(goldPrimary, surfaceSoft) >= 4.5f)
        assertTrue("ON_GOLD on GOLD_PRIMARY", contrastRatio(onGold, goldPrimary) >= 4.5f)
        assertTrue("White on EMERALD_BG", contrastRatio(Color.White, emeraldBg) >= 4.5f)
        assertTrue("White on CRIMSON_BG", contrastRatio(Color.White, crimsonBg) >= 4.5f)
        assertTrue("CRIMSON_TEXT_SOFT on CRIMSON_SURFACE", contrastRatio(crimsonSoft, crimsonSurface) >= 4.5f)
    }
}
