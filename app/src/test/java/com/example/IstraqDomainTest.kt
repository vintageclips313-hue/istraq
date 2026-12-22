package com.example

import com.example.data.ai.AiProviderClient
import com.example.data.ai.AiResponseParser
import com.example.data.ai.GatewayRouter
import com.example.data.ai.QueryPayload
import com.example.data.ai.SpeechToTextEngine
import com.example.domain.model.AiProvider
import com.example.domain.model.ArabicRareLexiconIndex
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.LetterConstraintKind
import com.example.domain.model.LexiconQueryHint
import com.example.domain.model.LexiconStatus
import com.example.domain.model.MatchRiddleRuleUseCase
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ProviderTier
import com.example.domain.model.RiddleMatchResult
import com.example.domain.model.RiddleQuestionType
import com.example.domain.model.RiddleRulesPack
import com.example.domain.model.RiddleRulesProvider
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.ThinkingMode
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.repository.ArabicLexiconRepository
import com.example.domain.repository.OcrTextExtractor
import com.example.domain.repository.PreferencesRepository
import com.example.domain.repository.VoiceAssistantGateway
import com.example.domain.usecase.ArabicLetterValidator
import com.example.domain.usecase.FormatArabicAnswerUseCase
import com.example.domain.usecase.ImportQuestionGuideUseCase
import com.example.domain.usecase.LearnedMemoryJsonUseCase
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.domain.usecase.ProcessVoiceQuestionUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IstraqDomainTest {

    @Test
    fun `format use case cleans fences, punctuation, and all hamza alef variants`() {
        val formatter = FormatArabicAnswerUseCase()
        val raw = "```json\nأحمد وإبراهيم وآمال وٱبن.\n```"
        assertEquals("أحمد وإبراهيم وآمال وٱبن", formatter(raw, removeHamza = false))
        assertEquals("احمد وابراهيم وامال وابن", formatter(raw, removeHamza = true))
    }

    @Test
    fun `format use case enforces short answer, comma separator, and english digits`() {
        val formatter = FormatArabicAnswerUseCase()
        assertEquals("بحر، حبر", formatter("الإجابة هي: بحر / حبر.", removeHamza = false))
        assertEquals("الرياض", formatter("الجواب هو: الرياض\nوهي عاصمة السعودية", removeHamza = false))
        assertEquals("2025", formatter("٢٠٢٥", removeHamza = false))
        assertEquals("14، 30", formatter("١٤ / ۳۰", removeHamza = false))
        assertEquals("3/4", formatter("٣/٤", removeHamza = false))
    }

    @Test
    fun `elapsed time formatter uses english digits and guards invalid values`() {
        assertEquals("2.4 ث", ElapsedTimeFormatter.formatSeconds(2_400L))
        assertEquals("2.4 s", ElapsedTimeFormatter.formatSeconds(2_400L, suffix = "s"))
        assertEquals("0.0 ث", ElapsedTimeFormatter.formatSeconds(0L))
        assertEquals("300.0 ث", ElapsedTimeFormatter.formatSeconds(300_000L))
        assertEquals("—", ElapsedTimeFormatter.formatSeconds(300_001L))
        assertEquals("—", ElapsedTimeFormatter.formatSeconds(-1L))
        assertEquals("—", ElapsedTimeFormatter.formatSeconds(627_000_000L))
        assertEquals(-1L, ElapsedTimeFormatter.sanitizeElapsedMs(627_000_000L))
    }

    @Test
    fun `partial answer parser extracts first streamed line from partial json or plain text`() {
        assertEquals("الرياض", AiResponseParser.extractPartialAnswer("""{"heard":"عاصمة السعودية","answer":"الرياض"""))
        assertEquals("بحر", AiResponseParser.extractPartialAnswer("""{"answer":"بحر","topic":"عام"}"""))
        assertEquals("الذهب", AiResponseParser.extractPartialAnswer("الذهب\nتفاصيل إضافية"))
        assertEquals("", AiResponseParser.extractPartialAnswer("""{"heard":"سؤال"}"""))
    }

    @Test
    fun `arabic letter validator applies conditionally only to matching letter rules`() {
        val validator = ArabicLetterValidator()

        // General / non-letter domains MUST skip validation (applied = false, isValid = true)
        val generalResult = validator.validate(topic = "معلومات عامة", answer = "الرياض عاصمة السعودية")
        assertTrue(generalResult.isValid)
        assertFalse(generalResult.applied)

        val medicalResult = validator.validate(topic = "طب وعلوم", answer = "الهيموغلوبين")
        assertTrue(medicalResult.isValid)
        assertFalse(medicalResult.applied)

        // بحر حرب / anagram-2: strict anagram
        val anagramOk = validator.validate("بحر حرب", "جمر / مرج")
        assertTrue(anagramOk.applied)
        assertTrue(anagramOk.isValid)
        assertFalse(validator.validate("بحر حرب", "جمر / باب").isValid)
        assertFalse(validator.validate("بحر حرب", "جمر / جمر").isValid)

        // بحر حرب حبر: three anagrams (including hamza/tashkeel normalization)
        assertTrue(validator.validate("بحر حرب حبر", "بَحْر / حَرْب / حِبْر").isValid)
        assertFalse(validator.validate("بحر حرب حبر", "بحر / حرب").isValid)

        // بحر حب / تنقيص حرف: exact one letter deleted
        assertTrue(validator.validate("بحر حب", "بحر / حب").isValid)
        assertFalse(validator.validate("بحر حب", "سماء / ارض").isValid)
        assertTrue(validator.validate("تنقيص حرف", "سالم / سلم").isValid)
        assertFalse(validator.validate("تنقيص حرف", "مضمار / مر").isValid)

        // تغيير حرف: same length, single character diff
        assertTrue(validator.validate("تغيير حرف", "قلم / علم").isValid)
        assertFalse(validator.validate("تغيير حرف", "قلم / بلد").isValid)

        // تشابك: interleaved two intermediate words from check field
        assertTrue(validator.validate("تشابك", "بنحورر", checkField = "بحر + نور").isValid)
        assertFalse(validator.validate("تشابك", "مضمار", checkField = "بحر + نور").isValid)

        // Explicit letterRule in custom JSON topic also triggers validation
        val customAnagram = validator.validate(
            topic = "جناس مخصص",
            answer = "بيت / تيب",
            explicitRuleKey = "anagram_2",
        )
        assertTrue(customAnagram.applied)
        assertTrue(customAnagram.isValid)
    }

    @Test
    fun `import question guide accepts json packs strictly and rejects non-json files`() {
        val importer = ImportQuestionGuideUseCase()

        val plainTextGuide = """
            بحر حرب: نمط 1، نمط 2، نمط 3
            تحدي الأرقام | كم عدد، متى حدث
        """.trimIndent()
        assertTrue(importer.parse(plainTextGuide).isEmpty())

        val rejectedExtension = importer.parseJsonPackStrict(
            rawContent = """{"packName":"اختبار","topics":[{"name":"عام"}]}""",
            fileName = "guide.txt",
        )
        assertTrue(rejectedExtension.isFailure)
        assertTrue(rejectedExtension.exceptionOrNull()?.message?.contains(".json") == true)

        val rejectedPlainContent = importer.parseJsonPackStrict(
            rawContent = plainTextGuide,
            fileName = "guide.json",
        )
        assertTrue(rejectedPlainContent.isFailure)
        assertTrue(rejectedPlainContent.exceptionOrNull()?.message?.contains("JSON") == true)

        val customPackJson = """
            {
              "packName": "مسابقات ثقافية وعلوم",
              "systemInstruction": "أجب باختصار علمي دقيق دون مقدمات.",
              "topics": [
                {
                  "name": "اختبار طبي",
                  "rule": "اذكر المصطلح العلمي فقط",
                  "answerFormat": "كلمة واحدة أو مصطلح",
                  "patterns": ["ما اسم المرض", "أي عضو يفرز"]
                },
                {
                  "name": "تبديل حرف",
                  "letterRule": "substitute_one_letter",
                  "patterns": ["كلمتان تختلفان بحرف"]
                }
              ]
            }
        """.trimIndent()

        val strictPack = importer.parseJsonPackStrict(
            rawContent = customPackJson,
            fileName = "pack.json",
            fallbackTitle = "ملف.json",
        ).getOrThrow()
        assertEquals("مسابقات ثقافية وعلوم", strictPack.packName)
        assertEquals("أجب باختصار علمي دقيق دون مقدمات.", strictPack.systemInstruction)
        assertEquals(2, strictPack.topics.size)
        assertEquals("اختبار طبي", strictPack.topics[0].name)
        assertEquals("اذكر المصطلح العلمي فقط", strictPack.topics[0].description)
        assertEquals("كلمة واحدة أو مصطلح", strictPack.topics[0].answerFormat)
        assertEquals("substitute_one_letter", strictPack.topics[1].letterRule)
    }

    @Test
    fun `session context works in general mode without hardcoded puzzles and prioritizes imported pack`() {
        val sessionUseCase = ManageSessionContextUseCase()

        val generalHint = sessionUseCase.buildContextHint(
            manualTopic = PreferencesSnapshot.MODE_AUTO,
            learnedTopics = emptyList(),
            learnedExamples = emptyList(),
        )
        assertFalse(generalHint.contains("نادل حمام"))
        assertFalse(generalHint.contains("بحر حرب حبر"))

        val importedTopics = listOf(
            LearnedTopic(
                name = "اختبار طبي",
                patterns = listOf("ما اسم الفيتامين", "أي عضو يفرز الأنسولين"),
                description = "اذكر المصطلح الطبي مباشرة",
                answerFormat = "كلمة واحدة",
                fromFile = true,
            ),
            LearnedTopic(
                name = "تاريخ",
                patterns = listOf("متى تأسست"),
                fromFile = true,
            ),
        )
        val examples = listOf(
            LearnedExample(
                id = "e1",
                heard = "أي عضو يفرز الأنسولين",
                topic = "اختبار طبي",
                answer = "البنكرياس",
                rejectedAnswers = listOf("الكبد", "الطحال"),
                isCorrection = true,
                timestamp = 20L,
            ),
            LearnedExample(
                id = "e2",
                heard = "متى تأسست الدولة",
                topic = "تاريخ",
                answer = "1727",
                timestamp = 10L,
            ),
        )

        sessionUseCase.recordTurn(topic = "رياضة", pattern = "كم عدد", answer = "11", heard = "عدد اللاعبين")

        val focusedHint = sessionUseCase.buildContextHint(
            manualTopic = "اختبار طبي",
            learnedTopics = importedTopics,
            learnedExamples = examples,
            guidePackName = "حزمة طبية",
            guideInstruction = "التزم بالإجابة الدقيقة",
        )

        assertTrue(focusedHint.contains("حزمة طبية"))
        assertTrue(focusedHint.contains("التزم بالإجابة الدقيقة"))
        assertTrue(focusedHint.contains("اذكر المصطلح الطبي مباشرة"))
        assertTrue(focusedHint.contains("البنكرياس"))
        assertTrue(focusedHint.contains("الكبد، الطحال"))
        assertFalse(focusedHint.contains("1727"))

        // Auto mode with an imported pack allows automatic bypass when question leaves domain
        val autoPackHint = sessionUseCase.buildContextHint(
            manualTopic = PreferencesSnapshot.MODE_AUTO,
            learnedTopics = importedTopics,
            learnedExamples = examples,
            guidePackName = "حزمة طبية",
        )
        assertTrue(autoPackHint.contains("تجاوزه"))
        assertTrue(autoPackHint.contains("topic"))

        val vocabHint = sessionUseCase.buildVocabularyHint(
            learnedTopics = importedTopics,
            learnedExamples = examples,
            guidePackName = "حزمة طبية",
        )
        assertTrue(vocabHint.contains("حزمة طبية"))
        assertTrue(vocabHint.contains("اختبار طبي"))
        assertTrue(vocabHint.contains("البنكرياس"))
    }

    @Test
    fun `learned memory json use case roundtrips rejectedAnswers without leaking provider secrets`() {
        val jsonUseCase = LearnedMemoryJsonUseCase()
        val items = listOf(
            LearnedExample(
                id = "ok_1",
                heard = "عاصمة اليابان",
                topic = "جغرافيا",
                answer = "طوكيو",
                isCorrection = false,
                timestamp = 1000L,
            ),
            LearnedExample(
                id = "corr_2",
                heard = "تغيير حرف: أداة كتابة / معرفة",
                topic = "تغيير حرف",
                answer = "قلم / علم",
                wrongAnswer = "قلم / حلم",
                rejectedAnswers = listOf("قلم / حلم", "قلم / فلم"),
                isCorrection = true,
                timestamp = 2000L,
            ),
        )

        val exported = jsonUseCase.exportToJson(items)
        assertTrue(exported.contains("rejectedAnswers"))
        assertFalse(exported.contains("apiKey"))

        val reimported = jsonUseCase.importFromJson(exported)
        assertEquals(2, reimported.size)
        assertEquals("طوكيو", reimported[0].answer)
        assertFalse(reimported[0].isCorrection)
        assertEquals("قلم / علم", reimported[1].answer)
        assertEquals("قلم / حلم", reimported[1].wrongAnswer)
        assertEquals(listOf("قلم / حلم", "قلم / فلم"), reimported[1].allRejected)
        assertTrue(reimported[1].isCorrection)
    }

    @Test
    fun `preferences snapshot resolves per-provider keys, models, custom base url, pill scale, and whisper credentials`() {
        val snap = PreferencesSnapshot(
            selectedProvider = AiProvider.ANTHROPIC,
            providerApiKeys = mapOf(
                AiProvider.GEMINI to "gem-key",
                AiProvider.GROQ to "gsk-test",
                AiProvider.ANTHROPIC to "sk-ant-test",
            ),
            providerModels = mapOf(
                AiProvider.GEMINI to "gemini-3.8-flash",
                AiProvider.ANTHROPIC to "claude-sonnet-4-20250514",
            ),
            customBaseUrl = "https://my-proxy.example/v1",
            pillScale = 1.15f,
            pillAlpha = 0.85f,
        )

        assertEquals("sk-ant-test", snap.activeApiKey)
        assertEquals("claude-sonnet-4-20250514", snap.activeModelName)
        assertEquals("https://api.anthropic.com/v1", snap.activeBaseUrl)
        assertEquals(AiProvider.GROQ to "gsk-test", snap.whisperCredentials())
        assertEquals(1.15f, snap.pillScale)
        assertEquals(0.85f, snap.pillAlpha)

        val customSnap = snap.copy(selectedProvider = AiProvider.CUSTOM)
        assertEquals("https://my-proxy.example/v1", customSnap.activeBaseUrl)
        assertEquals("gpt-4o-mini", customSnap.activeModelName)

        val noWhisper = PreferencesSnapshot(
            providerApiKeys = mapOf(AiProvider.OPENROUTER to "or-key")
        )
        assertNull(noWhisper.whisperCredentials())

        assertEquals(ThinkingMode.AUTO_SMART, ThinkingMode.fromPref(null))
        assertEquals(ThinkingMode.AUTO_SMART, ThinkingMode.fromPref("AUTO_SMART"))
        assertEquals(ThinkingMode.FAST, ThinkingMode.fromPref("FAST"))
        assertEquals(ScreenCaptureMode.ACCESSIBILITY_FIRST, ScreenCaptureMode.fromPref(null))
        assertEquals(ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME, ScreenCaptureMode.fromPref("MEDIA_PROJECTION_SINGLE_FRAME"))
    }

    @Test
    fun `arabic rare lexicon index resolves dialects and rare competition vocabulary offline`() {
        val dialectHint = ArabicRareLexiconIndex.lookup("شنو معنى العسجد هسه")
        assertTrue(dialectHint.candidates.contains("العسجد"))
        assertTrue(dialectHint.matchedDefinitions.any { it.contains("عراقية") || it.contains("خليجية") })
        assertTrue(dialectHint.matchedDefinitions.any { it.contains("العسجد") && it.contains("الذهب") })

        val anagramHint = ArabicRareLexiconIndex.lookup("بحر", constraintKind = LetterConstraintKind.ANAGRAM_2)
        assertTrue(anagramHint.candidates.contains("حرب"))
        assertTrue(anagramHint.candidates.contains("حبر"))
    }

    @Test
    fun `gateway router delegates providers, retries invalid letter constraints, and blends lexicon alternatives`() = runTest {
        var geminiCalls = 0
        var openAiCalls = 0
        var anthropicCalls = 0
        var lastOpenAiSystemInstruction = ""

        var streamedPartials = mutableListOf<String>()
        val fakeGemini = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                geminiCalls++
                onPartialText?.invoke("بحر")
                // 1st attempt returns invalid anagram, 2nd attempt corrects it
                return if (geminiCalls == 1) {
                    VoiceQueryResult(
                        answer = "بحر / باب",
                        topic = "بحر حرب",
                        heard = "بحر حرب: ماء كثير / يابسة",
                        check = "أول محاولة",
                        elapsedMs = 100L,
                        isError = false,
                    )
                } else {
                    VoiceQueryResult(
                        answer = "بحر / حبر",
                        topic = "بحر حرب",
                        heard = "بحر حرب: ماء كثير / كتابة",
                        check = "تصحيح القيد",
                        alternatives = listOf("ربح"),
                        elapsedMs = 180L,
                        isError = false,
                    )
                }
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(provider.suggestedModels)
        }

        val fakeOpenAi = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                openAiCalls++
                lastOpenAiSystemInstruction = config.systemInstruction
                return VoiceQueryResult(
                    answer = "الذهب",
                    topic = "عام",
                    heard = "ما هو المعدن النفيس",
                    alternatives = listOf("النحاس"),
                    elapsedMs = 627_000_000L, // Simulated bogus elapsed delta should be sanitized
                    isError = false,
                )
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(listOf("gpt-4o-mini"))
        }

        val fakeAnthropic = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                anthropicCalls++
                return VoiceQueryResult("بغداد", "جغرافيا", elapsedMs = 90L, isError = false)
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(provider.suggestedModels)
        }

        val fakeStt = object : SpeechToTextEngine {
            override suspend fun transcribe(
                audioBytes: ByteArray,
                config: AiRequestConfig,
                vocabularyHint: String,
            ): Result<String> = Result.success("ما هو المعدن النفيس")
        }

        val router = GatewayRouter(
            geminiClient = fakeGemini,
            openAiClient = fakeOpenAi,
            anthropicClient = fakeAnthropic,
            sttEngine = fakeStt,
            letterValidator = ArabicLetterValidator(),
            lexiconLookup = { _, _ ->
                LexiconQueryHint(
                    candidates = listOf("الذهب", "الفضة", "البلاتين"),
                    matchedDefinitions = listOf("الذهب: معدن أصفر نفيس"),
                )
            },
        )

        // 1. Gemini audio triggers conditional retry because 1st anagram is invalid, forwards streaming partials, and keeps lexicon alternatives
        val gemRes = router.askFromAudio(
            audioBytes = byteArrayOf(1, 2, 3),
            contextHint = "",
            config = AiRequestConfig(
                provider = AiProvider.GEMINI,
                voiceInputMode = VoiceInputMode.DIRECT_AUDIO,
                lexiconCandidates = listOf("بحر / حبر", "رحب"),
            ),
            onPartialAnswer = { streamedPartials.add(it) },
        )
        assertEquals(2, geminiCalls)
        assertEquals("بحر / حبر", gemRes.answer)
        assertTrue(streamedPartials.contains("بحر"))
        assertTrue(gemRes.alternatives.contains("ربح"))
        assertTrue(gemRes.alternatives.contains("رحب"))

        // 2. OpenAI routes audio through STT first, runs lexiconLookup, picks AI best word, blends unused candidates, and replaces bogus elapsedMs
        val openAiRes = router.askFromAudio(
            audioBytes = byteArrayOf(4, 5),
            contextHint = "",
            config = AiRequestConfig(provider = AiProvider.OPENAI),
        )
        assertEquals(1, openAiCalls)
        assertEquals("الذهب", openAiRes.answer)
        assertTrue(lastOpenAiSystemInstruction.contains("الذهب: معدن أصفر نفيس"))
        assertTrue(openAiRes.alternatives.contains("الفضة"))
        assertFalse(openAiRes.alternatives.contains("الذهب"))
        assertTrue(openAiRes.elapsedMs in 0L..ElapsedTimeFormatter.MAX_VALID_ELAPSED_MS)

        // 3. Anthropic image routing
        val antRes = router.askFromImage(
            imageBytes = byteArrayOf(9, 8),
            contextHint = "",
            config = AiRequestConfig(provider = AiProvider.ANTHROPIC),
        )
        assertEquals(1, anthropicCalls)
        assertEquals("بغداد", antRes.answer)
    }

    @Test
    fun `process voice, text with local lexicon, image, alternatives, confirmation, and correction loop work end to end`() = runTest {
        val fakePrefs = FakePreferencesRepository(
            PreferencesSnapshot(
                removeHamza = true,
                selectedProvider = AiProvider.OPENAI,
                providerApiKeys = mapOf(AiProvider.OPENAI to "sk-openai"),
                providerModels = mapOf(AiProvider.OPENAI to "gpt-4o-mini"),
                voiceInputMode = VoiceInputMode.STT_FIRST,
                useGoogleSearch = true,
                thinkingMode = ThinkingMode.HIGH,
            )
        )
        var lastConfig: AiRequestConfig? = null
        val fakeGateway = object : VoiceAssistantGateway {
            override suspend fun askFromAudio(
                audioBytes: ByteArray,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ): VoiceQueryResult {
                lastConfig = config
                return VoiceQueryResult(
                    answer = "أمير / رمي.",
                    topic = "بحر حرب",
                    questionPattern = "نفس الحروف",
                    heard = "بحر حرب: قائد / قذف",
                    check = "نفس الحروف",
                    alternatives = listOf("أمير / مير", "أمير / رمي"),
                    elapsedMs = 380L,
                    isError = false,
                )
            }

            override suspend fun askFromText(
                spokenText: String,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ): VoiceQueryResult {
                lastConfig = config
                return VoiceQueryResult(
                    answer = "أبوظبي.",
                    topic = "جغرافيا",
                    heard = spokenText,
                    alternatives = listOf("دبي", "أبوظبي"),
                    elapsedMs = 240L,
                    isError = false,
                )
            }

            override suspend fun askFromImage(
                imageBytes: ByteArray,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ): VoiceQueryResult {
                lastConfig = config
                return VoiceQueryResult(
                    answer = "أب / با.",
                    topic = "مرايا",
                    heard = "اقلب الحروف",
                    elapsedMs = 420L,
                    isError = false,
                )
            }

            override suspend fun extractSpokenAnswerOnly(
                audioBytes: ByteArray,
                topic: String,
                heardQuestion: String,
                config: AiRequestConfig,
            ): VoiceQueryResult {
                return VoiceQueryResult(
                    answer = "أحمد / دحما.",
                    topic = topic,
                    heard = heardQuestion,
                    elapsedMs = 210L,
                    isError = false,
                )
            }

            override suspend fun fetchAvailableModels(
                provider: AiProvider,
                apiKey: String,
                customBaseUrl: String,
            ): Result<List<String>> = Result.success(provider.suggestedModels)

            override suspend fun testConnection(
                provider: AiProvider,
                apiKey: String,
                modelName: String,
                customBaseUrl: String,
            ): Result<String> = Result.success("تم الاتصال")
        }

        val fakeLexicon = object : ArabicLexiconRepository {
            override val status: StateFlow<LexiconStatus> = MutableStateFlow(
                LexiconStatus(isLoaded = true, wordCount = 12_500, fileName = "lexicon.db")
            )

            override fun queryForHint(
                spokenOrTopicText: String,
                constraintKind: LetterConstraintKind?,
                seedWords: List<String>,
            ): LexiconQueryHint = LexiconQueryHint(
                candidates = listOf("أبوظبي", "العين"),
                matchedDefinitions = listOf("أبوظبي: عاصمة دولة الإمارات العربية المتحدة"),
                lookupElapsedMs = 2L,
            )

            override fun deleteLexicon() = Unit
        }

        val sessionUseCase = ManageSessionContextUseCase()
        val useCase = ProcessVoiceQuestionUseCase(
            preferencesRepository = fakePrefs,
            voiceAssistantGateway = fakeGateway,
            sessionContextUseCase = sessionUseCase,
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
            arabicLexiconRepository = fakeLexicon,
        )

        // Direct audio path
        val audioRes = useCase(byteArrayOf(1, 2, 3))
        assertFalse(audioRes.isError)
        assertEquals(AiProvider.OPENAI, lastConfig?.provider)
        assertEquals("sk-openai", lastConfig?.apiKey)
        assertEquals("امير، رمي", audioRes.answer)
        assertEquals(listOf("امير، مير"), audioRes.alternatives)
        assertEquals("بحر حرب", audioRes.topic)
        assertEquals("بحر حرب: قائد / قذف", fakePrefs.currentSnapshot().history.first().heard)

        // Spoken text STT path injects local lexicon candidates & definitions
        val textRes = useCase.processSpokenText("ما هي عاصمة الإمارات")
        assertFalse(textRes.isError)
        assertEquals("ابوظبي", textRes.answer)
        assertEquals(listOf("أبوظبي", "العين"), lastConfig?.lexiconCandidates)
        assertEquals(listOf("دبي"), textRes.alternatives)

        // User confirms with "صح" (passing rejected alternatives)
        useCase.saveConfirmedExample(
            heard = audioRes.heard,
            topic = audioRes.topic,
            answer = audioRes.answer,
            rejectedAnswers = listOf("امير، مير"),
        )
        assertEquals(1, fakePrefs.currentSnapshot().learnedExamples.size)
        assertEquals(listOf("امير، مير"), fakePrefs.currentSnapshot().learnedExamples.first().allRejected)

        // User corrects with "خطأ" -> voice correction
        val corrRes = useCase.processCorrectionAudio(
            audioBytes = byteArrayOf(4, 5, 6),
            topic = audioRes.topic,
            heardQuestion = audioRes.heard,
            wrongAnswer = audioRes.answer,
            existingRejected = audioRes.alternatives,
        )
        assertFalse(corrRes.isError)
        assertEquals("احمد، دحما", corrRes.answer)
        val latestLearned = fakePrefs.currentSnapshot().learnedExamples.first()
        assertTrue(latestLearned.isCorrection)
        assertEquals("امير، رمي", latestLearned.wrongAnswer)
        assertTrue(latestLearned.allRejected.contains("امير، رمي"))
        assertTrue(latestLearned.allRejected.contains("امير، مير"))
        assertEquals("احمد، دحما", latestLearned.answer)

        // Image processing also formats hamza
        val imageRes = useCase.processImage(byteArrayOf(7, 8, 9))
        assertFalse(imageRes.isError)
        assertEquals("مرايا", imageRes.topic)
        assertEquals("اب، با", imageRes.answer)
    }

    @Test
    fun `process image uses local OCR text-only routing when enabled and falls back to vision when missing`() = runTest {
        var textCalls = 0
        var imageCalls = 0
        var lastSpoken = ""

        val fakeGateway = object : VoiceAssistantGateway {
            override suspend fun askFromAudio(
                audioBytes: ByteArray,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ) = VoiceQueryResult("", "عام", elapsedMs = 0L, isError = true)

            override suspend fun askFromText(
                spokenText: String,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ): VoiceQueryResult {
                textCalls++
                lastSpoken = spokenText
                return VoiceQueryResult(
                    answer = "طوكيو",
                    topic = "جغرافيا",
                    heard = "",
                    elapsedMs = 95L,
                    isError = false,
                )
            }

            override suspend fun askFromImage(
                imageBytes: ByteArray,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ): VoiceQueryResult {
                imageCalls++
                return VoiceQueryResult(
                    answer = "باريس",
                    topic = "جغرافيا",
                    heard = "عاصمة فرنسا",
                    elapsedMs = 150L,
                    isError = false,
                )
            }

            override suspend fun extractSpokenAnswerOnly(audioBytes: ByteArray, topic: String, heardQuestion: String, config: AiRequestConfig) =
                VoiceQueryResult("", topic, elapsedMs = 0L, isError = true)

            override suspend fun fetchAvailableModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(emptyList<String>())

            override suspend fun testConnection(provider: AiProvider, apiKey: String, modelName: String, customBaseUrl: String) =
                Result.success("ok")
        }

        val readyOcr = object : OcrTextExtractor {
            override fun isReady(): Boolean = true
            override fun extractArabicText(imageBytes: ByteArray): Result<String> =
                Result.success("ما هي عاصمة اليابان؟")
        }

        val missingOcr = object : OcrTextExtractor {
            override fun isReady(): Boolean = false
            override fun extractArabicText(imageBytes: ByteArray): Result<String> =
                Result.failure(IllegalStateException("ara.traineddata missing"))
        }

        val prefs = FakePreferencesRepository(PreferencesSnapshot(useLocalOcrForImages = true))
        val ocrUseCase = ProcessVoiceQuestionUseCase(
            preferencesRepository = prefs,
            voiceAssistantGateway = fakeGateway,
            sessionContextUseCase = ManageSessionContextUseCase(),
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
            ocrTextExtractor = readyOcr,
        )

        val ocrRes = ocrUseCase.processImage(byteArrayOf(10, 20))
        assertEquals(1, textCalls)
        assertEquals(0, imageCalls)
        assertEquals("طوكيو", ocrRes.answer)
        assertEquals("ما هي عاصمة اليابان؟", lastSpoken)
        assertEquals("ما هي عاصمة اليابان؟", ocrRes.heard)

        val fallbackUseCase = ProcessVoiceQuestionUseCase(
            preferencesRepository = prefs,
            voiceAssistantGateway = fakeGateway,
            sessionContextUseCase = ManageSessionContextUseCase(),
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
            ocrTextExtractor = missingOcr,
        )
        val visionRes = fallbackUseCase.processImage(byteArrayOf(10, 20))
        assertEquals(1, imageCalls)
        assertEquals("باريس", visionRes.answer)
    }

    @Test
    fun `user error sanitizer hides raw stacktraces while preserving technicalDetails and heard text`() = runTest {
        val offlineErr = UserErrorSanitizer.fromThrowable(
            t = java.net.UnknownHostException("Unable to resolve host generativelanguage.googleapis.com"),
            providerLabel = "Gemini",
            modelName = "gemini-3.8-flash",
        )
        assertEquals("فُقد الاتصال بالإنترنت", offlineErr.userMessage)
        assertTrue(offlineErr.technicalDetails.contains("UnknownHostException"))
        assertTrue(offlineErr.technicalDetails.contains("gemini-3.8-flash"))

        val busyHttp = UserErrorSanitizer.fromHttpFailure(
            code = 503,
            responseBody = """{"error":{"message":"Service Unavailable"}}""",
            providerLabel = "Gemini",
            modelName = "gemini-3.5-pro",
            elapsedMs = 1250L,
        )
        assertEquals("الخدمة تحت ضغط مؤقت (HTTP 503)، أعد المحاولة", busyHttp.userMessage)
        assertTrue(busyHttp.technicalDetails.contains("503"))
        assertTrue(busyHttp.technicalDetails.contains("1.3 s") || busyHttp.technicalDetails.contains("1250 ms"))

        val authHttp = UserErrorSanitizer.fromHttpFailure(
            code = 401,
            responseBody = "Invalid API key",
            providerLabel = "OpenAI",
            modelName = "gpt-4o-mini",
            elapsedMs = 420L,
        )
        assertEquals("تحقق من مفتاح الذكاء الاصطناعي (HTTP 401)", authHttp.userMessage)
        assertTrue(authHttp.technicalDetails.contains("401"))
        assertTrue(authHttp.technicalDetails.contains("420 ms"))

        val failingGateway = object : VoiceAssistantGateway {
            override suspend fun askFromAudio(
                audioBytes: ByteArray,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ) = VoiceQueryResult("", "عام", elapsedMs = 0L, isError = true)

            override suspend fun askFromText(
                spokenText: String,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ) = VoiceQueryResult(
                answer = "فُقد الاتصال بالإنترنت",
                topic = "تنبيه",
                heard = spokenText,
                elapsedMs = 15L,
                isError = true,
                technicalDetails = "UnknownHostException: offline",
            )

            override suspend fun askFromImage(
                imageBytes: ByteArray,
                contextHint: String,
                config: AiRequestConfig,
                onPartialAnswer: ((String) -> Unit)?,
            ) = VoiceQueryResult("الخدمة مشغولة الآن، أعد المحاولة", "تنبيه", elapsedMs = 20L, isError = true)

            override suspend fun extractSpokenAnswerOnly(audioBytes: ByteArray, topic: String, heardQuestion: String, config: AiRequestConfig) =
                VoiceQueryResult("", topic, elapsedMs = 0L, isError = true)

            override suspend fun fetchAvailableModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(emptyList<String>())

            override suspend fun testConnection(provider: AiProvider, apiKey: String, modelName: String, customBaseUrl: String) =
                Result.success("ok")
        }

        val readyOcr = object : OcrTextExtractor {
            override fun isReady(): Boolean = true
            override fun extractArabicText(imageBytes: ByteArray) = Result.success("من هو مؤسس علم الجبر؟")
        }

        val ocrErrorUseCase = ProcessVoiceQuestionUseCase(
            preferencesRepository = FakePreferencesRepository(PreferencesSnapshot(useLocalOcrForImages = true)),
            voiceAssistantGateway = failingGateway,
            sessionContextUseCase = ManageSessionContextUseCase(),
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
            ocrTextExtractor = readyOcr,
        )
        val preservedErrResult = ocrErrorUseCase.processImage(byteArrayOf(1, 2, 3))
        assertTrue(preservedErrResult.isError)
        assertEquals("فُقد الاتصال بالإنترنت", preservedErrResult.answer)
        assertEquals("من هو مؤسس علم الجبر؟", preservedErrResult.heard)
        assertTrue(preservedErrResult.technicalDetails.contains("UnknownHostException"))
    }

    @Test
    fun `arabic rare lexicon index loads bundled json seed entries cleanly`() {
        val seedJson = """
            {
              "version": 1,
              "dialects": [
                { "colloquial": "هلاو", "region": "عراقية", "fusha": "أهلاً" }
              ],
              "fushaCore": [
                { "term": "الإستبرق", "root": "برق", "tag": "أنسجة", "clue": "غليظ الديباج" }
              ],
              "rareEntries": [
                { "term": "اليمامة", "root": "يمم", "tag": "تاريخ", "clue": "إقليم في نجد أو زرقاء اليمامة" }
              ]
            }
        """.trimIndent()
        val loaded = ArabicRareLexiconIndex.loadSeedFromJson(seedJson)
        assertTrue(loaded > 0)
        assertTrue(ArabicRareLexiconIndex.isSeedAssetMerged)
        val lookup = ArabicRareLexiconIndex.lookup("شنو معنى اليمامة الاستبرق هلاو")
        assertTrue(lookup.candidates.contains("اليمامة"))
        assertTrue(lookup.matchedDefinitions.any { it.contains("عراقية") })
    }

    @Test
    fun `provider tier flags distinguish free tier providers and default safely`() {
        assertEquals(ProviderTier.FREE, ProviderTier.fromPref(null))
        assertEquals(ProviderTier.PAID, ProviderTier.fromPref("PAID"))
        assertTrue(AiProvider.GEMINI.isFreeTier)
        assertTrue(AiProvider.GROQ.isFreeTier)
        assertTrue(AiProvider.OPENROUTER.isFreeTier)
        assertFalse(AiProvider.OPENAI.isFreeTier)
        assertFalse(AiProvider.ANTHROPIC.isFreeTier)
        assertFalse(AiProvider.CUSTOM.isFreeTier)
        assertFalse(PreferencesSnapshot().riddlesModeEnabled)
    }

    @Test
    fun `riddle rule matcher supports flexible matching, global rules, catalog fallback, and systemInstruction injection`() = runTest {
        val sampleJson = """
            {
              "app": "مضمار",
              "schema_version": 2,
              "global_rules": {
                "length_hint": "الرقم المرافق للسؤال يمثل عدد الحروف.",
                "number_agreement": "المفرد يقابله مفرد والجمع يقابله جمع.",
                "dialect_rule": "عند ذكر لهجة يُبحث عن الكلمة وفق نطقها في تلك اللهجة.",
                "synonym_fallback": "إذا لم يُعثر على مرادف مباشر يقبل المعنى الأقرب.",
                "rare_lexicon_rule": "عند وجود لفظ معجمي نادر يُرجع إلى المعاجم اللغوية.",
                "phonetic_shifts": {
                  "العراقي": "القاف ← كاف أو جيم حسب السؤال"
                }
              },
              "question_types": [
                {
                  "id": "maraya",
                  "name": "مرايا",
                  "answer_count": 2,
                  "rule": "مرادف لكل كلمة لتكوين عبارة معروفة."
                },
                {
                  "id": "maraya_mubham",
                  "name": "مرايا مبهم",
                  "answer_count": 1,
                  "rule": "قواعد مرايا لكن الكلمتين تشيران إلى مسمى واحد محدد.",
                  "example": { "question": "أصفر رنان", "answer": ["الذهب"] }
                },
                {
                  "id": "naqis_harfayn",
                  "name": "ناقص حرفين",
                  "answer_count": 1,
                  "rule": "أكمل الحرفين الناقصين لتكوين الكلمة الصحيحة."
                },
                {
                  "id": "muadala",
                  "name": "معادلة",
                  "answer_count": 1,
                  "rule": "ادمج المرادفات لتكوين كلمة واحدة."
                },
                {
                  "id": "bahr_harb",
                  "name": "بحر حرب",
                  "answer_count": 2,
                  "rule": "كلمتان مقلوبتان من نفس الحروف."
                },
                {
                  "type": "عكس الحرف",
                  "description": "اقلب ترتيب الحروف للحصول على الكلمة المطلوبة."
                }
              ]
            }
        """.trimIndent()

        val matcher = MatchRiddleRuleUseCase()
        val pack = matcher.parseJson(sampleJson)
        assertTrue(pack != null)
        assertNull(matcher.parseJson("{broken json"))

        // Null pack returns load_failed
        val failedMatch = matcher.buildMatchResult(null, "مرايا")
        assertEquals(com.example.domain.model.RiddleMatchResult.STATUS_LOAD_FAILED, failedMatch.status)
        assertEquals("", failedMatch.hint)

        // Exact longest-name match includes header, rule, answer_count, example, and applicable global rules
        val matched = matcher.buildMatchResult(pack, "مرايا مبهم 5 باللهجة العراقي")
        assertEquals(com.example.domain.model.RiddleMatchResult.STATUS_MATCHED, matched.status)
        assertEquals("مرايا مبهم", matched.matchedTypeName)
        assertTrue(matched.hint.startsWith(MatchRiddleRuleUseCase.MANDATORY_HEADER))
        assertTrue(matched.hint.contains("نوع السؤال: مرايا مبهم"))
        assertTrue(matched.hint.contains("عدد الإجابات: 1"))
        assertTrue(matched.hint.contains("القاعدة: قواعد مرايا لكن الكلمتين تشيران إلى مسمى واحد محدد."))
        assertTrue(matched.hint.contains("مثال: أصفر رنان => الذهب"))
        assertTrue(matched.hint.contains("الرقم المرافق للسؤال"))
        assertTrue(matched.hint.contains("المفرد يقابله مفرد"))
        assertTrue(matched.hint.contains("القاف ← كاف أو جيم"))
        assertTrue(matched.hint.contains("إذا لم يُعثر على مرادف مباشر"))

        // Flexible pattern matching: dashed blanks, equation '+', reversal cue, and alias fields
        assertEquals("ناقص حرفين", matcher.buildMatchResult(pack, "--س -ا-ل").matchedTypeName)
        assertEquals("معادلة", matcher.buildMatchResult(pack, "أصل 2 + أداة 3").matchedTypeName)
        assertEquals("بحر حرب", matcher.buildMatchResult(pack, "أعطني مقلوب الكلمة").matchedTypeName)
        val aliasMatch = matcher.buildMatchResult(pack, "عكس الحرف لـ باب")
        assertEquals("عكس الحرف", aliasMatch.matchedTypeName)
        assertTrue(aliasMatch.hint.contains("اقلب ترتيب الحروف"))

        // Non-matching query MUST fall back to compact catalog + global rules (never silently dropped)
        val fallback = matcher.buildMatchResult(pack, "ما عاصمة فرنسا؟")
        assertEquals(com.example.domain.model.RiddleMatchResult.STATUS_FALLBACK_CATALOG, fallback.status)
        assertEquals("catalog_fallback", fallback.matchedTypeName)
        assertTrue(fallback.hint.startsWith(MatchRiddleRuleUseCase.MANDATORY_FALLBACK_HEADER))
        assertTrue(fallback.hint.contains("قواعد عامة:"))
        assertTrue(fallback.hint.contains("مرايا مبهم"))
        assertTrue(fallback.hint.contains("معادلة"))
        assertTrue(fallback.hint.contains("الرقم المرافق للسؤال"))

        // Verify REAL GatewayRouter builds systemInstruction with rule FIRST only when enabled, and emits diagnostics
        var providerCalls = 0
        var capturedConfig: AiRequestConfig? = null
        val diagLogs = mutableListOf<String>()
        val fakeRiddleProvider = object : RiddleRulesProvider {
            override fun buildCompactHint(queryText: String): String = matchWithDiagnostics(queryText).hint
            override fun matchWithDiagnostics(queryText: String): com.example.domain.model.RiddleMatchResult {
                providerCalls++
                return matcher.buildMatchResult(pack, queryText)
            }
        }
        val fakeClient = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                capturedConfig = config
                return VoiceQueryResult("الذهب", "مرايا مبهم", elapsedMs = 25L, isError = false, modelUsed = "gemini-test")
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(emptyList<String>())
        }
        val fakeStt = object : SpeechToTextEngine {
            override suspend fun transcribe(audioBytes: ByteArray, config: AiRequestConfig, vocabularyHint: String) =
                Result.success("")
        }
        val realRouter = GatewayRouter(
            geminiClient = fakeClient,
            openAiClient = fakeClient,
            anthropicClient = fakeClient,
            sttEngine = fakeStt,
            letterValidator = ArabicLetterValidator(),
            onDiagnosticLog = { diagLogs.add(it) },
        )

        // Disabled by default: provider never called, systemInstruction completely clean
        val prefs = FakePreferencesRepository(PreferencesSnapshot(riddlesModeEnabled = false, useGoogleSearch = true))
        val uc = ProcessVoiceQuestionUseCase(
            preferencesRepository = prefs,
            voiceAssistantGateway = realRouter,
            sessionContextUseCase = ManageSessionContextUseCase(),
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
            riddleRulesProvider = fakeRiddleProvider,
        )
        uc.processSpokenText("مرايا مبهم أصفر رنان")
        assertEquals(0, providerCalls)
        val sysOff = capturedConfig?.systemInstruction.orEmpty()
        assertFalse(sysOff.contains("وضع الألغاز مُفعّل"))
        assertFalse(sysOff.contains("مرايا مبهم"))
        assertTrue(diagLogs.last().contains("riddles=false"))
        assertTrue(diagLogs.last().contains("match=disabled"))
        assertTrue(diagLogs.last().contains("model=gemini-test"))
        assertTrue(diagLogs.last().contains("search=on"))
        assertTrue(diagLogs.last().contains("thinking=AUTO_SMART"))

        // Enabled explicitly: rule placed at the VERY START of systemInstruction sent to the model
        prefs.setRiddlesModeEnabled(true)
        uc.processSpokenText("مرايا مبهم أصفر رنان")
        assertEquals(1, providerCalls)
        val sysOn = capturedConfig?.systemInstruction.orEmpty()
        assertTrue(sysOn.startsWith(MatchRiddleRuleUseCase.MANDATORY_HEADER))
        assertTrue(sysOn.contains("نوع السؤال: مرايا مبهم"))
        assertTrue(sysOn.contains("عدد الإجابات: 1"))
        assertTrue(diagLogs.last().contains("riddles=true"))
        assertTrue(diagLogs.last().contains("match=مرايا مبهم"))
        assertTrue(diagLogs.last().contains("file="))
    }

    @Test
    fun `discussion mode sends image with note and follow-up keeps previous answer image riddle rule and strict formatting`() = runTest {
        val sampleJson = """
            {
              "global_rules": {
                "number_agreement": "المفرد يقابله مفرد والجمع يقابله جمع."
              },
              "question_types": [
                {
                  "id": "maraya_mubham",
                  "name": "مرايا مبهم",
                  "answer_count": 1,
                  "rule": "كلمتان تشيران لمسمى واحد."
                }
              ]
            }
        """.trimIndent()
        val matcher = MatchRiddleRuleUseCase()
        val pack = matcher.parseJson(sampleJson)
        val riddleProvider = object : RiddleRulesProvider {
            override fun buildCompactHint(queryText: String): String = matchWithDiagnostics(queryText).hint
            override fun matchWithDiagnostics(queryText: String) = matcher.buildMatchResult(pack, queryText)
        }

        var usedImagePayload = false
        var usedTextPayload = false
        var capturedImageBytes: ByteArray? = null
        var capturedSystemInstruction = ""
        val diagLogs = mutableListOf<String>()

        val fakeClient = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                capturedSystemInstruction = config.systemInstruction
                return when (payload) {
                    is QueryPayload.Image -> {
                        usedImagePayload = true
                        capturedImageBytes = payload.bytes
                        VoiceQueryResult("أحمد / خالد ٣", "مرايا مبهم", heard = "مرايا مبهم أصفر رنان", elapsedMs = 15L, isError = false, modelUsed = "gemini-vision")
                    }
                    is QueryPayload.Text -> {
                        usedTextPayload = true
                        VoiceQueryResult("جواب1 / جواب2", "عام", heard = payload.spokenText, elapsedMs = 12L, isError = false, modelUsed = "gemini-text")
                    }
                    is QueryPayload.Audio -> VoiceQueryResult("", "عام", elapsedMs = 10L, isError = true)
                    is QueryPayload.MultiModal -> VoiceQueryResult("متعدد", "مرايا مبهم", elapsedMs = 11L, isError = false, modelUsed = "gemini-multimodal")
                }
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(emptyList<String>())
        }
        val fakeStt = object : SpeechToTextEngine {
            override suspend fun transcribe(audioBytes: ByteArray, config: AiRequestConfig, vocabularyHint: String) =
                Result.success("")
        }
        val realRouter = GatewayRouter(
            geminiClient = fakeClient,
            openAiClient = fakeClient,
            anthropicClient = fakeClient,
            sttEngine = fakeStt,
            letterValidator = ArabicLetterValidator(),
            onDiagnosticLog = { diagLogs.add(it) },
        )

        val prefs = FakePreferencesRepository(PreferencesSnapshot(riddlesModeEnabled = true))
        val uc = ProcessVoiceQuestionUseCase(
            preferencesRepository = prefs,
            voiceAssistantGateway = realRouter,
            sessionContextUseCase = ManageSessionContextUseCase(),
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
            riddleRulesProvider = riddleProvider,
        )

        val imgBytes = byteArrayOf(1, 2, 3, 4)
        uc.processImage(imageBytes = imgBytes, discussionNote = "مرايا مبهم الحرف الثالث ه")
        assertTrue(usedImagePayload)
        assertEquals(4, capturedImageBytes?.size)
        assertTrue(capturedSystemInstruction.startsWith(MatchRiddleRuleUseCase.MANDATORY_HEADER))
        assertTrue(capturedSystemInstruction.contains("نوع السؤال: مرايا مبهم"))
        assertTrue(capturedSystemInstruction.contains("الحرف الثالث ه"))

        // Follow-up discussion with image keeps image + previous question + previous answer + note + riddle rule + formatting
        usedImagePayload = false
        capturedImageBytes = null
        val discussedWithImage = uc.discussAnswer(
            previousQuestion = "مرايا مبهم أصفر رنان",
            previousAnswer = "نحاس",
            discussionNote = "المقصود جمع ومعدن ثمين",
            imageBytes = imgBytes,
        )
        assertTrue(usedImagePayload)
        assertEquals(4, capturedImageBytes?.size)
        assertTrue(capturedSystemInstruction.startsWith(MatchRiddleRuleUseCase.MANDATORY_HEADER))
        assertTrue(capturedSystemInstruction.contains("السؤال السابق: مرايا مبهم أصفر رنان"))
        assertTrue(capturedSystemInstruction.contains("الإجابة السابقة: نحاس"))
        assertTrue(capturedSystemInstruction.contains("المقصود جمع ومعدن ثمين"))
        assertEquals("أحمد، خالد 3", discussedWithImage.answer)
        assertTrue(diagLogs.last().contains("riddles=true"))
        assertTrue(diagLogs.last().contains("match=مرايا مبهم"))

        // Follow-up discussion without image falls back cleanly to text endpoint and preserves catalog fallback
        usedTextPayload = false
        val discussedTextOnly = uc.discussAnswer(
            previousQuestion = "سؤال سريع",
            previousAnswer = "قديم",
            discussionNote = "عدّل للجمع",
            imageBytes = null,
        )
        assertTrue(usedTextPayload)
        assertTrue(capturedSystemInstruction.startsWith(MatchRiddleRuleUseCase.MANDATORY_FALLBACK_HEADER))
        assertTrue(capturedSystemInstruction.contains("الإجابة السابقة: قديم"))
        assertTrue(capturedSystemInstruction.contains("عدّل للجمع"))
        assertEquals("جواب1، جواب2", discussedTextOnly.answer)
    }

    @Test
    fun `defaults enable local stt and local screenshot without ocr by default`() {
        val snapshot = PreferencesSnapshot()
        assertEquals(VoiceInputMode.STT_FIRST, VoiceInputMode.fromPref(null))
        assertEquals(VoiceInputMode.STT_FIRST, snapshot.voiceInputMode)
        assertEquals(ScreenCaptureMode.ACCESSIBILITY_FIRST, snapshot.screenCaptureMode)
        assertFalse(snapshot.useLocalOcrForImages)
    }

    @Test
    fun `specialized riddle type file profile includes steps constraints format example and filtered global rules`() {
        val catalogJson = """
            {
              "global_rules": {
                "number_agreement": "المفرد يقابله مفرد والجمع يقابله جمع.",
                "unused_rule": "قاعدة غير مطلوبة لهذا النوع."
              },
              "question_types": [
                {
                  "id": "maraya_mubham",
                  "name": "مرايا مبهم",
                  "answer_count": 1,
                  "rule": "ملخص من الفهرس العام."
                }
              ]
            }
        """.trimIndent()
        val profileJson = """
            {
              "id": "maraya_mubham",
              "name": "مرايا مبهم",
              "aliases": ["لغز المرايا المبهم"],
              "answer_count": 1,
              "rule": "كلمتان تشيران إلى مسمى واحد محدد.",
              "solving_steps": ["حلل الكلمة الأولى", "حلل الكلمة الثانية", "اجمع المعنى المشترك"],
              "constraints": ["إجابة واحدة فقط"],
              "output_format": "كلمة واحدة فقط بدون شرح",
              "example": { "question": "أصفر رنان", "answer": ["الذهب"] },
              "global_rule_keys": ["number_agreement"]
            }
        """.trimIndent()

        val matcher = MatchRiddleRuleUseCase()
        val pack = matcher.parseJson(catalogJson)
        val profile = matcher.parseTypeProfileJson(profileJson)
        assertTrue(pack != null)
        assertTrue(profile != null)

        val result = matcher.buildSpecializedMatchResult(
            profile = profile!!,
            globalRules = pack!!.globalRules,
            queryText = "مرايا مبهم أصفر رنان",
        )
        assertEquals("types/maraya_mubham.json", result.matchedFileName)
        assertTrue(result.hint.startsWith(MatchRiddleRuleUseCase.MANDATORY_HEADER))
        assertTrue(result.hint.contains("ملف التخصيص النشط: types/maraya_mubham.json"))
        assertTrue(result.hint.contains("خطوات الحل الدقيقة (داخلياً):"))
        assertTrue(result.hint.contains("1. حلل الكلمة الأولى"))
        assertTrue(result.hint.contains("قيود التحقق الإلزامية:"))
        assertTrue(result.hint.contains("إجابة واحدة فقط"))
        assertTrue(result.hint.contains("صيغة الإخراج المطلوبة: كلمة واحدة فقط بدون شرح"))
        assertTrue(result.hint.contains("مثال: أصفر رنان => الذهب"))
        assertTrue(result.hint.contains("المفرد يقابله مفرد"))
        assertFalse(result.hint.contains("قاعدة غير مطلوبة لهذا النوع"))
    }

    @Test
    fun `voice-first multimodal discussion routes extra images and audio through askMultiModal`() = runTest {
        val sampleJson = """
            {
              "global_rules": { "number_agreement": "المفرد يقابله مفرد." },
              "question_types": [
                { "id": "maraya_mubham", "name": "مرايا مبهم", "answer_count": 1, "rule": "كلمتان لمسمى واحد." }
              ]
            }
        """.trimIndent()
        val matcher = MatchRiddleRuleUseCase()
        val pack = matcher.parseJson(sampleJson)
        val riddleProvider = object : RiddleRulesProvider {
            override fun buildCompactHint(queryText: String): String = matchWithDiagnostics(queryText).hint
            override fun matchWithDiagnostics(queryText: String) = matcher.buildMatchResult(pack, queryText)
        }

        var capturedMultiModal: QueryPayload.MultiModal? = null
        var capturedConfig: AiRequestConfig? = null
        val diagLogs = mutableListOf<String>()

        val fakeClient = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                capturedConfig = config
                if (payload is QueryPayload.MultiModal) {
                    capturedMultiModal = payload
                    return VoiceQueryResult("الذهب", "مرايا مبهم", heard = "مرايا مبهم", elapsedMs = 20L, isError = false, modelUsed = "gemini-mm")
                }
                return VoiceQueryResult("", "عام", elapsedMs = 10L, isError = true)
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(emptyList<String>())
        }
        val fakeStt = object : SpeechToTextEngine {
            override suspend fun transcribe(audioBytes: ByteArray, config: AiRequestConfig, vocabularyHint: String) =
                Result.success("ركز على الحرف الثالث في الصورة الثانية")
        }
        val realRouter = GatewayRouter(
            geminiClient = fakeClient,
            openAiClient = fakeClient,
            anthropicClient = fakeClient,
            sttEngine = fakeStt,
            letterValidator = ArabicLetterValidator(),
            onDiagnosticLog = { diagLogs.add(it) },
        )

        val prefs = FakePreferencesRepository(
            PreferencesSnapshot(
                riddlesModeEnabled = true,
                voiceInputMode = VoiceInputMode.STT_FIRST,
            )
        )
        val uc = ProcessVoiceQuestionUseCase(
            preferencesRepository = prefs,
            voiceAssistantGateway = realRouter,
            sessionContextUseCase = ManageSessionContextUseCase(),
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
            riddleRulesProvider = riddleProvider,
        )

        val originalImg = byteArrayOf(1, 2, 3)
        val extraImg = byteArrayOf(4, 5, 6, 7)
        val voiceBytes = byteArrayOf(9, 8, 7, 6)

        // STT_FIRST mode transcribes discussion voice + merges original & extra images into MultiModal payload
        val sttResult = uc.discussAnswer(
            previousQuestion = "مرايا مبهم أصفر رنان",
            previousAnswer = "نحاس",
            discussionNote = "",
            imageBytes = originalImg,
            extraImages = listOf(extraImg),
            discussionAudioBytes = voiceBytes,
        )
        assertEquals("الذهب", sttResult.answer)
        assertEquals(2, capturedMultiModal?.images?.size)
        assertNull(capturedMultiModal?.audioBytes)
        assertTrue(capturedConfig?.systemInstruction.orEmpty().contains("ركز على الحرف الثالث في الصورة الثانية"))
        assertTrue(capturedConfig?.systemInstruction.orEmpty().contains("السؤال السابق: مرايا مبهم أصفر رنان"))
        assertTrue(capturedConfig?.systemInstruction.orEmpty().contains("الإجابة السابقة: نحاس"))
        assertTrue(diagLogs.last().contains("file="))

        // DIRECT_AUDIO mode sends audio bytes directly alongside original & extra images
        prefs.setVoiceInputMode(VoiceInputMode.DIRECT_AUDIO)
        capturedMultiModal = null
        val directResult = uc.discussAnswer(
            previousQuestion = "مرايا مبهم أصفر رنان",
            previousAnswer = "نحاس",
            discussionNote = "",
            imageBytes = originalImg,
            extraImages = listOf(extraImg),
            discussionAudioBytes = voiceBytes,
        )
        assertEquals("الذهب", directResult.answer)
        assertEquals(2, capturedMultiModal?.images?.size)
        assertEquals(4, capturedMultiModal?.audioBytes?.size)
        assertTrue(capturedConfig?.systemInstruction.orEmpty().startsWith(MatchRiddleRuleUseCase.MANDATORY_HEADER))
    }

    @Test
    fun `error sanitizer distinguishes HTTP 429 503 502 and ignores unrelated digits`() {
        val r429 = UserErrorSanitizer.fromHttpFailure(429, "Quota exceeded", "Gemini", "gemini-4-hydrogen", elapsedMs = 800L)
        val r503 = UserErrorSanitizer.fromHttpFailure(503, "Overloaded", "Gemini", "gemini-4-hydrogen", elapsedMs = 1400L)
        val r502 = UserErrorSanitizer.fromHttpFailure(502, "Bad Gateway", "Gemini", "gemini-3.5-flash-lite", elapsedMs = 950L)

        assertTrue(r429.userMessage.contains("429"))
        assertTrue(r503.userMessage.contains("503"))
        assertTrue(r502.userMessage.contains("502"))
        assertTrue(r429.userMessage != r503.userMessage)
        assertTrue(r503.userMessage != r502.userMessage)
        assertTrue(r429.technicalDetails.contains("800 ms"))
        assertTrue(r503.technicalDetails.contains("1400 ms"))
        assertTrue(r502.technicalDetails.contains("950 ms"))

        val bareDigitsErr = UserErrorSanitizer.fromThrowable(
            t = IllegalStateException("Parse failure at elapsed=500ms near line 502"),
            providerLabel = "Gemini",
            modelName = "gemini-4-hydrogen",
            elapsedMs = 500L,
        )
        assertTrue(!bareDigitsErr.userMessage.contains("مشغولة"))
        assertTrue(!bareDigitsErr.userMessage.contains("ضغط مؤقت"))
        assertTrue(!bareDigitsErr.userMessage.contains("البوابة"))
        assertTrue(bareDigitsErr.technicalDetails.contains("500 ms"))

        val explicitGatewayErr = UserErrorSanitizer.fromThrowable(
            t = IllegalStateException("HTTP 502 Bad Gateway"),
            providerLabel = "Gemini",
            modelName = "gemini-4-hydrogen",
            elapsedMs = 700L,
        )
        assertTrue(explicitGatewayErr.userMessage.contains("البوابة"))
    }

    @Test
    fun `riddle rule hint is capped to MAX_RIDDLE_HINT_CHARS even for oversized packs`() {
        val longRule = "قاعدة طويلة جداً ".repeat(260)
        val bigTypes = (1..10).map { i ->
            RiddleQuestionType(
                id = "type_$i",
                name = "نوع رقم $i",
                answerCount = 1,
                rule = longRule,
                exampleQuestion = "سؤال تجريبي $i",
                exampleAnswers = listOf("جواب"),
            )
        }
        val bigPack = RiddleRulesPack(questionTypes = bigTypes)
        val matcher = MatchRiddleRuleUseCase()

        val matched = matcher.buildMatchResult(bigPack, "نوع رقم 1")
        assertTrue(matched.hint.length <= MatchRiddleRuleUseCase.MAX_RIDDLE_HINT_CHARS)
        assertTrue(matched.hint.isNotEmpty())

        val fallback = matcher.buildMatchResult(bigPack, "استفهام عام مختلف تماما")
        assertTrue(fallback.hint.length <= MatchRiddleRuleUseCase.MAX_RIDDLE_HINT_CHARS)
        assertEquals(RiddleMatchResult.STATUS_FALLBACK_CATALOG, fallback.status)
    }

    private class FakePreferencesRepository(initial: PreferencesSnapshot) : PreferencesRepository {
        private val _state = MutableStateFlow(initial)
        override val state: StateFlow<PreferencesSnapshot> = _state

        override fun currentSnapshot(): PreferencesSnapshot = _state.value

        override fun setDarkTheme(isDark: Boolean) {
            _state.value = _state.value.copy(isDarkTheme = isDark)
        }

        override fun setRemoveHamza(removeHamza: Boolean) {
            _state.value = _state.value.copy(removeHamza = removeHamza)
        }

        override fun setRiddlesModeEnabled(enabled: Boolean) {
            _state.value = _state.value.copy(riddlesModeEnabled = enabled)
        }

        override fun setProviderTier(tier: ProviderTier) {
            _state.value = _state.value.copy(providerTier = tier)
        }

        override fun setManualTopic(topic: String) {
            _state.value = _state.value.copy(manualTopic = topic)
        }

        override fun setUseGoogleSearch(enabled: Boolean) {
            _state.value = _state.value.copy(useGoogleSearch = enabled)
        }

        override fun setThinkingMode(mode: ThinkingMode) {
            _state.value = _state.value.copy(thinkingMode = mode)
        }

        override fun setAutoStopOnSilence(enabled: Boolean) {
            _state.value = _state.value.copy(autoStopOnSilence = enabled)
        }

        override fun setVoiceInputMode(mode: VoiceInputMode) {
            _state.value = _state.value.copy(voiceInputMode = mode)
        }

        override fun setScreenCaptureMode(mode: ScreenCaptureMode) {
            _state.value = _state.value.copy(screenCaptureMode = mode)
        }

        override fun setUseLocalOcrForImages(enabled: Boolean) {
            _state.value = _state.value.copy(useLocalOcrForImages = enabled)
        }

        override fun setShowScreenshotInPill(enabled: Boolean) {
            _state.value = _state.value.copy(showScreenshotInPill = enabled)
        }

        override fun setPillScale(scale: Float) {
            _state.value = _state.value.copy(pillScale = scale)
        }

        override fun setPillAlpha(alpha: Float) {
            _state.value = _state.value.copy(pillAlpha = alpha)
        }

        override fun setSelectedProvider(provider: AiProvider) {
            _state.value = _state.value.copy(selectedProvider = provider)
        }

        override fun setOnboardingCompleted(completed: Boolean) {
            _state.value = _state.value.copy(isOnboardingCompleted = completed)
        }

        override fun saveProviderConfig(
            provider: AiProvider,
            apiKey: String,
            modelName: String,
            customBaseUrl: String,
        ) {
            val keys = _state.value.providerApiKeys.toMutableMap()
            keys[provider] = apiKey
            val models = _state.value.providerModels.toMutableMap()
            if (modelName.isNotBlank()) models[provider] = modelName
            _state.value = _state.value.copy(
                providerApiKeys = keys,
                providerModels = models,
                customBaseUrl = if (provider == AiProvider.CUSTOM) customBaseUrl else _state.value.customBaseUrl,
            )
        }

        override fun addHistoryItem(item: HistoryItem) {
            val updated = (listOf(item) + _state.value.history).take(PreferencesSnapshot.MAX_HISTORY)
            _state.value = _state.value.copy(history = updated)
        }

        override fun clearHistory() {
            _state.value = _state.value.copy(history = emptyList())
        }

        override fun mergeImportedTopics(
            topics: List<LearnedTopic>,
            fileName: String,
            guideInstruction: String,
        ) {
            _state.value = _state.value.copy(
                learnedTopics = topics,
                importedFileName = fileName,
                importedGuideInstruction = guideInstruction,
            )
        }

        override fun recordLearnedQuestion(topic: String, pattern: String) {
            val current = _state.value.learnedTopics.toMutableList()
            val idx = current.indexOfFirst { it.name == topic }
            if (idx >= 0) {
                val existing = current[idx]
                current[idx] = existing.copy(
                    patterns = (existing.patterns + pattern).distinct(),
                    hitCount = existing.hitCount + 1,
                )
            } else {
                current.add(LearnedTopic(name = topic, patterns = listOf(pattern), hitCount = 1))
            }
            _state.value = _state.value.copy(learnedTopics = current)
        }

        override fun clearLearnedTopics() {
            _state.value = _state.value.copy(
                learnedTopics = emptyList(),
                importedFileName = "",
                importedGuideInstruction = "",
            )
        }

        override fun addLearnedExample(example: LearnedExample) {
            val updated = (listOf(example) + _state.value.learnedExamples)
                .take(PreferencesSnapshot.MAX_LEARNED_EXAMPLES)
            _state.value = _state.value.copy(learnedExamples = updated)
        }

        override fun updateLearnedExample(example: LearnedExample) {
            val updated = _state.value.learnedExamples.map { if (it.id == example.id) example else it }
            _state.value = _state.value.copy(learnedExamples = updated)
        }

        override fun deleteLearnedExample(id: String) {
            _state.value = _state.value.copy(
                learnedExamples = _state.value.learnedExamples.filterNot { it.id == id }
            )
        }

        override fun mergeLearnedExamples(examples: List<LearnedExample>) {
            val merged = (examples + _state.value.learnedExamples)
                .distinctBy { "${it.topic}|${it.heard}|${it.answer}" }
                .take(PreferencesSnapshot.MAX_LEARNED_EXAMPLES)
            _state.value = _state.value.copy(learnedExamples = merged)
        }

        override fun clearLearnedExamples() {
            _state.value = _state.value.copy(learnedExamples = emptyList())
        }
    }
}
