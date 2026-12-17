package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CallLogEntity
import com.example.data.local.SyncStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The rep wraps a call up while its recording is still uploading; neither side may undo the other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CallUploadRaceTest {
    private lateinit var db: AppDatabase
    private val dao get() = db.callLogDao()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }
    @After fun tearDown() = db.close()

    private suspend fun newCall() = dao.insert(
        CallLogEntity(
            phoneNumber = "+917904183832", normalizedPhone = "7904183832", direction = "OUTGOING",
            durationSeconds = 90, timestampMs = 1_000L, localAudioPath = "/x.m4a"
        )
    )

    @Test fun wrapUpSavedDuringTheUploadIsKeptAndQueued() = runBlocking<Unit> {
        val id = newCall()
        dao.markUploading(id)
        dao.saveWrapUp(id, "Warm", "[Warm] wants a quote", "2026-12-20")
        dao.markUploaded(id, "CALL-1", "/private/files/x.m4a")

        val row = dao.getUploadQueue().single()
        assertEquals("[Warm] wants a quote", row.note)
        assertEquals("2026-12-20", row.nextFollowUpDate)
        assertEquals("CALL-1", row.frappeDocName)
        assertEquals("/private/files/x.m4a", row.remoteAudioUrl)
        assertNull(row.localAudioPath)
    }

    @Test fun leadCreatedDuringTheUploadIsKeptAndQueued() = runBlocking<Unit> {
        val id = newCall()
        dao.markUploading(id)
        dao.linkToRecord(id, "CRM Lead", "L1", "Anu")
        dao.markUploaded(id, "CALL-1", null)

        assertEquals("L1", dao.getUploadQueue().single().referenceDocname)
    }

    @Test fun uploadWithNoEditsIsSynced() = runBlocking<Unit> {
        val id = newCall()
        dao.markUploading(id)
        dao.markUploaded(id, "CALL-1", null)

        assertEquals(SyncStatus.SYNCED.name, dao.getById(id)?.syncStatus)
    }

    @Test fun linkingASyncedCallDoesNotUploadItAgain() = runBlocking<Unit> {
        val id = newCall()
        dao.markUploading(id)
        dao.markUploaded(id, "CALL-1", null)
        dao.linkToRecord(id, "CRM Lead", "L1", "Anu")

        assertEquals(SyncStatus.SYNCED.name, dao.getById(id)?.syncStatus)
    }
}
