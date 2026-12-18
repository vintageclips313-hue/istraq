package com.example

import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceQueryResult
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
    fun `arabic letter validator verifies 12 puzzle letter constraints`() {
        val validator = ArabicLetterValidator()

        // بحر حرب: two anagrams
        assertTrue(validator.validate("بحر حرب", "جمر / مرج").isValid)
        assertFalse(validator.validate("بحر حرب", "جمر / باب").isValid)
        assertFalse(validator.validate("بحر حرب", "جمر / جمر").isValid)

        // بحر حرب حبر: three anagrams (including hamza/tashkeel normalization)
        assertTrue(validator.validate("بحر حرب حبر", "بَحْر / حَرْب / حِبْر").isValid)
        assertFalse(validator.validate("بحر حرب حبر", "بحر / حرب").isValid)

        // بحر حب: exact one letter deleted
        assertTrue(validator.validate("بحر حب", "بحر / حب").isValid)
        assertFalse(validator.validate("بحر حب", "سماء / ارض").isValid)

        // تنقيص حرف: exact one letter deleted when pair returned
        assertTrue(validator.validate("تنقيص حرف", "سالم / سلم").isValid)
        assertFalse(validator.validate("تنقيص حرف", "مضمار / مر").isValid)

        // تغيير حرف: same length, single character diff
        assertTrue(validator.validate("تغيير حرف", "قلم / علم").isValid)
        assertFalse(validator.validate("تغيير حرف", "قلم / بلد").isValid)

        // تشابك: interleaved two intermediate words from check field
        assertTrue(validator.validate("تشابك", "بنحور", checkField = "بحر + نور").isValid)
        assertFalse(validator.validate("تشابك", "مضمار", checkField = "بحر + نور").isValid)
    }

    @Test
    fun `import question guide keeps all patterns without truncation`() {
        val importer = ImportQuestionGuideUseCase()
        val textGuide = """
            بحر حرب: نمط 1، نمط 2، نمط 3، نمط 4، نمط 5، نمط 6، نمط 7، نمط 8، نمط 9، نمط 10
            تحدي الأرقام | كم عدد، متى حدث
        """.trimIndent()
        val parsedText = importer.parse(textGuide)
        assertEquals(2, parsedText.size)
        assertEquals("بحر حرب", parsedText[0].name)
        assertEquals(10, parsedText[0].patterns.size)

        val jsonGuide = """[{"name":"أمثال شعبية","patterns":["أكمل المثل","ما المقصود بالمثل"]}]"""
        val parsedJson = importer.parse(jsonGuide)
        assertEquals(1, parsedJson.size)
        assertEquals("أمثال شعبية", parsedJson[0].name)
        assertTrue(parsedJson[0].patterns.contains("أكمل المثل"))
    }

    @Test
    fun `learned memory json use case roundtrips examples and corrections`() {
        val jsonUseCase = LearnedMemoryJsonUseCase()
        val items = listOf(
            LearnedExample(
                id = "ok_1",
                heard = "بحر حرب: ما خمد لهبه / أرض ترعى فيها الدواب",
                topic = "بحر حرب",
                answer = "جمر / مرج",
                wrongAnswer = "",
                isCorrection = false,
                timestamp = 1000L,
            ),
            LearnedExample(
                id = "corr_2",
                heard = "تغيير حرف: أداة كتابة / معرفة",
                topic = "تغيير حرف",
                answer = "قلم / علم",
                wrongAnswer = "قلم / حلم",
                isCorrection = true,
                timestamp = 2000L,
            ),
        )

        val exported = jsonUseCase.exportToJson(items)
        val reimported = jsonUseCase.importFromJson(exported)
        assertEquals(2, reimported.size)
        assertEquals("جمر / مرج", reimported[0].answer)
        assertFalse(reimported[0].isCorrection)
        assertEquals("قلم / علم", reimported[1].answer)
        assertEquals("قلم / حلم", reimported[1].wrongAnswer)
        assertTrue(reimported[1].isCorrection)
    }

    @Test
    fun `focused topic context puts pinned topic rule, full guide, and corrections before session history`() {
        val sessionUseCase = ManageSessionContextUseCase()
        sessionUseCase.recordTurn(topic = "تاريخ", pattern = "متى حدث", answer = "1969", heard = "متى هبط الإنسان على القمر")
        val fullPatterns = (1..7).map { "قاعدة رقم $it" }
        val examples = listOf(
            LearnedExample(
                id = "e1",
                heard = "سؤال مؤكد",
                topic = "بحر حرب",
                answer = "بحر / حرب",
                isCorrection = false,
                timestamp = 10L,
            ),
            LearnedExample(
                id = "e2",
                heard = "سؤال مصحح",
                topic = "بحر حرب",
                answer = "جمر / مرج",
                wrongAnswer = "جمر / مرق",
                isCorrection = true,
                timestamp = 20L,
            ),
            LearnedExample(
                id = "e3",
                heard = "سؤال من نوع آخر",
                topic = "معاكاسات",
                answer = "ليل / نهار",
                isCorrection = true,
                timestamp = 30L,
            ),
        )

        val hint = sessionUseCase.buildContextHint(
            manualTopic = "بحر حرب",
            learnedTopics = listOf(
                LearnedTopic(name = "بحر حرب", patterns = fullPatterns, hitCount = 3),
                LearnedTopic(name = "معاكاسات", patterns = listOf("عكس الكلمة"), hitCount = 1),
            ),
            learnedExamples = examples,
        )

        val ruleIdx = hint.indexOf("بحر حرب")
        val seventhPatternIdx = hint.indexOf("قاعدة رقم 7")
        val corrIdx = hint.indexOf("جمر / مرج")
        val okIdx = hint.indexOf("بحر / حرب")
        val sessionIdx = hint.indexOf("سياق الأسئلة الأخيرة")

        assertTrue(ruleIdx >= 0)
        assertTrue(seventhPatternIdx > ruleIdx)
        assertTrue(corrIdx in (ruleIdx + 1) until okIdx)
        assertTrue(okIdx in 0 until sessionIdx)
        assertFalse(hint.contains("سؤال من نوع آخر"))
    }

    @Test
    fun `process voice, image, confirmation, and correction audio loop behave correctly`() = runTest {
        val fakePrefs = FakePreferencesRepository(
            PreferencesSnapshot(
                removeHamza = true,
                useGoogleSearch = true,
                thinkingMode = ThinkingMode.HIGH,
            )
        )
        var capturedSearch = false
        var capturedThinking = ThinkingMode.FAST
        val fakeGateway = object : VoiceAssistantGateway {
            override suspend fun askFromAudio(
                audioBytes: ByteArray,
                modelName: String,
                contextHint: String,
                customApiKey: String,
                useGoogleSearch: Boolean,
                thinkingMode: ThinkingMode,
            ): VoiceQueryResult {
                capturedSearch = useGoogleSearch
                capturedThinking = thinkingMode
                return VoiceQueryResult(
                    answer = "أمير / رمي.",
                    topic = "بحر حرب",
                    questionPattern = "نفس الحروف",
                    heard = "بحر حرب: قائد / قذف",
                    check = "نفس الحروف",
                    elapsedMs = 380L,
                    isError = false,
                )
            }

            override suspend fun askFromImage(
                imageBytes: ByteArray,
                modelName: String,
                contextHint: String,
                customApiKey: String,
                useGoogleSearch: Boolean,
                thinkingMode: ThinkingMode,
            ): VoiceQueryResult {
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
                modelName: String,
                topic: String,
                heardQuestion: String,
                customApiKey: String,
            ): VoiceQueryResult {
                return VoiceQueryResult(
                    answer = "أحمد / دحما.",
                    topic = topic,
                    heard = heardQuestion,
                    elapsedMs = 210L,
                    isError = false,
                )
            }
        }
        val sessionUseCase = ManageSessionContextUseCase()
        val useCase = ProcessVoiceQuestionUseCase(
            preferencesRepository = fakePrefs,
            voiceAssistantGateway = fakeGateway,
            sessionContextUseCase = sessionUseCase,
            formatArabicAnswerUseCase = FormatArabicAnswerUseCase(),
        )

        val audioRes = useCase(byteArrayOf(1, 2, 3))
        assertFalse(audioRes.isError)
        assertTrue(capturedSearch)
        assertEquals(ThinkingMode.HIGH, capturedThinking)
        assertEquals("امير / رمي", audioRes.answer)
        assertEquals("بحر حرب", audioRes.topic)
        assertEquals("بحر حرب: قائد / قذف", fakePrefs.currentSnapshot().history.first().heard)

        // User confirms with "صح"
        useCase.saveConfirmedExample(
            heard = audioRes.heard,
            topic = audioRes.topic,
            answer = audioRes.answer,
        )
        assertEquals(1, fakePrefs.currentSnapshot().learnedExamples.size)
        assertFalse(fakePrefs.currentSnapshot().learnedExamples.first().isCorrection)

        // User corrects with "خطأ" -> voice correction
        val corrRes = useCase.processCorrectionAudio(
            audioBytes = byteArrayOf(4, 5, 6),
            topic = audioRes.topic,
            heardQuestion = audioRes.heard,
            wrongAnswer = audioRes.answer,
        )
        assertFalse(corrRes.isError)
        assertEquals("احمد / دحما", corrRes.answer)
        val latestLearned = fakePrefs.currentSnapshot().learnedExamples.first()
        assertTrue(latestLearned.isCorrection)
        assertEquals("امير / رمي", latestLearned.wrongAnswer)
        assertEquals("احمد / دحما", latestLearned.answer)

        // Image processing also formats hamza
        val imageRes = useCase.processImage(byteArrayOf(7, 8, 9))
        assertFalse(imageRes.isError)
        assertEquals("مرايا", imageRes.topic)
        assertEquals("اب / با", imageRes.answer)
    }

    private class FakePreferencesRepository(initial: PreferencesSnapshot) : PreferencesRepository {
        private val _state = MutableStateFlow(initial)
        override val state: StateFlow<PreferencesSnapshot> = _state

        override fun currentSnapshot(): PreferencesSnapshot = _state.value

        override fun setRemoveHamza(removeHamza: Boolean) {
            _state.value = _state.value.copy(removeHamza = removeHamza)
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

        override fun saveApiSettings(apiKey: String, modelName: String) {
            _state.value = _state.value.copy(apiKey = apiKey, modelName = modelName)
        }

        override fun addHistoryItem(item: HistoryItem) {
            val updated = (listOf(item) + _state.value.history).take(PreferencesSnapshot.MAX_HISTORY)
            _state.value = _state.value.copy(history = updated)
        }

        override fun clearHistory() {
            _state.value = _state.value.copy(history = emptyList())
        }

        override fun mergeImportedTopics(topics: List<LearnedTopic>, fileName: String) {
            _state.value = _state.value.copy(learnedTopics = topics, importedFileName = fileName)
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
            _state.value = _state.value.copy(learnedTopics = emptyList(), importedFileName = "")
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
