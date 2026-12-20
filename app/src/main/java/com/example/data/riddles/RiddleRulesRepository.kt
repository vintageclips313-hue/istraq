package com.example.data.riddles

import android.content.Context
import android.util.Log
import com.example.domain.model.MatchRiddleRuleUseCase
import com.example.domain.model.RiddleMatchResult
import com.example.domain.model.RiddleRulesPack
import com.example.domain.model.RiddleRulesProvider
import com.example.domain.model.RiddleTypeProfile
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads `assets/riddles/riddles_reference.json` for index matching and global rules,
 * then lazily loads ONLY the matched type's dedicated file from `assets/riddles/types/<id>.json`
 * so the model receives hyper-focused instructions tailored to the detected riddle type.
 * Logs explicit load/activation/failure diagnostics instead of failing silently.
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

    private val profileCache = ConcurrentHashMap<String, RiddleTypeProfile>()
    private val missingProfileIds = ConcurrentHashMap.newKeySet<String>()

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
                matchedFileName = RiddleMatchResult.STATUS_LOAD_FAILED,
            )
        }
        return runCatching {
            val matched = matcher.matchQuestionType(pack, queryText)
            if (matched != null) {
                val dedicatedProfile = getOrLoadTypeProfile(matched.id)
                if (dedicatedProfile != null) {
                    val fileLabel = "types/${matched.id}.json"
                    onDiagnosticLog?.invoke("Riddles: activated $fileLabel for '${dedicatedProfile.name}'")
                    return@runCatching matcher.buildSpecializedMatchResult(
                        profile = dedicatedProfile,
                        globalRules = pack.globalRules,
                        queryText = queryText,
                        sourceFile = fileLabel,
                    )
                }
            }
            val fallback = matcher.buildMatchResult(pack, queryText)
            onDiagnosticLog?.invoke("Riddles: matched=${fallback.matchedTypeName} file=${fallback.matchedFileName}")
            fallback
        }.getOrElse { err ->
            onDiagnosticLog?.invoke("Riddles: match_error (${err.message.orEmpty()})")
            RiddleMatchResult(
                hint = "",
                matchedTypeName = RiddleMatchResult.STATUS_LOAD_FAILED,
                status = RiddleMatchResult.STATUS_LOAD_FAILED,
                matchedFileName = RiddleMatchResult.STATUS_LOAD_FAILED,
            )
        }
    }

    private fun getOrLoadTypeProfile(typeId: String): RiddleTypeProfile? {
        val cleanId = typeId.trim()
        if (cleanId.isEmpty() || cleanId in missingProfileIds) return null
        profileCache[cleanId]?.let { return it }

        val assetPath = "$TYPES_DIR/$cleanId.json"
        val loaded = runCatching {
            appContext.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { reader ->
                val raw = reader.readText()
                matcher.parseTypeProfileJson(raw) ?: error("invalid_type_profile_json")
            }
        }
        return loaded.onSuccess { profile ->
            profileCache[cleanId] = profile
            Log.i(TAG, "Loaded dedicated riddle profile: $assetPath")
        }.onFailure { err ->
            missingProfileIds.add(cleanId)
            val msg = "Riddles: type_file_failed assets/$assetPath -> ${err::class.java.simpleName}: ${err.message.orEmpty()}"
            Log.w(TAG, msg)
            onDiagnosticLog?.invoke(msg)
        }.getOrNull()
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
        private const val TYPES_DIR = "riddles/types"
    }
}
