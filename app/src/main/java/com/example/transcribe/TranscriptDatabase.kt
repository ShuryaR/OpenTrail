package com.example.transcribe

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

enum class TranscriptStatus {
    /** The recording still has to be transcribed. */
    WAITING,

    /** Transcribed; waiting for its call to reach the CRM, or for the network. */
    READY,

    /** Given up on. */
    FAILED
}

/**
 * One call on its way from recording to CRM note. The row is deleted once the note is in the CRM.
 * It carries its own copy of the call's details because the call log cache is rebuilt on every refresh.
 */
@Entity(tableName = "call_transcripts")
data class CallTranscriptEntity(
    @PrimaryKey val callLogId: Long,
    val phoneNumber: String,
    val direction: String,
    val durationSeconds: Int,
    val callTimestampMs: Long,
    val referenceDoctype: String? = null,
    val referenceDocname: String? = null,
    /** This feature's own copy of the recording: the upload deletes the original. */
    val audioPath: String? = null,
    val status: String = TranscriptStatus.WAITING.name,
    /** Tries since the last progress, for transcribing and then for posting. */
    val attempts: Int = 0,
    val resumeAtSeconds: Float = 0f,
    val speaker: Int = 0,
    val lines: String = "",
    val error: String? = null
)

@Dao
interface CallTranscriptDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transcript: CallTranscriptEntity)

    @Query("SELECT * FROM call_transcripts WHERE status = 'WAITING' ORDER BY callTimestampMs LIMIT 1")
    suspend fun nextWaiting(): CallTranscriptEntity?

    @Query("SELECT * FROM call_transcripts WHERE status = 'READY' ORDER BY callTimestampMs")
    suspend fun ready(): List<CallTranscriptEntity>

    @Query("SELECT * FROM call_transcripts")
    suspend fun all(): List<CallTranscriptEntity>

    @Query("SELECT * FROM call_transcripts")
    fun observeAll(): Flow<List<CallTranscriptEntity>>

    @Query("UPDATE call_transcripts SET attempts = attempts + 1 WHERE callLogId = :id")
    suspend fun addAttempt(id: Long)

    @Query(
        "UPDATE call_transcripts SET resumeAtSeconds = :resumeAt, speaker = :speaker, lines = :lines, attempts = 0 " +
            "WHERE callLogId = :id"
    )
    suspend fun saveProgress(id: Long, resumeAt: Float, speaker: Int, lines: String)

    @Query(
        "UPDATE call_transcripts SET status = 'READY', lines = :lines, audioPath = NULL, attempts = 0, error = NULL " +
            "WHERE callLogId = :id"
    )
    suspend fun markReady(id: Long, lines: String)

    @Query("UPDATE call_transcripts SET status = 'FAILED', audioPath = NULL, error = :error WHERE callLogId = :id")
    suspend fun markFailed(id: Long, error: String)

    @Query("UPDATE call_transcripts SET error = :error WHERE callLogId = :id")
    suspend fun setError(id: Long, error: String)

    @Query("DELETE FROM call_transcripts WHERE callLogId = :id")
    suspend fun delete(id: Long)
}

/** A database of its own, so adding this feature never touches the one holding a rep's unsent calls. */
@Database(entities = [CallTranscriptEntity::class], version = 1, exportSchema = false)
abstract class TranscriptDatabase : RoomDatabase() {
    abstract fun transcriptDao(): CallTranscriptDao

    companion object {
        fun open(context: Context): TranscriptDatabase =
            Room.databaseBuilder(context.applicationContext, TranscriptDatabase::class.java, "onebook_transcripts.db").build()
    }
}
