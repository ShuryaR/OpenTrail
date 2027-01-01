package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface LeadDao {
    @Query("SELECT * FROM leads ORDER BY modified DESC")
    fun observeAll(): Flow<List<LeadEntity>>

    @Query("SELECT * FROM leads")
    suspend fun getAll(): List<LeadEntity>

    @Query("SELECT * FROM leads WHERE name = :name LIMIT 1")
    fun observeByName(name: String): Flow<LeadEntity?>

    @Query("SELECT * FROM leads WHERE normalizedPhone = :normalizedPhone ORDER BY modified DESC LIMIT 1")
    suspend fun findByNormalizedPhone(normalizedPhone: String): LeadEntity?

    @Query("SELECT * FROM leads WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): LeadEntity?

    @Query("SELECT * FROM leads WHERE leadName LIKE '%' || :query || '%' COLLATE NOCASE ORDER BY modified DESC LIMIT :limit")
    suspend fun searchByName(query: String, limit: Int): List<LeadEntity>

    @Query("UPDATE leads SET status = :status WHERE name = :name")
    suspend fun updateStatus(name: String, status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<LeadEntity>)

    @Query("DELETE FROM leads")
    suspend fun clearAll()
}

@Dao
interface DealDao {
    @Query("SELECT * FROM deals ORDER BY modified DESC")
    fun observeAll(): Flow<List<DealEntity>>

    @Query("SELECT * FROM deals WHERE name = :name LIMIT 1")
    fun observeByName(name: String): Flow<DealEntity?>

    @Query("SELECT * FROM deals WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): DealEntity?

    @Query("UPDATE deals SET status = :status, dealStage = :status WHERE name = :name")
    suspend fun updateStatus(name: String, status: String)

    @Query("SELECT * FROM deals WHERE normalizedPhone = :normalizedPhone ORDER BY modified DESC LIMIT 1")
    suspend fun findByNormalizedPhone(normalizedPhone: String): DealEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<DealEntity>)

    @Query("DELETE FROM deals")
    suspend fun clearAll()
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY fullName ASC")
    fun observeAll(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE name = :name LIMIT 1")
    fun observeByName(name: String): Flow<ContactEntity?>

    @Query("SELECT * FROM contacts WHERE normalizedPhone = :normalizedPhone LIMIT 1")
    suspend fun findByNormalizedPhone(normalizedPhone: String): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ContactEntity>)

    @Query("DELETE FROM contacts")
    suspend fun clearAll()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, dueDate ASC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query(
        "SELECT * FROM tasks WHERE isCompleted = 0 AND referenceDoctype = :doctype AND referenceDocname = :docname " +
            "ORDER BY CASE WHEN dueDate = '' THEN 1 ELSE 0 END, dueDate ASC LIMIT 1"
    )
    suspend fun nextOpenForRecord(doctype: String, docname: String): TaskEntity?

    @Query("UPDATE tasks SET isCompleted = :completed, status = :status WHERE name = :name")
    suspend fun updateCompletion(name: String, completed: Boolean, status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<TaskEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: TaskEntity)

    @Query("DELETE FROM tasks")
    suspend fun clearAll()

    @Query("SELECT * FROM tasks")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): TaskEntity?

    /** In one step, so nothing sees an empty list in between. */
    @Transaction
    suspend fun replaceAll(items: List<TaskEntity>) {
        clearAll()
        upsertAll(items)
    }
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs WHERE syncStatus IN ('PENDING', 'FAILED', 'SYNCING') ORDER BY timestampMs DESC")
    fun observePendingOrFailed(): Flow<List<CallLogEntity>>

    @Query("SELECT COUNT(*) FROM call_logs WHERE syncStatus IN ('PENDING', 'FAILED', 'SYNCING')")
    fun observePendingCount(): Flow<Int>

    @Query(
        "SELECT * FROM call_logs WHERE " +
            "(referenceDoctype = :doctype AND referenceDocname = :docname) " +
            "OR (:normalizedPhone != '' AND normalizedPhone = :normalizedPhone) " +
            "ORDER BY timestampMs DESC"
    )
    fun observeForRecord(doctype: String, docname: String, normalizedPhone: String): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs WHERE normalizedPhone = :normalizedPhone ORDER BY timestampMs DESC LIMIT 1")
    suspend fun latestForPhone(normalizedPhone: String): CallLogEntity?

    @Query("SELECT * FROM call_logs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CallLogEntity?

    /** Calls left mid-upload (app killed, phone restarted) go back in the queue. */
    @Query("UPDATE call_logs SET syncStatus = 'PENDING' WHERE syncStatus = 'SYNCING'")
    suspend fun resetStuckSyncing()

    @Query("SELECT * FROM call_logs WHERE syncStatus IN ('PENDING', 'FAILED', 'SYNCING')")
    suspend fun getNotYetSynced(): List<CallLogEntity>

    @Query("SELECT * FROM call_logs WHERE syncStatus IN ('PENDING', 'FAILED') ORDER BY timestampMs ASC")
    suspend fun getUploadQueue(): List<CallLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: CallLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<CallLogEntity>)

    // The upload runs for seconds while the rep fills in the wrap-up, so each side writes only its own
    // columns. Saving a whole row read earlier would wipe what the other side wrote meanwhile.

    @Query("UPDATE call_logs SET syncStatus = 'SYNCING', syncError = NULL WHERE id = :id")
    suspend fun markUploading(id: Long)

    @Query("UPDATE call_logs SET localAudioPath = :path WHERE id = :id")
    suspend fun setLocalAudio(id: Long, path: String)

    @Query("UPDATE call_logs SET syncStatus = 'FAILED', syncError = :error, retryCount = retryCount + 1 WHERE id = :id")
    suspend fun markUploadFailed(id: Long, error: String)

    /** A wrap-up or lead link saved during the upload set the row to PENDING; it stays so, and is sent next. */
    @Query(
        "UPDATE call_logs SET frappeDocName = :docName, remoteAudioUrl = :audioUrl, localAudioPath = NULL, syncError = NULL, " +
            "syncStatus = CASE WHEN syncStatus = 'SYNCING' THEN 'SYNCED' ELSE syncStatus END WHERE id = :id"
    )
    suspend fun markUploaded(id: Long, docName: String, audioUrl: String?)

    @Query(
        "UPDATE call_logs SET disposition = :disposition, note = :note, nextFollowUpDate = :nextFollowUpDate, " +
            "syncStatus = 'PENDING' WHERE id = :id"
    )
    suspend fun saveWrapUp(id: Long, disposition: String?, note: String?, nextFollowUpDate: String?)

    /** An upload under way read the call before it had this lead, so the call goes round once more. */
    @Query(
        "UPDATE call_logs SET referenceDoctype = :doctype, referenceDocname = :docname, matchedName = :matchedName, " +
            "syncStatus = CASE WHEN syncStatus = 'SYNCING' THEN 'PENDING' ELSE syncStatus END WHERE id = :id"
    )
    suspend fun linkToRecord(id: Long, doctype: String, docname: String, matchedName: String)

    @Query("UPDATE call_logs SET syncStatus = 'PENDING', syncError = NULL WHERE id = :id")
    suspend fun requeue(id: Long)

    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM call_logs WHERE syncStatus = 'SYNCED' AND frappeDocName != ''")
    suspend fun clearSyncedRemoteCache()
}

@Dao
interface ExcludedNumberDao {
    @Query("SELECT * FROM excluded_numbers ORDER BY label ASC")
    fun observeAll(): Flow<List<ExcludedNumberEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM excluded_numbers WHERE normalizedPhone = :normalizedPhone)")
    suspend fun isExcluded(normalizedPhone: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ExcludedNumberEntity)

    @Query("DELETE FROM excluded_numbers WHERE normalizedPhone = :normalizedPhone")
    suspend fun delete(normalizedPhone: String)
}

@Dao
interface CrmNoteDao {
    @Query(
        "SELECT * FROM crm_notes WHERE referenceDoctype = :doctype AND referenceDocname = :docname " +
            "ORDER BY id DESC"
    )
    fun observeForRecord(doctype: String, docname: String): Flow<List<CrmNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: CrmNoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notes: List<CrmNoteEntity>)

    @Query("DELETE FROM crm_notes WHERE referenceDoctype = :doctype AND referenceDocname = :docname")
    suspend fun clearForRecord(doctype: String, docname: String)
}
