package com.example.data.riddles

import android.content.Context
import com.example.domain.model.MatchRiddleRuleUseCase
import com.example.domain.model.RiddleRulesPack
import com.example.domain.model.RiddleRulesProvider

/**
 * Loads `assets/riddles/riddles_reference.json` lazily on first call.
 * Never accessed unless the user explicitly enables «وضع الألغاز» in Settings.
 * Fails silently if the asset is missing or malformed.
 */
class RiddleRulesRepository(
    context: Context,
    private val matcher: MatchRiddleRuleUseCase = MatchRiddleRuleUseCase(),
) : RiddleRulesProvider {
    private val appContext = context.applicationContext

    @Volatile
    private var loadAttempted = false

    @Volatile
    private var cachedPack: RiddleRulesPack? = null

    override fun buildCompactHint(queryText: String): String {
        if (queryText.isBlank()) return ""
        val pack = getOrLoadPack() ?: return ""
        return runCatching { matcher.buildCompactHint(pack, queryText) }.getOrDefault("")
    }

    private fun getOrLoadPack(): RiddleRulesPack? {
        if (loadAttempted) return cachedPack
        synchronized(this) {
            if (loadAttempted) return cachedPack
            cachedPack = runCatching {
                appContext.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { reader ->
                    matcher.parseJson(reader.readText())
                }
            }.getOrNull()
            loadAttempted = true
            return cachedPack
        }
    }

    companion object {
        private const val ASSET_PATH = "riddles/riddles_reference.json"
    }
}
