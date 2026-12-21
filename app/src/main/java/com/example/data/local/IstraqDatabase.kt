package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import java.util.UUID

@Entity(
    tableName = "learned_examples",
    indices = [
        Index(value = ["topic"]),
        Index(value = ["heard"]),
        Index(value = ["isCorrection", "timestamp"]),
        Index(value = ["isDeleted"]),
        Index(value = ["syncPending"]),
    ]
)
data class LearnedExampleEntity(
    @PrimaryKey val id: String,
    val heard: String,
    val topic: String,
    val answer: String,
    val wrongAnswer: String = "",
    val rejectedAnswersJson: String = "[]",
    val isCorrection: Boolean = false,
    val timestamp: Long = 0L,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false,
    val syncVersion: Long = 1L,
    val syncPending: Boolean = false,
) {
    fun toDomain(): LearnedExample {
        val rejected = decodeStringList(rejectedAnswersJson)
        return LearnedExample(
            id = id,
            heard = heard,
            topic = topic,
            answer = answer,
            wrongAnswer = wrongAnswer,
            rejectedAnswers = rejected,
            isCorrection = isCorrection,
            timestamp = timestamp,
        )
    }

    companion object {
        fun fromDomain(
            example: LearnedExample,
            updatedAt: Long = System.currentTimeMillis(),
            isDeleted: Boolean = false,
            syncVersion: Long = 1L,
            syncPending: Boolean = true,
        ): LearnedExampleEntity {
            return LearnedExampleEntity(
                id = example.id,
                heard = example.heard,
                topic = example.topic,
                answer = example.answer,
                wrongAnswer = example.wrongAnswer,
                rejectedAnswersJson = encodeStringList(example.allRejected),
                isCorrection = example.isCorrection || example.allRejected.isNotEmpty(),
                timestamp = example.timestamp,
                updatedAt = updatedAt,
                isDeleted = isDeleted,
                syncVersion = syncVersion,
                syncPending = syncPending,
            )
        }
    }
}

@Entity(
    tableName = "learned_topics",
    indices = [
        Index(value = ["fromFile"]),
        Index(value = ["hitCount"]),
        Index(value = ["isDeleted"]),
        Index(value = ["syncPending"]),
    ]
)
data class LearnedTopicEntity(
    @PrimaryKey val name: String,
    val patternsJson: String = "[]",
    val hitCount: Int = 0,
    val fromFile: Boolean = false,
    val description: String = "",
    val answerFormat: String = "",
    val letterRule: String = "",
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false,
    val syncVersion: Long = 1L,
    val syncPending: Boolean = false,
) {
    fun toDomain(): LearnedTopic {
        return LearnedTopic(
            name = name,
            patterns = decodeStringList(patternsJson),
            hitCount = hitCount,
            fromFile = fromFile,
            description = description,
            answerFormat = answerFormat,
            letterRule = letterRule,
        )
    }

    companion object {
        fun fromDomain(
            topic: LearnedTopic,
            updatedAt: Long = System.currentTimeMillis(),
            isDeleted: Boolean = false,
            syncVersion: Long = 1L,
            syncPending: Boolean = true,
        ): LearnedTopicEntity {
            return LearnedTopicEntity(
                name = topic.name,
                patternsJson = encodeStringList(topic.patterns),
                hitCount = topic.hitCount,
                fromFile = topic.fromFile,
                description = topic.description,
                answerFormat = topic.answerFormat,
                letterRule = topic.letterRule,
                updatedAt = updatedAt,
                isDeleted = isDeleted,
                syncVersion = syncVersion,
                syncPending = syncPending,
            )
        }
    }
}

@Entity(tableName = "guides")
data class GuidePackEntity(
    @PrimaryKey val id: Int = ACTIVE_GUIDE_ID,
    val fileName: String = "",
    val systemInstruction: String = "",
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false,
    val syncVersion: Long = 1L,
    val syncPending: Boolean = false,
) {
    companion object {
        const val ACTIVE_GUIDE_ID = 1
    }
}

@Entity(
    tableName = "history",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["remoteId"]),
        Index(value = ["isDeleted"]),
        Index(value = ["syncPending"]),
    ]
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val remoteId: String = newRemoteId(),
    val topic: String,
    val answer: String,
    val elapsedMs: Long,
    val heard: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false,
    val syncVersion: Long = 1L,
    val syncPending: Boolean = false,
) {
    fun toDomain(): HistoryItem = HistoryItem(
        topic = topic,
        answer = answer,
        elapsedMs = elapsedMs,
        heard = heard,
    )

    companion object {
        fun newRemoteId(): String = "h_${UUID.randomUUID().toString().replace("-", "").take(24)}"
    }
}

@Dao
interface IstraqDao {
    // Learned Examples (active queries exclude tombstones)
    @Query("SELECT * FROM learned_examples WHERE isDeleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    fun observeLearnedExamples(limit: Int = PreferencesSnapshot.MAX_LEARNED_EXAMPLES): Flow<List<LearnedExampleEntity>>

    @Query("SELECT * FROM learned_examples WHERE isDeleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getLearnedExamples(limit: Int = PreferencesSnapshot.MAX_LEARNED_EXAMPLES): List<LearnedExampleEntity>

    @Query("SELECT * FROM learned_examples WHERE id = :id LIMIT 1")
    suspend fun getExampleById(id: String): LearnedExampleEntity?

    @Query("SELECT * FROM learned_examples WHERE syncPending = 1 ORDER BY updatedAt ASC")
    suspend fun getPendingExamples(): List<LearnedExampleEntity>

    @Query("SELECT * FROM learned_examples")
    suspend fun getAllExamplesIncludingDeleted(): List<LearnedExampleEntity>

    @Query(
        """
        SELECT * FROM learned_examples
        WHERE isDeleted = 0
          AND (:topic = '' OR topic = :topic)
          AND (:keyword = '' OR heard LIKE '%' || :keyword || '%' OR answer LIKE '%' || :keyword || '%')
        ORDER BY isCorrection DESC, timestamp DESC
        LIMIT :limit
        """
    )
    suspend fun findSimilarExamples(topic: String, keyword: String, limit: Int = 8): List<LearnedExampleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExample(entity: LearnedExampleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExamples(entities: List<LearnedExampleEntity>)

    @Query("UPDATE learned_examples SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE id = :id AND isDeleted = 0")
    suspend fun softDeleteExampleById(id: String, nowMs: Long)

    @Query("UPDATE learned_examples SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE isDeleted = 0")
    suspend fun softDeleteAllExamples(nowMs: Long)

    @Query("UPDATE learned_examples SET syncPending = 0 WHERE id = :id AND syncVersion = :version")
    suspend fun markExampleSynced(id: String, version: Long)

    @Query("UPDATE learned_examples SET syncVersion = :newVersion, syncPending = 0 WHERE id = :id AND syncVersion = :expectedVersion")
    suspend fun markExampleSyncedWithVersion(id: String, expectedVersion: Long, newVersion: Long)

    @Query("DELETE FROM learned_examples WHERE id = :id")
    suspend fun deleteExampleById(id: String)

    @Query("UPDATE learned_examples SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE heard = :heard COLLATE NOCASE AND topic = :topic AND id != :keepId AND isDeleted = 0")
    suspend fun softDeleteDuplicateExamples(heard: String, topic: String, keepId: String, nowMs: Long)

    @Query("DELETE FROM learned_examples")
    suspend fun clearExamples()

    // Learned Topics & Active Guide
    @Query("SELECT * FROM learned_topics WHERE isDeleted = 0 ORDER BY fromFile DESC, hitCount DESC")
    fun observeLearnedTopics(): Flow<List<LearnedTopicEntity>>

    @Query("SELECT * FROM learned_topics WHERE isDeleted = 0 ORDER BY fromFile DESC, hitCount DESC")
    suspend fun getLearnedTopics(): List<LearnedTopicEntity>

    @Query("SELECT * FROM learned_topics WHERE name = :name LIMIT 1")
    suspend fun getTopicByName(name: String): LearnedTopicEntity?

    @Query("SELECT * FROM learned_topics WHERE syncPending = 1 ORDER BY updatedAt ASC")
    suspend fun getPendingTopics(): List<LearnedTopicEntity>

    @Query("SELECT * FROM learned_topics")
    suspend fun getAllTopicsIncludingDeleted(): List<LearnedTopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopic(entity: LearnedTopicEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopics(entities: List<LearnedTopicEntity>)

    @Query("UPDATE learned_topics SET syncPending = 0 WHERE name = :name AND syncVersion = :version")
    suspend fun markTopicSynced(name: String, version: Long)

    @Query("UPDATE learned_topics SET syncVersion = :newVersion, syncPending = 0 WHERE name = :name AND syncVersion = :expectedVersion")
    suspend fun markTopicSyncedWithVersion(name: String, expectedVersion: Long, newVersion: Long)

    @Query("UPDATE learned_topics SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE fromFile = 1 AND isDeleted = 0")
    suspend fun softClearFileTopics(nowMs: Long)

    @Query("UPDATE learned_topics SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE isDeleted = 0")
    suspend fun softClearAllTopics(nowMs: Long)

    @Query("DELETE FROM learned_topics WHERE fromFile = 1")
    suspend fun clearFileTopics()

    @Query("DELETE FROM learned_topics")
    suspend fun clearAllTopics()

    @Query("SELECT * FROM guides WHERE id = 1 AND isDeleted = 0 LIMIT 1")
    fun observeActiveGuide(): Flow<GuidePackEntity?>

    @Query("SELECT * FROM guides WHERE id = 1 LIMIT 1")
    suspend fun getActiveGuideIncludingDeleted(): GuidePackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGuide(entity: GuidePackEntity)

    @Query("UPDATE guides SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE id = 1 AND isDeleted = 0")
    suspend fun softDeleteActiveGuide(nowMs: Long)

    @Query("UPDATE guides SET syncPending = 0 WHERE id = 1 AND syncVersion = :version")
    suspend fun markGuideSynced(version: Long)

    @Query("UPDATE guides SET syncVersion = :newVersion, syncPending = 0 WHERE id = 1 AND syncVersion = :expectedVersion")
    suspend fun markGuideSyncedWithVersion(expectedVersion: Long, newVersion: Long)

    @Query("DELETE FROM guides")
    suspend fun clearGuides()

    @Transaction
    suspend fun replaceGuidePack(
        topics: List<LearnedTopicEntity>,
        guide: GuidePackEntity,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        softClearFileTopics(nowMs)
        if (topics.isNotEmpty()) upsertTopics(topics)
        upsertGuide(guide)
    }

    @Transaction
    suspend fun clearGuideAndTopics(nowMs: Long = System.currentTimeMillis()) {
        softClearAllTopics(nowMs)
        softDeleteActiveGuide(nowMs)
    }

    // History
    @Query("SELECT * FROM history WHERE isDeleted = 0 ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeHistory(limit: Int = PreferencesSnapshot.MAX_HISTORY): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getHistoryByRemoteId(remoteId: String): HistoryEntity?

    @Query("SELECT * FROM history WHERE syncPending = 1 ORDER BY updatedAt ASC")
    suspend fun getPendingHistory(): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE isDeleted = 0")
    suspend fun getActiveHistory(): List<HistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entity: HistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistoryList(entities: List<HistoryEntity>)

    @Query("UPDATE history SET syncPending = 0 WHERE remoteId = :remoteId AND syncVersion = :version")
    suspend fun markHistorySynced(remoteId: String, version: Long)

    @Query("UPDATE history SET syncVersion = :newVersion, syncPending = 0 WHERE remoteId = :remoteId AND syncVersion = :expectedVersion")
    suspend fun markHistorySyncedWithVersion(remoteId: String, expectedVersion: Long, newVersion: Long)

    @Query("UPDATE history SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE isDeleted = 0 AND id NOT IN (SELECT id FROM history WHERE isDeleted = 0 ORDER BY timestamp DESC, id DESC LIMIT :keep)")
    suspend fun softTrimHistory(keep: Int = PreferencesSnapshot.MAX_HISTORY, nowMs: Long = System.currentTimeMillis())

    @Query("UPDATE history SET isDeleted = 1, updatedAt = :nowMs, syncVersion = syncVersion + 1, syncPending = 1 WHERE isDeleted = 0")
    suspend fun softClearHistory(nowMs: Long)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("SELECT (SELECT COUNT(*) FROM history WHERE syncPending = 1) + (SELECT COUNT(*) FROM learned_examples WHERE syncPending = 1) + (SELECT COUNT(*) FROM learned_topics WHERE syncPending = 1) + (SELECT COUNT(*) FROM guides WHERE syncPending = 1)")
    suspend fun countPendingSyncOperations(): Int

    @Query("UPDATE history SET syncPending = 1 WHERE isDeleted = 0")
    suspend fun markAllActiveHistoryPending()

    @Query("UPDATE learned_examples SET syncPending = 1 WHERE isDeleted = 0")
    suspend fun markAllActiveExamplesPending()

    @Query("UPDATE learned_topics SET syncPending = 1 WHERE isDeleted = 0")
    suspend fun markAllActiveTopicsPending()

    @Query("UPDATE guides SET syncPending = 1 WHERE isDeleted = 0")
    suspend fun markActiveGuidePending()

    @Transaction
    suspend fun clearAllUserData() {
        clearExamples()
        clearAllTopics()
        clearGuides()
        clearHistory()
    }
}

@Database(
    entities = [
        LearnedExampleEntity::class,
        LearnedTopicEntity::class,
        GuidePackEntity::class,
        HistoryEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class IstraqDatabase : RoomDatabase() {
    abstract fun istraqDao(): IstraqDao

    companion object {
        const val DB_NAME = "istraq_memory.db"

        /**
         * Non-destructive migration preserving 100% of user data while adding sync metadata,
         * soft-delete tombstones, and stable remote IDs for history rows.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. learned_examples
                db.execSQL("ALTER TABLE `learned_examples` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `learned_examples` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `learned_examples` ADD COLUMN `syncVersion` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `learned_examples` ADD COLUMN `syncPending` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `learned_examples` SET `updatedAt` = `timestamp`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_learned_examples_isDeleted` ON `learned_examples` (`isDeleted`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_learned_examples_syncPending` ON `learned_examples` (`syncPending`)")

                // 2. learned_topics
                db.execSQL("ALTER TABLE `learned_topics` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `learned_topics` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `learned_topics` ADD COLUMN `syncVersion` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `learned_topics` ADD COLUMN `syncPending` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_learned_topics_isDeleted` ON `learned_topics` (`isDeleted`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_learned_topics_syncPending` ON `learned_topics` (`syncPending`)")

                // 3. guides
                db.execSQL("ALTER TABLE `guides` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `guides` ADD COLUMN `syncVersion` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `guides` ADD COLUMN `syncPending` INTEGER NOT NULL DEFAULT 0")

                // 4. history
                db.execSQL("ALTER TABLE `history` ADD COLUMN `remoteId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `history` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `history` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `history` ADD COLUMN `syncVersion` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `history` ADD COLUMN `syncPending` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `history` SET `updatedAt` = `timestamp`")
                db.execSQL("UPDATE `history` SET `remoteId` = 'h_' || `timestamp` || '_' || `id` WHERE `remoteId` = ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_remoteId` ON `history` (`remoteId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_isDeleted` ON `history` (`isDeleted`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_syncPending` ON `history` (`syncPending`)")
            }
        }

        @Volatile
        private var INSTANCE: IstraqDatabase? = null

        fun getInstance(context: Context): IstraqDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    IstraqDatabase::class.java,
                    DB_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    // Destructive fallback intentionally removed to protect user data.
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

private fun encodeStringList(items: List<String>): String {
    val arr = JSONArray()
    items.forEach { if (it.isNotBlank()) arr.put(it.trim()) }
    return arr.toString()
}

private fun decodeStringList(rawJson: String): List<String> {
    if (rawJson.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(rawJson)
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty() && item !in this) add(item)
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
