package com.example.data.lexicon

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import com.example.domain.model.ArabicRareLexiconIndex
import com.example.domain.model.LetterConstraintKind
import com.example.domain.model.LexiconQueryHint
import com.example.domain.model.LexiconStatus
import com.example.domain.repository.ArabicLexiconRepository
import com.example.domain.security.InputValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class ArabicLexiconRepositoryImpl(
    private val context: Context,
    private val lexiconFile: File = File(context.applicationContext.filesDir, "lexicons/arabic_lexicon.db"),
) : ArabicLexiconRepository {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _status = MutableStateFlow(LexiconStatus())
    override val status: StateFlow<LexiconStatus> = _status.asStateFlow()

    @Volatile
    private var cachedDb: SQLiteDatabase? = null

    @Volatile
    private var hasDefinitionsFts: Boolean = false

    @Volatile
    private var hasCollocations: Boolean = false

    @Volatile
    private var hasRareAnswersIndex: Boolean = false

    @Volatile
    private var wordColumns: Set<String> = emptySet()

    init {
        loadBundledSeedFromAssets()
        inspectInstalledDatabase()
    }

    private fun loadBundledSeedFromAssets() {
        runCatching {
            val assetFiles = context.applicationContext.assets.list(LEXICON_ASSETS_DIR).orEmpty()
            val targetName = assetFiles.firstOrNull { it.endsWith(".json", ignoreCase = true) } ?: return
            val seedJson = context.applicationContext.assets
                .open("$LEXICON_ASSETS_DIR/$targetName")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            ArabicRareLexiconIndex.loadSeedFromJson(seedJson)
        }.onFailure { err ->
            Log.w(TAG, "Failed loading bundled lexicon seed from assets", err)
        }
    }

    suspend fun importFromUri(uri: Uri, fileName: String): Result<LexiconStatus> = withContext(Dispatchers.IO) {
        val parentDir = lexiconFile.parentFile ?: context.applicationContext.filesDir
        if (!parentDir.exists()) parentDir.mkdirs()
        val tempFile = File(parentDir, "arabic_lexicon_import_tmp.db")
        if (!InputValidation.ensureInsideDirectory(parentDir, tempFile) ||
            !InputValidation.ensureInsideDirectory(parentDir, lexiconFile)
        ) {
            return@withContext Result.failure(SecurityException("مسار ملف المعجم غير صالح"))
        }

        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    InputValidation.copyStreamBounded(input, output, InputValidation.MAX_LEXICON_DB_BYTES)
                }
            } ?: return@withContext Result.failure(IllegalStateException("تعذر فتح ملف المعجم المختار"))

            if (!hasValidSqliteHeader(tempFile)) {
                tempFile.delete()
                return@withContext Result.failure(IllegalArgumentException("الملف المختار ليس قاعدة بيانات SQLite (.db) صالحة"))
            }

            val inspection = inspectDatabaseFile(tempFile)
                ?: run {
                    tempFile.delete()
                    return@withContext Result.failure(IllegalArgumentException("جدول الكلمات (words) مفقود أو غير صالح في قاعدة البيانات"))
                }

            closeDb()
            if (lexiconFile.exists()) lexiconFile.delete()
            if (!tempFile.renameTo(lexiconFile)) {
                tempFile.copyTo(lexiconFile, overwrite = true)
                tempFile.delete()
            }

            val cleanName = InputValidation.sanitizeDisplayFileName(fileName, "arabic_lexicon.db")
            prefs.edit()
                .putString(KEY_LEXICON_FILE_NAME, cleanName)
                .putInt(KEY_LEXICON_WORD_COUNT, inspection.wordCount)
                .apply()

            hasDefinitionsFts = inspection.hasDefinitionsFts
            hasCollocations = inspection.hasCollocations
            hasRareAnswersIndex = inspection.hasRareAnswersIndex
            wordColumns = inspection.wordColumns
            val nextStatus = LexiconStatus(
                isLoaded = true,
                wordCount = inspection.wordCount,
                fileName = cleanName,
                isSeedLoaded = true,
                bundledEntryCount = ArabicRareLexiconIndex.entryCount,
            )
            _status.value = nextStatus
            Result.success(nextStatus)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed importing Arabic lexicon", t)
            runCatching { tempFile.delete() }
            Result.failure(t)
        }
    }

    override fun queryForHint(
        spokenOrTopicText: String,
        constraintKind: LetterConstraintKind?,
        seedWords: List<String>,
    ): LexiconQueryHint {
        val bundledHint = runCatching {
            ArabicRareLexiconIndex.lookup(spokenOrTopicText, constraintKind, seedWords)
        }.getOrDefault(LexiconQueryHint())

        if (!_status.value.isLoaded || !lexiconFile.exists()) {
            return bundledHint
        }
        val startNs = System.nanoTime()
        return runCatching {
            val db = getReadableDatabase() ?: return bundledHint
            val normalizedTokens = extractArabicTokens("$spokenOrTopicText ${seedWords.joinToString(" ")}")
            val seedTokens = (seedWords.map { normalizeArabic(it) } + normalizedTokens)
                .filter { it.length >= 2 }
                .distinct()

            val candidates = linkedSetOf<String>()
            val definitions = linkedSetOf<String>()
            val collocations = linkedSetOf<String>()

            if (seedTokens.isNotEmpty() && constraintKind != null) {
                when (constraintKind) {
                    LetterConstraintKind.ANAGRAM_2, LetterConstraintKind.ANAGRAM_3 -> {
                        if ("sorted_letters" in wordColumns) {
                            seedTokens.take(3).forEach { token ->
                                val sig = token.toCharArray().sorted().joinToString("")
                                queryAnagramCandidates(db, sig, token, candidates)
                            }
                        }
                    }

                    LetterConstraintKind.DELETE_ONE_LETTER -> {
                        if ("normalized" in wordColumns && "length" in wordColumns) {
                            seedTokens.take(3).forEach { token ->
                                queryOneLetterDeletionCandidates(db, token, candidates)
                            }
                        }
                    }

                    LetterConstraintKind.SUBSTITUTE_ONE_LETTER -> {
                        if ("normalized" in wordColumns && "length" in wordColumns) {
                            seedTokens.take(3).forEach { token ->
                                queryOneLetterSubstitutionCandidates(db, token, candidates)
                            }
                        }
                    }

                    LetterConstraintKind.INTERLEAVE -> Unit
                }
            }

            if (hasDefinitionsFts && normalizedTokens.isNotEmpty()) {
                queryDefinitionsFts(db, normalizedTokens, definitions, candidates)
            }

            if (hasCollocations && normalizedTokens.isNotEmpty()) {
                queryCollocations(db, normalizedTokens, collocations)
            }

            if (hasRareAnswersIndex && normalizedTokens.isNotEmpty()) {
                queryRareAnswersIndex(db, normalizedTokens, candidates, definitions)
            }

            candidates.addAll(bundledHint.candidates)
            definitions.addAll(bundledHint.matchedDefinitions)

            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            LexiconQueryHint(
                candidates = candidates.take(8),
                matchedDefinitions = definitions.take(6),
                matchedCollocations = collocations.take(4),
                lookupElapsedMs = elapsedMs + bundledHint.lookupElapsedMs,
            )
        }.getOrDefault(bundledHint)
    }

    override fun deleteLexicon() {
        closeDb()
        runCatching {
            if (lexiconFile.exists()) lexiconFile.delete()
        }
        hasDefinitionsFts = false
        hasCollocations = false
        hasRareAnswersIndex = false
        wordColumns = emptySet()
        prefs.edit()
            .remove(KEY_LEXICON_FILE_NAME)
            .remove(KEY_LEXICON_WORD_COUNT)
            .apply()
        _status.value = LexiconStatus()
    }

    private fun inspectInstalledDatabase() {
        val bundledCount = ArabicRareLexiconIndex.entryCount
        if (!lexiconFile.exists() || !hasValidSqliteHeader(lexiconFile)) {
            _status.value = LexiconStatus(
                isLoaded = false,
                wordCount = 0,
                fileName = "",
                isSeedLoaded = true,
                bundledEntryCount = bundledCount,
            )
            return
        }
        val info = runCatching { inspectDatabaseFile(lexiconFile) }.getOrNull()
        if (info == null) {
            _status.value = LexiconStatus(
                isLoaded = false,
                wordCount = 0,
                fileName = "",
                isSeedLoaded = true,
                bundledEntryCount = bundledCount,
            )
            return
        }
        hasDefinitionsFts = info.hasDefinitionsFts
        hasCollocations = info.hasCollocations
        hasRareAnswersIndex = info.hasRareAnswersIndex
        wordColumns = info.wordColumns
        val savedName = prefs.getString(KEY_LEXICON_FILE_NAME, "arabic_lexicon.db")?.trim()
            ?.ifEmpty { "arabic_lexicon.db" } ?: "arabic_lexicon.db"
        _status.value = LexiconStatus(
            isLoaded = true,
            wordCount = info.wordCount,
            fileName = savedName,
            isSeedLoaded = true,
            bundledEntryCount = bundledCount,
        )
    }

    private data class DbInspection(
        val wordCount: Int,
        val wordColumns: Set<String>,
        val hasDefinitionsFts: Boolean,
        val hasCollocations: Boolean,
        val hasRareAnswersIndex: Boolean,
    )

    private fun inspectDatabaseFile(file: File): DbInspection? {
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
            val tables = hashSetOf<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('table','view')", null).use { cursor ->
                while (cursor.moveToNext()) {
                    tables.add(cursor.getString(0).lowercase())
                }
            }
            if ("words" !in tables) return null

            val cols = hashSetOf<String>()
            db.rawQuery("PRAGMA table_info(words)", null).use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) cols.add(cursor.getString(nameIdx).lowercase())
                }
            }
            if ("word" !in cols) return null

            var count = 0
            db.rawQuery("SELECT COUNT(*) FROM words", null).use { cursor ->
                if (cursor.moveToFirst()) count = cursor.getInt(0)
            }
            DbInspection(
                wordCount = count,
                wordColumns = cols,
                hasDefinitionsFts = "definitions_fts" in tables,
                hasCollocations = "collocations" in tables,
                hasRareAnswersIndex = "rare_answers_index" in tables,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Invalid lexicon database schema", t)
            null
        } finally {
            runCatching { db?.close() }
        }
    }

    @Synchronized
    private fun getReadableDatabase(): SQLiteDatabase? {
        val current = cachedDb
        if (current != null && current.isOpen) return current
        if (!lexiconFile.exists()) return null
        return runCatching {
            SQLiteDatabase.openDatabase(lexiconFile.path, null, SQLiteDatabase.OPEN_READONLY)
                .also { cachedDb = it }
        }.getOrNull()
    }

    @Synchronized
    private fun closeDb() {
        runCatching { cachedDb?.close() }
        cachedDb = null
    }

    private fun queryAnagramCandidates(
        db: SQLiteDatabase,
        signature: String,
        sourceNormalized: String,
        out: MutableSet<String>,
    ) {
        if (signature.length < 2) return
        val hasNorm = "normalized" in wordColumns
        val sql = if (hasNorm) {
            "SELECT DISTINCT word, normalized FROM words WHERE sorted_letters = ? LIMIT 14"
        } else {
            "SELECT DISTINCT word FROM words WHERE sorted_letters = ? LIMIT 14"
        }
        db.rawQuery(sql, arrayOf(signature)).use { cursor ->
            while (cursor.moveToNext()) {
                val word = cursor.getString(0)?.trim().orEmpty()
                val norm = if (hasNorm) cursor.getString(1)?.trim().orEmpty() else normalizeArabic(word)
                if (word.isNotEmpty() && norm != sourceNormalized) {
                    out.add(word)
                }
            }
        }
    }

    private fun queryOneLetterDeletionCandidates(
        db: SQLiteDatabase,
        token: String,
        out: MutableSet<String>,
    ) {
        val len = token.length
        if (len < 2) return
        val prefix = "${token.first()}%"
        val suffix = "%${token.last()}"
        val sql = """
            SELECT DISTINCT word, normalized FROM words
            WHERE (length = ? OR length = ?)
              AND (normalized LIKE ? OR normalized LIKE ?)
            LIMIT 40
        """.trimIndent()
        db.rawQuery(sql, arrayOf((len - 1).toString(), (len + 1).toString(), prefix, suffix)).use { cursor ->
            while (cursor.moveToNext()) {
                val word = cursor.getString(0)?.trim().orEmpty()
                val norm = cursor.getString(1)?.trim().orEmpty()
                if (word.isNotEmpty() && norm.isNotEmpty() && isOneLetterDeletionPair(token, norm)) {
                    out.add(word)
                }
            }
        }
    }

    private fun queryOneLetterSubstitutionCandidates(
        db: SQLiteDatabase,
        token: String,
        out: MutableSet<String>,
    ) {
        val len = token.length
        if (len < 2) return
        val prefix = "${token.first()}%"
        val suffix = "%${token.last()}"
        val sql = """
            SELECT DISTINCT word, normalized FROM words
            WHERE length = ?
              AND (normalized LIKE ? OR normalized LIKE ?)
            LIMIT 40
        """.trimIndent()
        db.rawQuery(sql, arrayOf(len.toString(), prefix, suffix)).use { cursor ->
            while (cursor.moveToNext()) {
                val word = cursor.getString(0)?.trim().orEmpty()
                val norm = cursor.getString(1)?.trim().orEmpty()
                if (word.isNotEmpty() && norm.length == len && norm != token) {
                    val diffs = token.indices.count { token[it] != norm[it] }
                    if (diffs == 1) out.add(word)
                }
            }
        }
    }

    private fun queryDefinitionsFts(
        db: SQLiteDatabase,
        tokens: List<String>,
        outDefs: MutableSet<String>,
        outCandidates: MutableSet<String>,
    ) {
        val ftsTokens = tokens
            .map { it.replace(Regex("[^\\u0621-\\u064Aa-zA-Z0-9]"), "") }
            .filter { it.length >= 3 }
            .sortedByDescending { it.length }
            .take(3)
        if (ftsTokens.isEmpty()) return

        val ftsColumns = hashSetOf<String>()
        db.rawQuery("PRAGMA table_info(definitions_fts)", null).use { cursor ->
            val idx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (idx >= 0) ftsColumns.add(cursor.getString(idx).lowercase())
            }
        }
        val wordCol = when {
            "word" in ftsColumns -> "word"
            "term" in ftsColumns -> "term"
            else -> return
        }
        val defCol = when {
            "definition" in ftsColumns -> "definition"
            "meaning" in ftsColumns -> "meaning"
            "text" in ftsColumns -> "text"
            else -> return
        }

        val matchExpr = ftsTokens.joinToString(" OR ") { "$it*" }
        val sql = "SELECT $wordCol, $defCol FROM definitions_fts WHERE definitions_fts MATCH ? LIMIT 6"
        db.rawQuery(sql, arrayOf(matchExpr)).use { cursor ->
            while (cursor.moveToNext()) {
                val w = cursor.getString(0)?.trim().orEmpty()
                val def = cursor.getString(1)?.trim()?.take(110).orEmpty()
                if (w.isNotEmpty()) {
                    outCandidates.add(w)
                    if (def.isNotEmpty()) outDefs.add("$w: $def") else outDefs.add(w)
                }
            }
        }
    }

    private fun queryCollocations(
        db: SQLiteDatabase,
        tokens: List<String>,
        outCollocations: MutableSet<String>,
    ) {
        val selected = tokens.take(3)
        if (selected.isEmpty()) return
        val placeholders = selected.joinToString(",") { "?" }
        val sql = """
            SELECT first_word, second_word, meaning FROM collocations
            WHERE first_word IN ($placeholders) OR second_word IN ($placeholders)
            LIMIT 6
        """.trimIndent()
        val args = (selected + selected).toTypedArray()
        db.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                val first = cursor.getString(0)?.trim().orEmpty()
                val second = cursor.getString(1)?.trim().orEmpty()
                val meaning = cursor.getString(2)?.trim()?.take(80).orEmpty()
                if (first.isNotEmpty() && second.isNotEmpty()) {
                    val label = if (meaning.isNotEmpty()) "$first $second ($meaning)" else "$first $second"
                    outCollocations.add(label)
                }
            }
        }
    }

    private fun queryRareAnswersIndex(
        db: SQLiteDatabase,
        tokens: List<String>,
        outCandidates: MutableSet<String>,
        outDefinitions: MutableSet<String>,
    ) {
        val selected = tokens.filter { it.length >= 2 }.take(3)
        if (selected.isEmpty()) return
        val placeholders = selected.joinToString(",") { "?" }
        val sql = """
            SELECT term, root, tag FROM rare_answers_index
            WHERE term_norm IN ($placeholders) OR root IN ($placeholders)
            LIMIT 8
        """.trimIndent()
        val args = (selected + selected).toTypedArray()
        runCatching {
            db.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) {
                    val term = cursor.getString(0)?.trim().orEmpty()
                    val root = cursor.getString(1)?.trim().orEmpty()
                    val tag = cursor.getString(2)?.trim().orEmpty()
                    if (term.isNotEmpty()) {
                        outCandidates.add(term)
                        val desc = listOfNotNull(
                            tag.takeIf { it.isNotEmpty() },
                            root.takeIf { it.isNotEmpty() }?.let { "جذر: $it" },
                        ).joinToString(" • ")
                        if (desc.isNotEmpty()) outDefinitions.add("$term [$desc]")
                    }
                }
            }
        }
    }

    private fun hasValidSqliteHeader(file: File): Boolean {
        if (file.length() < 16L) return false
        return runCatching {
            val buf = ByteArray(16)
            file.inputStream().use { it.read(buf) }
            String(buf, Charsets.US_ASCII) == "SQLite format 3\u0000"
        }.getOrDefault(false)
    }

    private fun isOneLetterDeletionPair(a: String, b: String): Boolean {
        val (longer, shorter) = if (a.length >= b.length) a to b else b to a
        if (longer.length != shorter.length + 1) return false
        val remaining = longer.toMutableList()
        for (ch in shorter) {
            if (!remaining.remove(ch)) return false
        }
        return true
    }

    private fun extractArabicTokens(text: String): List<String> {
        return text.split(Regex("[\\s/،,.:;!?؟()\\[\\]\"]+"))
            .map { normalizeArabic(it) }
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .distinct()
    }

    private fun normalizeArabic(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED', '\u0640' -> Unit
                else -> if (ch in '\u0621'..'\u064A') sb.append(ch)
            }
        }
        return sb.toString()
    }

    companion object {
        private const val TAG = "ArabicLexiconRepo"
        private const val LEXICON_ASSETS_DIR = "lexicon"
        private const val PREFS_NAME = "istraq_lexicon_prefs"
        private const val KEY_LEXICON_FILE_NAME = "lexicon_file_name"
        private const val KEY_LEXICON_WORD_COUNT = "lexicon_word_count"
        private val STOP_WORDS = setOf(
            "ما", "هو", "هي", "في", "من", "الي", "علي", "عن", "مع", "او", "و",
            "معني", "ضد", "مضاد", "مرادف", "جمع", "مفرد", "كلمه", "حروف",
            "بحر", "حرب", "حبر", "حب", "مرايا", "مبهم", "تغيير", "تنقيص", "تشابك", "متلازمه",
        )
    }
}
