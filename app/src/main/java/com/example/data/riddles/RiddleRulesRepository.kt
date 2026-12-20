package com.example.data.riddles

import android.content.Context
import android.util.Log
import com.example.domain.model.MatchRiddleRuleUseCase
import com.example.domain.model.RiddleMatchResult
import com.example.domain.model.RiddleRulesPack
import com.example.domain.model.RiddleRulesProvider

/**
 * Loads `assets/riddles/riddles_reference.json` lazily when «وضع الألغاز» is enabled.
 * Logs explicit load success/failure diagnostics instead of failing silently.
 */
class RiddleRulesRepository(
    context: Context,
    private val matcher: MatchRiddleRuleUseCase = MatchRiddleRuleUseCase(),
    private val onDiagnosticLog: ((String) -> Unit)? = null,
) : RiddleRulesProvider {
    private val appContext = context.applicationContext

    @Volatile
    private var loadAttempted = false

    @Volatile
    private var cachedPack: RiddleRulesPack? = null

    @Volatile
    private var lastLoadError: String = ""

    override fun buildCompactHint(queryText: String): String {
        return matchWithDiagnostics(queryText).hint
    }

    override fun matchWithDiagnostics(queryText: String): RiddleMatchResult {
        val pack = getOrLoadPack()
        if (pack == null) {
            onDiagnosticLog?.invoke("Riddles: load_failed (${lastLoadError.ifBlank { "missing_or_invalid_json" }})")
            return RiddleMatchResult(
                hint = "",
                matchedTypeName = RiddleMatchResult.STATUS_LOAD_FAILED,
                status = RiddleMatchResult.STATUS_LOAD_FAILED,
            )
        }
        val result = runCatching { matcher.buildMatchResult(pack, queryText) }
            .getOrElse { err ->
                onDiagnosticLog?.invoke("Riddles: match_error (${err.message.orEmpty()})")
                RiddleMatchResult(
                    hint = "",
                    matchedTypeName = RiddleMatchResult.STATUS_LOAD_FAILED,
                    status = RiddleMatchResult.STATUS_LOAD_FAILED,
                )
            }
        return result
    }

    private fun getOrLoadPack(): RiddleRulesPack? {
        if (loadAttempted) return cachedPack
        synchronized(this) {
            if (loadAttempted) return cachedPack
            val outcome = runCatching {
                appContext.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { reader ->
                    val raw = reader.readText()
                    matcher.parseJson(raw) ?: error("parsed_null_or_empty_types")
                }
            }
            outcome.onSuccess { pack ->
                cachedPack = pack
                lastLoadError = ""
                val msg = "Riddles: loaded ${pack.questionTypes.size} types from assets/$ASSET_PATH"
                Log.i(TAG, msg)
                onDiagnosticLog?.invoke(msg)
            }.onFailure { err ->
                cachedPack = null
                lastLoadError = "${err::class.java.simpleName}: ${err.message.orEmpty()}"
                val msg = "Riddles: load_failed from assets/$ASSET_PATH -> $lastLoadError"
                Log.e(TAG, msg, err)
                onDiagnosticLog?.invoke(msg)
            }
            loadAttempted = true
            return cachedPack
        }
    }

    companion object {
        private const val TAG = "RiddleRulesRepo"
        private const val ASSET_PATH = "riddles/riddles_reference.json"
    }
}
