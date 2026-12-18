package com.example

import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.ThinkingMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.PreferencesRepository
import com.example.domain.repository.VoiceAssistantGateway
import com.example.domain.usecase.FormatArabicAnswerUseCase
import com.example.domain.usecase.ImportQuestionGuideUseCase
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
    fun `format use case cleans fences, punctuation, and hamzas`() {
        val formatter = FormatArabicAnswerUseCase()
        val raw = "```json\nتوماس أديسون.\n```"
        assertEquals("توماس أديسون", formatter(raw, removeHamza = false))
        assertEquals("توماس اديسون", formatter(raw, removeHamza = true))
    }

    @Test
    fun `import question guide parses text and json formats`() {
        val importer = ImportQuestionGuideUseCase()
        val textGuide = """
            فوازير سريعة: يبدأ بسؤال من أنا، يطلب اسم شيء أو شخص
            تحدي الأرقام | كم عدد، متى حدث
        """.trimIndent()
        val parsedText = importer.parse(textGuide)
        assertEquals(2, parsedText.size)
        assertEquals("فوازير سريعة", parsedText[0].name)
        assertEquals(2, parsedText[0].patterns.size)

        val jsonGuide = """[{"name":"أمثال شعبية","patterns":["أكمل المثل","ما المقصود بالمثل"]}]"""
        val parsedJson = importer.parse(jsonGuide)
        assertEquals(1, parsedJson.size)
        assertEquals("أمثال شعبية", parsedJson[0].name)
        assertTrue(parsedJson[0].patterns.contains("أكمل المثل"))
    }

    @Test
    fun `manual topic appears strictly before learned guide and session context`() {
        val sessionUseCase = ManageSessionContextUseCase()
        sessionUseCase.recordTurn(topic = "تاريخ", pattern = "متى حدث", answer = "1969", heard = "متى هبط الإنسان على القمر")
        val hint = sessionUseCase.buildContextHint(
            manualTopic = "ألغاز شعبية",
            learnedTopics = listOf(LearnedTopic(name = "تاريخ", patterns = listOf("متى حدث"), hitCount = 2)),
        )
        val manualIdx = hint.indexOf("ألغاز شعبية")
        val guideIdx = hint.indexOf("دليل أنواع الأسئلة")
        val sessionIdx = hint.indexOf("سياق الأسئلة الأخيرة")
        assertTrue(manualIdx in 0 until guideIdx)
        assertTrue(guideIdx in 0 until sessionIdx)
    }

    @Test
    fun `process voice question forwards search & thinking settings and saves heard transcript`() = runTest {
        val fakePrefs = FakePreferencesRepository(
            PreferencesSnapshot(
                removeHamza = true,
                useGoogleSearch = true,
                thinkingMode = ThinkingMode.DEEP,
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
                    answer = "توماس أديسون.",
                    topic = "ألغاز المخترعين",
                    questionPattern = "من اخترع الشيء الفلاني",
                    heard = "من اخترع المصباح الكهربائي",
                    elapsedMs = 380L,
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

        val result = useCase(byteArrayOf(1, 2, 3))
        assertFalse(result.isError)
        assertTrue(capturedSearch)
        assertEquals(ThinkingMode.DEEP, capturedThinking)
        assertEquals("توماس اديسون", result.answer)
        assertEquals("ألغاز المخترعين", result.topic)
        assertEquals("من اخترع المصباح الكهربائي", result.heard)
        assertEquals("من اخترع المصباح الكهربائي", fakePrefs.currentSnapshot().history.first().heard)
        assertEquals(1, fakePrefs.currentSnapshot().learnedTopics.size)
        assertEquals("من اخترع الشيء الفلاني", fakePrefs.currentSnapshot().learnedTopics[0].patterns.first())

        val hint = sessionUseCase.buildContextHint(
            manualTopic = PreferencesSnapshot.MODE_AUTO,
            learnedTopics = fakePrefs.currentSnapshot().learnedTopics,
        )
        assertTrue(hint.contains("ألغاز المخترعين"))
        assertTrue(hint.contains("من اخترع الشيء الفلاني"))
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
    }
}
