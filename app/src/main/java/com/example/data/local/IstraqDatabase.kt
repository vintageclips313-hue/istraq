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
import com.example.domain.model.HistoryItem
import com.example.domain.model.LearnedExample
import com.example.domain.model.LearnedTopic
import com.example.domain.model.PreferencesSnapshot
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

@Entity(
    tableName = "learned_examples",
    indices = [
        Index(value = ["topic"]),
        Index(value = ["heard"]),
        Index(value = ["isCorrection", "timestamp"]),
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
        fun fromDomain(example: LearnedExample): LearnedExampleEntity {
            return LearnedExampleEntity(
                id = example.id,
                heard = example.heard,
                topic = example.topic,
                answer = example.answer,
                wrongAnswer = example.wrongAnswer,
                rejectedAnswersJson = encodeStringList(example.allRejected),
                isCorrection = example.isCorrection || example.allRejected.isNotEmpty(),
                timestamp = example.timestamp,
            )
        }
    }
}

@Entity(
    tableName = "learned_topics",
    indices = [
        Index(value = ["fromFile"]),
        Index(value = ["hitCount"]),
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
        fun fromDomain(topic: LearnedTopic): LearnedTopicEntity {
            return LearnedTopicEntity(
                name = topic.name,
                patternsJson = encodeStringList(topic.patterns),
                hitCount = topic.hitCount,
                fromFile = topic.fromFile,
                description = topic.description,
                answerFormat = topic.answerFormat,
                letterRule = topic.letterRule,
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
) {
    companion object {
        const val ACTIVE_GUIDE_ID = 1
    }
}

@Entity(
    tableName = "history",
    indices = [Index(value = ["timestamp"])]
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val topic: String,
    val answer: String,
    val elapsedMs: Long,
    val heard: String = "",
    val timestamp: Long = System.currentTimeMillis(),
) {
    fun toDomain(): HistoryItem = HistoryItem(
        topic = topic,
        answer = answer,
        elapsedMs = elapsedMs,
        heard = heard,
    )
}

@Dao
interface IstraqDao {
    // Learned Examples
    @Query("SELECT * FROM learned_examples ORDER BY timestamp DESC LIMIT :limit")
    fun observeLearnedExamples(limit: Int = PreferencesSnapshot.MAX_LEARNED_EXAMPLES): Flow<List<LearnedExampleEntity>>

    @Query("SELECT * FROM learned_examples ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getLearnedExamples(limit: Int = PreferencesSnapshot.MAX_LEARNED_EXAMPLES): List<LearnedExampleEntity>

    @Query(
        """
        SELECT * FROM learned_examples
        WHERE (:topic = '' OR topic = :topic)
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

    @Query("DELETE FROM learned_examples WHERE id = :id")
    suspend fun deleteExampleById(id: String)

    @Query("DELETE FROM learned_examples WHERE heard = :heard COLLATE NOCASE AND topic = :topic AND id != :keepId")
    suspend fun deleteDuplicateExamples(heard: String, topic: String, keepId: String)

    @Query("DELETE FROM learned_examples")
    suspend fun clearExamples()

    // Learned Topics & Active Guide
    @Query("SELECT * FROM learned_topics ORDER BY fromFile DESC, hitCount DESC")
    fun observeLearnedTopics(): Flow<List<LearnedTopicEntity>>

    @Query("SELECT * FROM learned_topics ORDER BY fromFile DESC, hitCount DESC")
    suspend fun getLearnedTopics(): List<LearnedTopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopic(entity: LearnedTopicEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopics(entities: List<LearnedTopicEntity>)

    @Query("DELETE FROM learned_topics WHERE fromFile = 1")
    suspend fun clearFileTopics()

    @Query("DELETE FROM learned_topics")
    suspend fun clearAllTopics()

    @Query("SELECT * FROM guides WHERE id = 1 LIMIT 1")
    fun observeActiveGuide(): Flow<GuidePackEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGuide(entity: GuidePackEntity)

    @Query("DELETE FROM guides")
    suspend fun clearGuides()

    @Transaction
    suspend fun replaceGuidePack(
        topics: List<LearnedTopicEntity>,
        guide: GuidePackEntity,
    ) {
        clearFileTopics()
        if (topics.isNotEmpty()) upsertTopics(topics)
        upsertGuide(guide)
    }

    @Transaction
    suspend fun clearGuideAndTopics() {
        clearAllTopics()
        clearGuides()
    }

    // History
    @Query("SELECT * FROM history ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeHistory(limit: Int = PreferencesSnapshot.MAX_HISTORY): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entity: HistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistoryList(entities: List<HistoryEntity>)

    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY timestamp DESC, id DESC LIMIT :keep)")
    suspend fun trimHistory(keep: Int = PreferencesSnapshot.MAX_HISTORY)

    @Query("DELETE FROM history")
    suspend fun clearHistory()
}

@Database(
    entities = [
        LearnedExampleEntity::class,
        LearnedTopicEntity::class,
        GuidePackEntity::class,
        HistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class IstraqDatabase : RoomDatabase() {
    abstract fun istraqDao(): IstraqDao

    companion object {
        @Volatile
        private var INSTANCE: IstraqDatabase? = null

        fun getInstance(context: Context): IstraqDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    IstraqDatabase::class.java,
                    "istraq_memory.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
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
