package com.example.data.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.dashboard.DashCall
import com.example.dashboard.DashboardData
import com.example.dashboard.callTimeText
import com.example.dashboard.dashCallFromRow
import com.example.dashboard.dashRecordFromRow
import com.example.dashboard.isManagerRole
import com.example.dashboard.outcomeOf
import com.example.dashboard.rolesFromUserDoc
import com.example.data.local.AppDatabase
import com.example.data.local.AuthMode
import com.example.data.local.AuthSession
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.CrmNoteEntity
import com.example.data.local.DealEntity
import com.example.data.local.ExcludedNumberEntity
import com.example.data.local.LeadEntity
import com.example.data.local.PrivacyFilterMode
import com.example.data.local.SecureCredentialStore
import com.example.data.local.SyncStatus
import com.example.data.local.TaskEntity
import com.example.data.remote.FrappeApiService
import com.example.data.remote.FrappeClientFactory
import com.example.data.remote.FrappeLoginRequest
import com.example.data.remote.dbl
import com.example.data.remote.extractFrappeError
import com.example.data.remote.integer
import com.example.data.remote.str
import com.example.data.remote.readProblem
import com.example.data.remote.readWithRetry
import com.example.dashboard.LastDashboard
import com.example.recording.MAX_UPLOAD_BYTES
import com.example.recording.RecordingShrinker
import com.example.recording.recordingFitsCall
import com.example.recording.recordingSeconds
import com.example.transcribe.CallLogNotes
import com.example.transcribe.crmCallId
import com.example.transcribe.CallTranscriptEntity
import com.example.transcribe.CallTranscription
import com.example.transcribe.CrmRecordRef
import com.example.transcribe.TranscriptNote
import com.example.util.PhoneNormalizer
import com.example.worker.CallSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CrmMatch(
    val doctype: String,
    val docname: String,
    val displayName: String,
    val company: String,
    val stageOrStatus: String,
    val lastNote: String
)

/** A lead that may be the owner of a scanned card. */
data class LeadMatch(
    val name: String, val displayName: String, val company: String, val status: String,
    val doctype: String = "CRM Lead"
)

/** The record a scanned card ended up on; [existing] means it was already in the CRM and nothing was created. */
data class CardLead(val doctype: String, val name: String, val displayName: String, val existing: Boolean)

sealed class RepoResult<out T> {
    data class Success<T>(val data: T) : RepoResult<T>()
    data class Error(val message: String) : RepoResult<Nothing>()
}

class CrmRepository(
    private val context: Context,
    private val database: AppDatabase,
    val credentialStore: SecureCredentialStore,
    private val transcription: CallTranscription
) {
    private val leadDao = database.leadDao()
    private val dealDao = database.dealDao()
    private val contactDao = database.contactDao()
    private val taskDao = database.taskDao()
    private val callLogDao = database.callLogDao()
    private val excludedNumberDao = database.excludedNumberDao()
    private val crmNoteDao = database.crmNoteDao()

    val leadsFlow: Flow<List<LeadEntity>> = leadDao.observeAll()
    val dealsFlow: Flow<List<DealEntity>> = dealDao.observeAll()
    val contactsFlow: Flow<List<ContactEntity>> = contactDao.observeAll()
    val tasksFlow: Flow<List<TaskEntity>> = taskDao.observeAll()
    val allCallLogsFlow: Flow<List<CallLogEntity>> = callLogDao.observeAll()
    val pendingCallLogsFlow: Flow<List<CallLogEntity>> = callLogDao.observePendingOrFailed()
    val pendingCountFlow: Flow<Int> = callLogDao.observePendingCount()
    val excludedNumbersFlow: Flow<List<ExcludedNumberEntity>> = excludedNumberDao.observeAll()

    private val _syncStage = MutableStateFlow<String?>(null)
    val syncStageFlow: StateFlow<String?> = _syncStage.asStateFlow()

    fun observeLead(name: String): Flow<LeadEntity?> = leadDao.observeByName(name)
    fun observeDeal(name: String): Flow<DealEntity?> = dealDao.observeByName(name)
    fun observeContact(name: String): Flow<ContactEntity?> = contactDao.observeByName(name)

    fun observeCallLogsForRecord(
        doctype: String,
        docname: String,
        normalizedPhone: String
    ): Flow<List<CallLogEntity>> = callLogDao.observeForRecord(doctype, docname, normalizedPhone)

    fun observeNotesForRecord(doctype: String, docname: String): Flow<List<CrmNoteEntity>> =
        crmNoteDao.observeForRecord(doctype, docname)

    suspend fun loginWithApiToken(
        rawUrl: String,
        apiKey: String,
        apiSecret: String
    ): RepoResult<String> = withContext(Dispatchers.IO) {
        val cleanUrl = FrappeClientFactory.normalizeBaseUrl(rawUrl)
        val tempSession = AuthSession(
            baseUrl = cleanUrl,
            apiKey = apiKey.trim(),
            apiSecret = apiSecret.trim()
        )
        runCatching {
            val service = FrappeClientFactory.createService(tempSession)
            val resp = service.getLoggedUser()
            if (resp.isSuccessful) {
                val user = resp.body()?.message ?: "CRM User"
                credentialStore.saveApiTokenCredentials(cleanUrl, apiKey, apiSecret, user)
                RepoResult.Success(user)
            } else {
                RepoResult.Error("Authentication failed (HTTP ${resp.code()}). Verify URL and API credentials.")
            }
        }.getOrElse { e ->
            RepoResult.Error(e.localizedMessage ?: "Unable to connect to Frappe CRM server.")
        }
    }

    suspend fun loginWithPassword(
        rawUrl: String,
        email: String,
        password: String
    ): RepoResult<String> = withContext(Dispatchers.IO) {
        val cleanUrl = FrappeClientFactory.normalizeBaseUrl(rawUrl)
        runCatching {
            val service = FrappeClientFactory.createUnauthenticatedService(cleanUrl)
            val resp = service.login(FrappeLoginRequest(usr = email.trim(), pwd = password))
            if (resp.isSuccessful) {
                val rawCookies = resp.headers().values("Set-Cookie")
                val cookiePairs = rawCookies
                    .mapNotNull { header -> header.split(';').firstOrNull()?.trim() }
                    .filter { it.contains('=') }
                val hasSid = cookiePairs.any { it.startsWith("sid=") && !it.endsWith("=Guest") }
                if (!hasSid) {
                    return@withContext RepoResult.Error("Login succeeded but no valid session cookie (sid) was returned.")
                }
                val combinedCookies = cookiePairs.joinToString("; ")
                val tempSession = AuthSession(
                    baseUrl = cleanUrl,
                    sessionCookie = combinedCookies,
                    authMode = AuthMode.SESSION_COOKIE
                )
                val authedService = FrappeClientFactory.createService(tempSession)
                val csrfToken = fetchCsrfToken(authedService)
                val resolvedUser = runCatching {
                    authedService.getLoggedUser().body()?.message?.takeIf { it.isNotBlank() }
                }.getOrNull() ?: email.trim()

                credentialStore.saveSessionCredentials(
                    baseUrl = cleanUrl,
                    sessionCookie = combinedCookies,
                    csrfToken = csrfToken,
                    loggedInUser = resolvedUser
                )
                RepoResult.Success(resolvedUser)
            } else {
                val detail = extractFrappeError(resp.code(), resp.errorBody()?.string())
                RepoResult.Error("Invalid Frappe credentials ($detail).")
            }
        }.getOrElse { e ->
            RepoResult.Error(e.localizedMessage ?: "Connection error reaching Frappe server.")
        }
    }

    private suspend fun fetchCsrfToken(service: FrappeApiService): String {
        val regex = Regex("""csrf_token["']?\s*[:=]\s*["']([a-fA-F0-9]{16,})["']""")
        for (fetcher in listOf<suspend () -> retrofit2.Response<okhttp3.ResponseBody>>(
            { service.fetchCrmPage() },
            { service.fetchAppPage() }
        )) {
            val body = runCatching {
                val r = fetcher()
                if (r.isSuccessful) r.body()?.string() else null
            }.getOrNull()
            if (!body.isNullOrBlank()) {
                val match = regex.find(body)?.groupValues?.getOrNull(1)
                if (!match.isNullOrBlank()) return match
            }
        }
        return ""
    }

    /** The newer release to offer, at most one network check a day; null when current, dismissed, offline or unsure. */
    suspend fun checkForUpdate(): com.example.update.UpdateInfo? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val current = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        val last = metaPrefs.getLong(KEY_UPDATE_CHECKED, 0L)
        val found = if (com.example.update.shouldCheck(last, now)) {
            val fresh = com.example.update.fetchLatestUpdate(current)
            metaPrefs.edit().putLong(KEY_UPDATE_CHECKED, now).putString(KEY_UPDATE_FOUND, fresh?.let { "${it.version}\t${it.pageUrl}" }).apply()
            fresh
        } else {
            metaPrefs.getString(KEY_UPDATE_FOUND, null)?.split('\t')?.takeIf { it.size == 2 }
                ?.let { com.example.update.UpdateInfo(it[0], it[1]) }
                ?.takeIf { com.example.update.isNewer(current, it.version) }
        }
        found?.takeUnless { it.version == metaPrefs.getString(KEY_UPDATE_DISMISSED, null) }
    }

    fun dismissUpdate(version: String) {
        metaPrefs.edit().putString(KEY_UPDATE_DISMISSED, version).apply()
    }

    private val metaPrefs by lazy { context.getSharedPreferences("crm_meta", Context.MODE_PRIVATE) }
    @Volatile private var leadStatusCache: List<com.example.dashboard.LeadStatusOption>? = null
    @Volatile private var dealStageCache: List<com.example.dashboard.LeadStatusOption>? = null

    /** The CRM's deal stages (cached; the built-in nine until the CRM has been reached). No network. */
    fun dealStageOptions(): List<com.example.dashboard.LeadStatusOption> =
        dealStageCache
            ?: (com.example.dashboard.decodeLeadStatuses(metaPrefs.getString(KEY_DEAL_STAGES, null)).takeIf { it.isNotEmpty() }
                ?: com.example.dashboard.BUILT_IN_DEAL_STAGES).also { dealStageCache = it }

    private suspend fun refreshDealStages(service: FrappeApiService) {
        runCatching {
            val resp = service.listResources("CRM Deal Status", "[\"name\",\"position\",\"type\"]", 100, 0, "position asc")
            if (!resp.isSuccessful) return
            val fresh = resp.body()?.data.orEmpty().mapNotNull { com.example.dashboard.leadStatusFromRow(it) }
            if (fresh.isEmpty()) return
            dealStageCache = fresh
            metaPrefs.edit().putString(KEY_DEAL_STAGES, com.example.dashboard.encodeLeadStatuses(fresh)).apply()
        }
    }

    suspend fun dealStatusOf(docname: String): String? = dealDao.getByName(docname)?.status

    /** Moves a deal to [status] here first, then in the CRM; with no signal it is kept and sent on the next sync. */
    suspend fun updateDealStatus(docname: String, status: String): RepoResult<Unit> = withContext(Dispatchers.IO) {
        dealDao.updateStatus(docname, status)
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Success(Unit)
        val (_, service) = ensureCsrfService(session)
        runCatching {
            val resp = service.updateResource("CRM Deal", docname, mapOf("status" to status))
            if (resp.isSuccessful) RepoResult.Success(Unit)
            else RepoResult.Error("Deal stage saved locally; CRM said ${extractFrappeError(resp.code(), resp.errorBody()?.string())}")
        }.getOrElse {
            savePendingStatus(com.example.dashboard.pendingKeyForDeal(docname), status)
            RepoResult.Error("Deal stage saved here; it will be sent to the CRM when you are back online.")
        }
    }

    /**
     * The CRM's lead statuses for the wrap-up chips: the last list read from the CRM (kept in memory and on the
     * phone), or the built-in list until one has been read. Never touches the network, so the sheet opens instantly.
     */
    fun leadStatusOptions(): List<com.example.dashboard.LeadStatusOption> =
        leadStatusCache
            ?: (com.example.dashboard.decodeLeadStatuses(metaPrefs.getString(KEY_LEAD_STATUSES, null)).takeIf { it.isNotEmpty() }
                ?: com.example.dashboard.BUILT_IN_LEAD_STATUSES).also { leadStatusCache = it }

    /** Reads `CRM Lead Status` once per sync; any failure keeps the list already held. */
    private suspend fun refreshLeadStatuses(service: FrappeApiService) {
        runCatching {
            val resp = service.listResources("CRM Lead Status", "[\"name\",\"position\",\"type\"]", 100, 0, "position asc")
            if (!resp.isSuccessful) return
            val fresh = resp.body()?.data.orEmpty().mapNotNull { com.example.dashboard.leadStatusFromRow(it) }
            if (fresh.isEmpty()) return
            leadStatusCache = fresh
            metaPrefs.edit().putString(KEY_LEAD_STATUSES, com.example.dashboard.encodeLeadStatuses(fresh)).apply()
        }
    }

    suspend fun refreshAllPipeline(): RepoResult<Unit> = withContext(Dispatchers.IO) {
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) {
            return@withContext RepoResult.Error("Not authenticated.")
        }
        val service = FrappeClientFactory.createService(session)
        refreshLeadStatuses(service)
        refreshDealStages(service)

        runCatching {
            _syncStage.value = "Syncing CRM Leads…"
            // 1. Leads (CRM Lead with Lead fallback)
            val leadRows = listAllPaged(service, "CRM Lead", fallbackDoctype = "Lead")
            if (leadRows != null) {
                val leads = leadRows.map { row ->
                    val rawPhone = row.str("mobile_no", "phone", "whatsapp_no")
                    val fullName = row.str("lead_name", "first_name").ifBlank {
                        listOf(row.str("first_name"), row.str("last_name"))
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                    }.ifBlank { row.str("name") }
                    LeadEntity(
                        name = row.str("name"),
                        leadName = fullName,
                        organization = row.str("organization", "company_name"),
                        status = row.str("status").ifBlank { "New" },
                        email = row.str("email", "email_id"),
                        phone = row.str("phone"),
                        mobileNo = rawPhone,
                        normalizedPhone = PhoneNormalizer.normalize(rawPhone),
                        source = row.str("source"),
                        lastNote = row.str("last_note", "notes"),
                        modified = row.str("modified")
                    )
                }.filter { it.name.isNotBlank() }
                leadDao.clearAll()
                leadDao.upsertAll(leads)
                flushPendingLeadStatuses(service)
            }

            _syncStage.value = "Syncing Deals & Contacts…"
            // 2. Deals (CRM Deal with Opportunity fallback)
            val dealRows = listAllPaged(service, "CRM Deal", fallbackDoctype = "Opportunity")
            if (dealRows != null) {
                val deals = dealRows.map { row ->
                    val rawPhone = row.str("mobile_no", "phone", "contact_mobile")
                    DealEntity(
                        name = row.str("name"),
                        dealTitle = row.str("title", "organization", "customer_name", "name"),
                        organization = row.str("organization", "party_name", "customer_name"),
                        status = row.str("status").ifBlank { "Qualification" },
                        dealStage = row.str("status", "sales_stage").ifBlank { "Qualification" },
                        dealValue = row.dbl("deal_value", "opportunity_amount", "annual_revenue"),
                        currency = row.str("currency").ifBlank { "INR" },
                        phone = rawPhone,
                        normalizedPhone = PhoneNormalizer.normalize(rawPhone),
                        contactName = row.str("lead_name", "contact_person", "contact_display"),
                        lastNote = row.str("next_step", "notes"),
                        modified = row.str("modified")
                    )
                }.filter { it.name.isNotBlank() }
                dealDao.clearAll()
                dealDao.upsertAll(deals)
                flushPendingLeadStatuses(service) // a deal stage still waiting must survive this re-read
            }

            // 3. Contacts
            val contactRows = listAllPaged(service, "Contact")
            if (contactRows != null) {
                val contacts = contactRows.map { row ->
                    val rawPhone = row.str("mobile_no", "phone")
                    val fullName = row.str("full_name").ifBlank {
                        listOf(row.str("first_name"), row.str("last_name"))
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                    }.ifBlank { row.str("name") }
                    ContactEntity(
                        name = row.str("name"),
                        fullName = fullName,
                        companyName = row.str("company_name"),
                        email = row.str("email_id"),
                        phone = row.str("phone"),
                        mobileNo = rawPhone,
                        normalizedPhone = PhoneNormalizer.normalize(rawPhone),
                        designation = row.str("designation"),
                        modified = row.str("modified")
                    )
                }.filter { it.name.isNotBlank() }
                contactDao.clearAll()
                contactDao.upsertAll(contacts)
            }

            // 4. Tasks (CRM Task with ToDo fallback)
            val me = session.loggedInUser.trim()
            syncTasks(service, me)

            _syncStage.value = "Syncing Tasks & Call Logs…"
            // 5. Recent CRM Call Logs
            // Only the signed-in rep's own calls. The CRM lets every Sales User read every call log, so an
            // unfiltered list would show (and count) colleagues' calls as this rep's.
            val since = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(Date(System.currentTimeMillis() - CALL_HISTORY_DAYS * 86_400_000L))
            val asCaller = if (me.isBlank()) null else
                listAllPaged(service, "CRM Call Log", orderBy = "creation desc", filters = ownCallLogFilters("caller", me, since))
            val asReceiver = if (me.isBlank()) null else
                listAllPaged(service, "CRM Call Log", orderBy = "creation desc", filters = ownCallLogFilters("receiver", me, since))
            // If either fetch failed, keep the cache as it is rather than wiping it.
            if (asCaller != null && asReceiver != null) {
                val ownRows = (asCaller + asReceiver).distinctBy { it.str("name") }
                // Outcome and note text live in the FCRM Note each call links to; keep them on the phone so the
                // call card and history can show them. If notes cannot be read, calls import without them.
                val notesByName = runCatching {
                    listAllPagedResult(
                        service, "FCRM Note", "[\"name\",\"title\",\"content\"]",
                        dashboardFilters("creation", since, "owner", me), fallbackDoctype = "CRM Note"
                    )?.rows.orEmpty().associateBy { it.str("name") }
                }.getOrDefault(emptyMap())
                val remoteLogs = ownRows.mapNotNull { row ->
                    val docName = row.str("name")
                    if (docName.isBlank()) return@mapNotNull null
                    val type = row.str("type")
                    val caller = row.str("from", "caller")
                    val receiver = row.str("to", "receiver")
                    val num = if (type.equals("Incoming", true)) caller else receiver.ifBlank { caller }
                    // Server rows carry no display name: resolve it from the CRM cache refreshed above.
                    val match = matchPhoneToCrm(num)
                    val parsedNote = notesByName[row.str("note")]?.let {
                        com.example.callercard.parseNoteContent(it.str("title"), it.str("content"))
                    }
                    CallLogEntity(
                        frappeDocName = docName,
                        phoneNumber = num,
                        normalizedPhone = PhoneNormalizer.normalize(num),
                        direction = when {
                            // An incoming call nobody answered is a missed call, not a normal incoming one.
                            type.equals("Incoming", true) && row.str("status").equals("No Answer", true) ->
                                CallDirection.MISSED.name
                            type.equals("Incoming", true) -> CallDirection.INCOMING.name
                            else -> CallDirection.OUTGOING.name
                        },
                        durationSeconds = row.integer("duration"),
                        timestampMs = parseFrappeDate(com.example.dashboard.callTimeText(row)),
                        remoteAudioUrl = row.str("recording_url"),
                        referenceDoctype = row.str("reference_doctype").ifBlank { null } ?: match?.doctype,
                        referenceDocname = row.str("reference_docname").ifBlank { null } ?: match?.docname,
                        matchedName = match?.displayName,
                        matchedCompany = match?.company,
                        disposition = parsedNote?.label?.ifBlank { null },
                        note = parsedNote?.text?.ifBlank { null },
                        syncStatus = SyncStatus.SYNCED.name
                    )
                }
                callLogDao.clearSyncedRemoteCache()
                if (remoteLogs.isNotEmpty()) {
                    callLogDao.insertAll(remoteLogs)
                }
            }

            credentialStore.setLastSyncEpochMs(System.currentTimeMillis())
            _syncStage.value = null
            RepoResult.Success(Unit)
        }.getOrElse { e ->
            _syncStage.value = null
            RepoResult.Error(e.localizedMessage ?: "Failed to sync Frappe CRM records.")
        }
    }

    /**
     * For the background sync. Leads are read too once an hour: a transcript finds its lead in the copy on this phone,
     * and used to wait until the rep refreshed by hand.
     */
    suspend fun refreshInBackground(): Boolean {
        val age = System.currentTimeMillis() - credentialStore.getSettings().lastSyncEpochMs
        return if (age > LEADS_MAX_AGE_MS) refreshAllPipeline() is RepoResult.Success else refreshTasks()
    }

    /** Reads only the rep's tasks, so a follow-up added in the CRM rings without the app being opened. */
    suspend fun refreshTasks(): Boolean = withContext(Dispatchers.IO) {
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext false
        runCatching { syncTasks(FrappeClientFactory.createService(session), session.loggedInUser.trim()) }.isSuccess
    }

    private suspend fun syncTasks(service: FrappeApiService, me: String) {
        val unsent = sendPendingTaskStatuses()
        // Only the signed-in agent's own tasks: the Follow-ups card must not show or ring a colleague's list.
        val rows = listAllPaged(
            service, "CRM Task", orderBy = "due_date asc",
            fallbackDoctype = "ToDo", fallbackOrderBy = "date asc",
            filters = if (me.isBlank()) null else "[[\"assigned_to\",\"=\",\"${esc(me)}\"]]"
        ) ?: return
        // The rep's own Done wins over the CRM's older answer until it has been sent.
        taskDao.replaceAll(rows.map { taskFromRow(it, unsent) }.filter { it.name.isNotBlank() })
    }

    private fun taskFromRow(row: Map<String, Any?>, unsent: Map<String, String>): TaskEntity {
        val status = unsent[row.str("name")] ?: row.str("status").ifBlank { "Todo" }
        val rawPhone = row.str("phone", "mobile_no")
        return TaskEntity(
            name = row.str("name"),
            title = row.str("title", "description", "name"),
            description = row.str("description"),
            status = status,
            priority = row.str("priority").ifBlank { "Medium" },
            dueDate = row.str("due_date", "date"),
            referenceDoctype = row.str("reference_doctype", "reference_type"),
            referenceDocname = row.str("reference_docname", "reference_name"),
            contactName = row.str("assigned_to", "reference_name"),
            phone = rawPhone,
            normalizedPhone = PhoneNormalizer.normalize(rawPhone),
            isCompleted = status.equals("Done", true) || status.equals("Closed", true)
        )
    }

    /**
     * Frappe caps list responses (default 20), so fetch every page. Returns null when neither the
     * CRM doctype nor its classic ERPNext fallback is readable. Capped to keep sync bounded.
     */
    private suspend fun listAllPaged(
        service: FrappeApiService,
        doctype: String,
        orderBy: String = "modified desc",
        fallbackDoctype: String? = null,
        fallbackOrderBy: String = "modified desc",
        filters: String? = null
    ): List<Map<String, Any?>>? {
        suspend fun fetch(dt: String, order: String): List<Map<String, Any?>>? {
            val all = mutableListOf<Map<String, Any?>>()
            var start = 0
            while (all.size < MAX_SYNC_ROWS) {
                val resp = service.listResources(dt, limit = PAGE_SIZE, start = start, orderBy = order, filters = filters)
                if (!resp.isSuccessful) return if (start == 0) null else all
                val page = resp.body()?.data.orEmpty()
                all += page
                if (page.size < PAGE_SIZE) break
                start += PAGE_SIZE
            }
            return all
        }
        return fetch(doctype, orderBy)
            ?: fallbackDoctype?.let { fetch(it, fallbackOrderBy) }
    }

    suspend fun fetchNotesForRecord(doctype: String, docname: String) = withContext(Dispatchers.IO) {
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext
        val service = FrappeClientFactory.createService(session)
        val filters = "[[\"reference_doctype\",\"=\",\"$doctype\"],[\"reference_docname\",\"=\",\"$docname\"]]"
        runCatching {
            val resp = listNoteDocs(service, filters = filters)
            if (resp.isSuccessful) {
                val notes = resp.body()?.data.orEmpty().map { row ->
                    CrmNoteEntity(
                        frappeDocName = row.str("name"),
                        referenceDoctype = doctype,
                        referenceDocname = docname,
                        title = row.str("title").ifBlank { "Call Note" },
                        content = row.str("content"),
                        createdBy = row.str("owner"),
                        creationTimestamp = row.str("creation")
                    )
                }
                crmNoteDao.clearForRecord(doctype, docname)
                crmNoteDao.upsertAll(notes)
            }
        }
    }

    /** The incoming-call card's data for [rawPhone], from the local cache. */
    suspend fun callerCardInput(rawPhone: String?): com.example.callercard.CallerCardInput =
        com.example.callercard.assembleCallerCardInput(rawPhone, leadDao, dealDao, contactDao, callLogDao, taskDao)

    suspend fun matchPhoneToCrm(rawPhone: String): CrmMatch? {
        val normalized = PhoneNormalizer.normalize(rawPhone)
        if (normalized.isBlank()) return null

        leadDao.findByNormalizedPhone(normalized)?.let { lead ->
            return CrmMatch(
                doctype = "CRM Lead",
                docname = lead.name,
                displayName = lead.leadName,
                company = lead.organization,
                stageOrStatus = lead.status,
                lastNote = lead.lastNote
            )
        }
        dealDao.findByNormalizedPhone(normalized)?.let { deal ->
            return CrmMatch(
                doctype = "CRM Deal",
                docname = deal.name,
                displayName = deal.dealTitle,
                company = deal.organization,
                stageOrStatus = deal.dealStage,
                lastNote = deal.lastNote
            )
        }
        contactDao.findByNormalizedPhone(normalized)?.let { contact ->
            return CrmMatch(
                doctype = "Contact",
                docname = contact.name,
                displayName = contact.fullName,
                company = contact.companyName,
                stageOrStatus = contact.designation.ifBlank { "Contact" },
                lastNote = ""
            )
        }
        return null
    }

    suspend fun isExcludedNumber(rawPhone: String): Boolean {
        val normalized = PhoneNormalizer.normalize(rawPhone)
        return normalized.isNotBlank() && excludedNumberDao.isExcluded(normalized)
    }

    suspend fun shouldRecordAndSyncCall(rawPhone: String, simSlotIndex: Int): Boolean {
        val settings = credentialStore.getSettings()
        if (settings.workSimPreference.slotIndex != -1 &&
            simSlotIndex != -1 &&
            simSlotIndex != settings.workSimPreference.slotIndex
        ) {
            return false
        }
        val normalized = PhoneNormalizer.normalize(rawPhone)
        if (normalized.isNotBlank() && excludedNumberDao.isExcluded(normalized)) {
            return false
        }
        if (settings.privacyFilterMode == PrivacyFilterMode.CRM_ONLY) {
            return matchPhoneToCrm(rawPhone) != null
        }
        return true
    }

    suspend fun queueCallLog(
        phoneNumber: String,
        direction: CallDirection,
        durationSeconds: Int,
        timestampMs: Long,
        localAudioPath: String?,
        simSlotIndex: Int
    ): Long {
        val normalized = PhoneNormalizer.normalize(phoneNumber)
        val match = matchPhoneToCrm(phoneNumber)
        val audioSeconds = localAudioPath?.let { recordingSeconds(File(it)) }
        val ownRecording = localAudioPath?.takeIf { audioSeconds == null || recordingFitsCall(audioSeconds, durationSeconds) }
        val entity = CallLogEntity(
            phoneNumber = phoneNumber,
            normalizedPhone = normalized,
            direction = direction.name,
            durationSeconds = durationSeconds,
            timestampMs = timestampMs,
            localAudioPath = ownRecording,
            referenceDoctype = match?.doctype,
            referenceDocname = match?.docname,
            matchedName = match?.displayName,
            matchedCompany = match?.company,
            syncStatus = SyncStatus.PENDING.name,
            simSlotIndex = simSlotIndex
        )
        val id = callLogDao.insert(entity)
        // A problem with transcribing must never cost the rep the call log itself.
        runCatching { transcription.onCallRecorded(entity.copy(id = id)) }
            .onFailure { android.util.Log.w("CrmRepository", "call not queued for transcription: ${it.message}") }
        enqueueSyncWorker()
        return id
    }

    suspend fun updatePostCallWrapUp(
        callLogId: Long,
        disposition: String?,
        note: String?,
        nextFollowUpDate: String?
    ) {
        val existing = callLogDao.getById(callLogId) ?: return
        val combinedNote = buildString {
            if (!disposition.isNullOrBlank()) append("[$disposition] ")
            if (!note.isNullOrBlank()) append(note.trim())
        }.trim().ifBlank { null }

        callLogDao.saveWrapUp(callLogId, disposition, combinedNote, nextFollowUpDate)
        if (!combinedNote.isNullOrBlank() &&
            !existing.referenceDoctype.isNullOrBlank() &&
            !existing.referenceDocname.isNullOrBlank()
        ) {
            crmNoteDao.insert(
                CrmNoteEntity(
                    referenceDoctype = existing.referenceDoctype,
                    referenceDocname = existing.referenceDocname,
                    title = disposition ?: "Call Wrap-Up",
                    content = combinedNote,
                    createdBy = credentialStore.getAuthSession().loggedInUser,
                    creationTimestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                )
            )
        }
        enqueueSyncWorker()
    }

    /** Adds finished transcripts to the CRM as notes. False if any must be tried again. */
    suspend fun postTranscripts(): Boolean = withContext(Dispatchers.IO) {
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext true
        val callNotes = CallLogNotes { ensureCsrfService(session).second }
        transcription.queue.postReady({ leadOrDealFor(it) ?: callNotes.recordFor(it) }) { record, note, mayExist ->
            runCatching {
                if (record.doctype == CallLogNotes.DOCTYPE) callNotes.post(record, note)
                else postTranscriptNote(ensureCsrfService(session).second, record, note, mayExist)
            }.getOrElse { it.localizedMessage ?: "Could not reach the CRM" }
        }
    }

    /** The lead or deal a transcript goes on; null while the number belongs to neither. Contacts hold no notes. */
    private suspend fun leadOrDealFor(transcript: CallTranscriptEntity): CrmRecordRef? {
        val doctype = transcript.referenceDoctype
        val docname = transcript.referenceDocname
        if (doctype in NOTE_PARENTS && !docname.isNullOrBlank()) return CrmRecordRef(doctype!!, docname)
        return matchPhoneToCrm(transcript.phoneNumber)
            ?.takeIf { it.doctype in NOTE_PARENTS }
            ?.let { CrmRecordRef(it.doctype, it.docname) }
    }

    /** Null when the note is in the CRM, otherwise what went wrong. */
    private suspend fun postTranscriptNote(
        service: FrappeApiService,
        record: CrmRecordRef,
        note: TranscriptNote,
        mayExist: Boolean
    ): String? {
        if (mayExist) {
            val existing = listNoteDocs(service, "[\"name\"]", noteFilters(record, note.title))
            if (!existing.isSuccessful) return extractFrappeError(existing.code(), existing.errorBody()?.string())
            if (existing.body()?.data.orEmpty().isNotEmpty()) return null
        }
        val created = createNoteDoc(
            service,
            mapOf(
                "title" to note.title,
                "content" to note.contentHtml,
                "reference_doctype" to record.doctype,
                "reference_docname" to record.docname
            )
        )
        return if (created.isSuccessful) null else extractFrappeError(created.code(), created.errorBody()?.string())
    }

    suspend fun addNoteToRecord(
        doctype: String,
        docname: String,
        title: String,
        content: String
    ): RepoResult<Unit> = withContext(Dispatchers.IO) {
        val session = credentialStore.getAuthSession()
        val user = session.loggedInUser
        crmNoteDao.insert(
            CrmNoteEntity(
                referenceDoctype = doctype,
                referenceDocname = docname,
                title = title,
                content = content,
                createdBy = user,
                creationTimestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            )
        )
        if (!session.isAuthenticated) return@withContext RepoResult.Success(Unit)

        val (_, service) = ensureCsrfService(session)
        val payload = mapOf(
            "title" to title,
            "content" to content,
            "reference_doctype" to doctype,
            "reference_docname" to docname
        )
        runCatching {
            val resp = createNoteDoc(service, payload)
            if (resp.isSuccessful) {
                RepoResult.Success(Unit)
            } else if (resp.code() == 404) {
                val fallbackResp = service.createResource(
                    "Note",
                    mapOf("title" to "$title ($docname)", "content" to content, "public" to 0)
                )
                if (fallbackResp.isSuccessful) {
                    RepoResult.Success(Unit)
                } else {
                    val detail = extractFrappeError(fallbackResp.code(), fallbackResp.errorBody()?.string())
                    RepoResult.Error("Saved locally; remote note failed ($detail).")
                }
            } else {
                val detail = extractFrappeError(resp.code(), resp.errorBody()?.string())
                RepoResult.Error("Saved locally; remote note failed ($detail).")
            }
        }.getOrElse {
            RepoResult.Error("Saved locally; will appear offline.")
        }
    }

    suspend fun toggleTaskDone(task: TaskEntity): RepoResult<Unit> = withContext(Dispatchers.IO) {
        val nextCompleted = !task.isCompleted
        val nextStatus = if (nextCompleted) "Done" else "Todo"
        taskDao.updateCompletion(task.name, nextCompleted, nextStatus)

        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Success(Unit)

        val resp = runCatching { sendTaskStatus(ensureCsrfService(session).second, task.name, nextStatus) }.getOrNull()
        when {
            resp == null -> {
                editPendingTasks { it + (task.name to nextStatus) }
                RepoResult.Error("Task saved here; it will be sent to the CRM when you are back online.")
            }
            resp.isSuccessful -> {
                editPendingTasks { it - task.name }
                RepoResult.Success(Unit)
            }
            else -> RepoResult.Error("Task update failed (${extractFrappeError(resp.code(), resp.errorBody()?.string())})")
        }
    }

    /** Marks a task Done from a reminder; does nothing if it already is. */
    suspend fun completeTask(name: String) {
        val task = taskDao.getByName(name) ?: return
        if (!task.isCompleted) toggleTaskDone(task)
    }

    /** Throws when there is no connection. */
    private suspend fun sendTaskStatus(service: FrappeApiService, name: String, status: String): retrofit2.Response<*> {
        val resp = service.updateResource("CRM Task", name, mapOf("status" to status))
        if (resp.code() != 404) return resp
        return service.updateResource("ToDo", name, mapOf("status" to if (status == "Done") "Closed" else "Open"))
    }

    /** Sends task changes made offline. Returns those still waiting; one the CRM refuses is dropped. */
    private suspend fun sendPendingTaskStatuses(): Map<String, String> {
        val pending = editPendingTasks { it }
        if (pending.isEmpty()) return pending
        val service = runCatching { ensureCsrfService(credentialStore.getAuthSession()).second }.getOrNull() ?: return pending
        for ((name, status) in pending) {
            val code = runCatching { sendTaskStatus(service, name, status) }.getOrNull()?.code() ?: continue
            if (code !in 200..299 && code != 404 && !com.example.dashboard.dropPendingOn(code)) continue
            // Only if the rep has not changed it again meanwhile.
            editPendingTasks { if (it[name] == status) it - name else it }
        }
        return editPendingTasks { it }
    }

    private fun editPendingTasks(change: (Map<String, String>) -> Map<String, String>): Map<String, String> = synchronized(pendingLock) {
        val before = com.example.dashboard.decodePendingStatuses(metaPrefs.getString(KEY_PENDING_TASKS, null))
        val after = change(before)
        if (after != before) metaPrefs.edit().putString(KEY_PENDING_TASKS, com.example.dashboard.encodePendingStatuses(after)).apply()
        after
    }

    suspend fun addExcludedNumber(phone: String, label: String) {
        val normalized = PhoneNormalizer.normalize(phone)
        if (normalized.isBlank()) return
        excludedNumberDao.insert(
            ExcludedNumberEntity(
                normalizedPhone = normalized,
                displayPhone = phone.trim(),
                label = label.trim().ifBlank { "Personal" }
            )
        )
    }

    suspend fun removeExcludedNumber(normalizedPhone: String) {
        excludedNumberDao.delete(normalizedPhone)
    }

    suspend fun retryCallLog(callLogId: Long) {
        callLogDao.requeue(callLogId)
        enqueueSyncWorker()
    }

    private suspend fun ensureCsrfService(initialSession: AuthSession): Pair<AuthSession, FrappeApiService> {
        var session = initialSession
        var service = FrappeClientFactory.createService(session)
        if (session.authMode == AuthMode.SESSION_COOKIE && session.csrfToken.isBlank()) {
            val refreshedToken = fetchCsrfToken(service)
            if (refreshedToken.isNotBlank()) {
                credentialStore.saveSessionCredentials(
                    baseUrl = session.baseUrl,
                    sessionCookie = session.sessionCookie,
                    csrfToken = refreshedToken,
                    loggedInUser = session.loggedInUser
                )
                session = session.copy(csrfToken = refreshedToken)
                service = FrappeClientFactory.createService(session)
            }
        }
        return session to service
    }

    private val queueLock = kotlinx.coroutines.sync.Mutex()

    suspend fun syncPendingQueueOnce(): Boolean = withContext(Dispatchers.IO) {
        // One upload pass at a time: a second caller waits, then finds the queue already done.
        queueLock.withLock { syncPendingQueueLocked() }
    }

    private suspend fun syncPendingQueueLocked(): Boolean {
        // Under the lock nothing is really mid-upload, so any SYNCING row is left over from a crash.
        callLogDao.resetStuckSyncing()
        val initialSession = credentialStore.getAuthSession()
        if (!initialSession.isAuthenticated) return false
        val (session, service) = ensureCsrfService(initialSession)
        val queue = callLogDao.getUploadQueue()
        if (queue.isEmpty()) return true

        var allSucceeded = true
        for (queued in queue) {
            callLogDao.markUploading(queued.id)
            // Read again: the rep may have wrapped this call up while earlier ones uploaded.
            val item = callLogDao.getById(queued.id) ?: continue
            val result = uploadSingleCallLog(service, session, item)
            if (result.isFailure) {
                allSucceeded = false
                callLogDao.markUploadFailed(item.id, result.exceptionOrNull()?.localizedMessage ?: "Upload failed")
            }
        }
        _syncStage.value = null
        return allSucceeded
    }

    private suspend fun uploadSingleCallLog(
        service: FrappeApiService,
        session: AuthSession,
        item: CallLogEntity
    ): Result<Unit> = runCatching {
        var uploadedFileUrl: String? = item.remoteAudioUrl
        val localFile = if (uploadedFileUrl.isNullOrBlank()) recordingToUpload(item) else item.localAudioPath?.let { File(it) }

        // Step 1: Upload .m4a recording as Private File (is_private = 1)
        // Uses Home root (never a nonexistent subfolder) and falls back to unattached upload if parent doc rejects attach.
        if (uploadedFileUrl.isNullOrBlank() && localFile != null && localFile.exists() && localFile.length() > 0L) {
            _syncStage.value = "Uploading call recording…"
            val reqFile = localFile.asRequestBody("audio/mp4".toMediaTypeOrNull())
            val filePart = MultipartBody.Part.createFormData("file", localFile.name, reqFile)
            val isPrivatePart = MultipartBody.Part.createFormData("is_private", "1")

            val hasRef = !item.referenceDoctype.isNullOrBlank() && !item.referenceDocname.isNullOrBlank()
            val primaryParts = buildList {
                add(filePart)
                add(isPrivatePart)
                if (hasRef) {
                    add(MultipartBody.Part.createFormData("doctype", item.referenceDoctype!!))
                    add(MultipartBody.Part.createFormData("docname", item.referenceDocname!!))
                }
            }

            var uploadResp = service.uploadPrivateFile(primaryParts)
            if (!uploadResp.isSuccessful && uploadResp.code() != 413 && hasRef) {
                // Retry standalone private upload if parent doctype/docname denied attachment
                val retryFilePart = MultipartBody.Part.createFormData("file", localFile.name, reqFile)
                val retryPrivatePart = MultipartBody.Part.createFormData("is_private", "1")
                uploadResp = service.uploadPrivateFile(listOf(retryFilePart, retryPrivatePart))
            }
            if (!uploadResp.isSuccessful) {
                val errDetail = extractFrappeError(uploadResp.code(), uploadResp.errorBody()?.string())
                error("Recording upload failed ($errDetail)")
            }
            uploadedFileUrl = uploadResp.body()?.message?.fileUrl
                ?: error("Upload succeeded but file_url missing")
        }

        // Step 2: Create CRM Note FIRST so CRM Call Log's `note` Link field receives a valid CRM Note docname
        var createdNoteDocName: String? = null
        val supportsCrmNoteRef = item.referenceDoctype in NOTE_PARENTS
        if (!item.note.isNullOrBlank() && supportsCrmNoteRef && !item.referenceDocname.isNullOrBlank()) {
            _syncStage.value = "Creating CRM Note…"
            val noteResp = createNoteDoc(
                service,
                mapOf(
                    "title" to (item.disposition ?: "Call Note"),
                    "content" to item.note,
                    "reference_doctype" to item.referenceDoctype,
                    "reference_docname" to item.referenceDocname
                )
            )
            if (noteResp.isSuccessful) {
                createdNoteDocName = noteResp.body()?.data?.str("name")?.ifBlank { null }
            }
        }

        // Step 3: Create CRM Call Log (with safe retry & classic ERPNext Call Log fallback)
        val direction = runCatching { CallDirection.valueOf(item.direction) }
            .getOrDefault(CallDirection.OUTGOING)
        val user = session.loggedInUser.trim()
        val hasValidUser = user.isNotBlank() && !user.equals("Rep", ignoreCase = true)

        val dtFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val startTimeStr = dtFormatter.format(Date(item.timestampMs))
        val endTimeStr = dtFormatter.format(Date(item.timestampMs + (item.durationSeconds * 1000L)))
        val callUniqueId = crmCallId(item.id, item.timestampMs)

        // NOTE: Frappe requires `from`/`to` and validates them as Phone Numbers, so never put the
        // rep's email/name in them (HTTP 417). The rep is identified via `caller`/`receiver`.
        val baseCallPayload = buildCallLogBasePayload(
            callUniqueId = callUniqueId,
            direction = direction,
            customerNumber = item.phoneNumber,
            repNumber = com.example.util.SimManager.ownNumberFor(context, item.simSlotIndex),
            durationSeconds = item.durationSeconds,
            startTime = startTimeStr,
            endTime = endTimeStr,
            recordingUrl = uploadedFileUrl
        )

        val fullCrmPayload = buildMap<String, Any?> {
            putAll(baseCallPayload)
            if (hasValidUser) {
                if (direction == CallDirection.OUTGOING) put("caller", user)
                else put("receiver", user)
            }
            if (!item.referenceDoctype.isNullOrBlank() && !item.referenceDocname.isNullOrBlank()) {
                put("reference_doctype", item.referenceDoctype)
                put("reference_docname", item.referenceDocname)
            }
            if (!createdNoteDocName.isNullOrBlank()) {
                put("note", createdNoteDocName)
            }
        }

        // A wrap-up edit of a call already in Frappe must patch it: re-creating would reuse the same
        // unique `id` and be rejected as a duplicate.
        val docName: String
        if (item.frappeDocName.isNotBlank()) {
            val patch = buildMap<String, Any?> {
                if (!createdNoteDocName.isNullOrBlank()) put("note", createdNoteDocName)
                if (!item.referenceDoctype.isNullOrBlank() && !item.referenceDocname.isNullOrBlank()) {
                    put("reference_doctype", item.referenceDoctype)
                    put("reference_docname", item.referenceDocname)
                }
            }
            if (patch.isNotEmpty()) {
                service.updateResource("CRM Call Log", item.frappeDocName, patch)
            }
            docName = item.frappeDocName
        } else {
            _syncStage.value = "Logging call in Frappe CRM…"
            var logResp = service.createResource("CRM Call Log", fullCrmPayload)
            var usedMinimalPayload = false
            if (!logResp.isSuccessful && logResp.code() in setOf(400, 417)) {
                // Retry with minimal core fields in case site customized/removed optional link fields
                android.util.Log.w("CrmRepository", "full call log refused (${logResp.code()}): " +
                    extractFrappeError(logResp.code(), logResp.errorBody()?.string()))
                logResp = service.createResource("CRM Call Log", baseCallPayload)
                usedMinimalPayload = true
            }
            if (!logResp.isSuccessful && logResp.code() == 404) {
                // Fallback to classic ERPNext `Call Log` DocType
                val classicPayload = buildMap<String, Any?> {
                    putAll(baseCallPayload)
                    if (!item.note.isNullOrBlank()) put("summary", item.note)
                }
                logResp = service.createResource("Call Log", classicPayload)
            }

            if (logResp.code() == 409) {
                // Already in the CRM: an earlier attempt created it but the phone never saw the reply.
                // Its name is our call id, so adopt it instead of failing forever, and fill in any
                // note or link added since.
                docName = callUniqueId
                val patch = buildMap<String, Any?> {
                    if (!createdNoteDocName.isNullOrBlank()) put("note", createdNoteDocName)
                    if (!uploadedFileUrl.isNullOrBlank()) put("recording_url", uploadedFileUrl)
                    if (!item.referenceDoctype.isNullOrBlank() && !item.referenceDocname.isNullOrBlank()) {
                        put("reference_doctype", item.referenceDoctype)
                        put("reference_docname", item.referenceDocname)
                    }
                }
                if (patch.isNotEmpty()) runCatching { service.updateResource("CRM Call Log", docName, patch) }
            } else {
                if (!logResp.isSuccessful) {
                    val errDetail = extractFrappeError(logResp.code(), logResp.errorBody()?.string())
                    error("CRM Call Log failed ($errDetail)")
                }
                docName = logResp.body()?.data?.str("name").orEmpty()
                // The minimal payload carries no caller, link or note. Add them now, one field at a
                // time, so a single refused field cannot leave the call without its owner.
                if (usedMinimalPayload && docName.isNotBlank()) {
                    val extras = linkedMapOf<String, Any?>()
                    if (hasValidUser) extras[if (direction == CallDirection.OUTGOING) "caller" else "receiver"] = user
                    if (!item.referenceDoctype.isNullOrBlank() && !item.referenceDocname.isNullOrBlank()) {
                        extras["reference_doctype"] = item.referenceDoctype
                        extras["reference_docname"] = item.referenceDocname
                    }
                    if (!createdNoteDocName.isNullOrBlank()) extras["note"] = createdNoteDocName
                    for ((field, value) in extras) {
                        if (field == "reference_docname") continue // sent together with its doctype
                        val body: Map<String, Any?> = if (field == "reference_doctype")
                            mapOf(field to value, "reference_docname" to extras["reference_docname"])
                        else mapOf(field to value)
                        runCatching { service.updateResource("CRM Call Log", docName, body) }
                    }
                }
            }
        }

        // Step 4: Optionally schedule Follow-Up Task
        if (!item.nextFollowUpDate.isNullOrBlank()) {
            val taskPayload = buildMap<String, Any?> {
                put("title", "Follow-up Call: ${item.matchedName ?: item.phoneNumber}")
                put("due_date", item.nextFollowUpDate)
                put("status", "Todo")
                put("priority", "High")
                if (hasValidUser) put("assigned_to", user)
                if (!item.referenceDoctype.isNullOrBlank() && !item.referenceDocname.isNullOrBlank()) {
                    put("reference_doctype", item.referenceDoctype)
                    put("reference_docname", item.referenceDocname)
                }
            }
            val taskResp = service.createResource("CRM Task", taskPayload)
            if (!taskResp.isSuccessful) {
                val todoPayload = buildMap<String, Any?> {
                    put("description", "Follow-up Call: ${item.matchedName ?: item.phoneNumber}")
                    put("date", item.nextFollowUpDate)
                    put("status", "Open")
                    if (hasValidUser) put("allocated_to", user)
                    if (!item.referenceDoctype.isNullOrBlank() && !item.referenceDocname.isNullOrBlank()) {
                        put("reference_type", item.referenceDoctype)
                        put("reference_name", item.referenceDocname)
                    }
                }
                service.createResource("ToDo", todoPayload)
            }
        }

        // Step 5: Mark synced and delete temporary local .m4a file ONLY after 200 OK
        callLogDao.markUploaded(item.id, docName, uploadedFileUrl)
        if (localFile != null && localFile.exists()) {
            runCatching { localFile.delete() }
        }
    }

    /** True when the next upload pass has a recording to shrink, which takes minutes. */
    suspend fun hasRecordingToShrink(): Boolean = callLogDao.getUploadQueue().any { item ->
        val file = item.localAudioPath?.let { File(it) }
        item.remoteAudioUrl.isNullOrBlank() && file != null && file.length() > MAX_UPLOAD_BYTES &&
            recordingFitsCall(recordingSeconds(file) ?: 0, item.durationSeconds)
    }

    /**
     * The file to upload for a call, made small enough for the CRM. Null when there is none, or when it is far longer
     * than the call: versions up to 1.3.0 could leave the microphone on between calls. Such a file stays on the phone.
     */
    private suspend fun recordingToUpload(item: CallLogEntity): File? {
        val file = item.localAudioPath?.let { File(it) }?.takeIf { it.length() > 0L } ?: return null
        val seconds = recordingSeconds(file)
        if (seconds != null && !recordingFitsCall(seconds, item.durationSeconds)) return null
        if (file.length() <= MAX_UPLOAD_BYTES) return file
        _syncStage.value = "Shrinking a long recording…"
        val small = RecordingShrinker.shrink(file, context.cacheDir)
        callLogDao.setLocalAudio(item.id, small.absolutePath)
        file.delete()
        return small
    }

    /**
     * Advances a lead's status after a call (e.g. New -> Contacted). Best effort: the local cache is
     * updated first so the UI reflects it, and a CRM failure is reported without losing the call.
     */
    suspend fun updateLeadStatus(docname: String, status: String): RepoResult<Unit> = withContext(Dispatchers.IO) {
        leadDao.updateStatus(docname, status)
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Success(Unit)
        val (_, service) = ensureCsrfService(session)
        runCatching {
            val resp = service.updateResource("CRM Lead", docname, mapOf("status" to status))
            if (resp.isSuccessful) RepoResult.Success(Unit)
            else RepoResult.Error("Lead status saved locally; CRM said ${extractFrappeError(resp.code(), resp.errorBody()?.string())}")
        }.getOrElse {
            // No signal: keep the status and send it on the next sync, which would otherwise bring the old one back.
            savePendingStatus(docname, status)
            RepoResult.Error("Lead status saved here; it will be sent to the CRM when you are back online.")
        }
    }

    private val pendingLock = Any()

    private fun savePendingStatus(docname: String, status: String) = synchronized(pendingLock) {
        val pending = com.example.dashboard.decodePendingStatuses(metaPrefs.getString(KEY_PENDING_STATUSES, null)).toMutableMap()
        pending[docname] = status
        metaPrefs.edit().putString(KEY_PENDING_STATUSES, com.example.dashboard.encodePendingStatuses(pending)).apply()
    }

    /**
     * After the leads were re-read from the CRM: try to send any status that could not go earlier, and keep the
     * agent's choice on screen for those still waiting. A status the CRM refuses is dropped.
     */
    private suspend fun flushPendingLeadStatuses(@Suppress("UNUSED_PARAMETER") readService: FrappeApiService) {
        val pending = com.example.dashboard.decodePendingStatuses(metaPrefs.getString(KEY_PENDING_STATUSES, null))
        if (pending.isEmpty()) return
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return
        // Writes need the CSRF-ensured service, like every other update.
        val service = runCatching { ensureCsrfService(session).second }.getOrNull() ?: return
        val resolved = mutableSetOf<String>()
        val stillWaiting = mutableMapOf<String, String>()
        for ((key, status) in pending) {
            val isDeal = key.startsWith("deal:")
            val docname = key.removePrefix("deal:")
            val code = runCatching {
                val resp = service.updateResource(if (isDeal) "CRM Deal" else "CRM Lead", docname, mapOf("status" to status))
                if (resp.isSuccessful) 200 else resp.code()
            }.getOrNull()
            when {
                code == 200 -> resolved += key
                code != null && com.example.dashboard.dropPendingOn(code) -> resolved += key // the CRM refused it: do not retry forever
                else -> { // offline, 5xx, expired session, rate limit: keep it and keep showing the agent's choice
                    stillWaiting[key] = status
                    if (isDeal) dealDao.updateStatus(docname, status) else leadDao.updateStatus(docname, status)
                }
            }
        }
        synchronized(pendingLock) {
            // Entries saved while this ran are kept; only what was sent or refused is removed.
            val current = com.example.dashboard.decodePendingStatuses(metaPrefs.getString(KEY_PENDING_STATUSES, null))
            val settled = com.example.dashboard.settlePending(current, resolved, stillWaiting)
            metaPrefs.edit().putString(KEY_PENDING_STATUSES, com.example.dashboard.encodePendingStatuses(settled)).apply()
        }
    }

    /** Creates a CRM Lead for an unknown caller and links the call to it. */
    /**
     * Creates a lead for a number nobody has a record for, e.g. from the incoming-call card. Returns the
     * lead's name. If the number already matches a lead or deal that record is returned instead of a duplicate.
     */
    suspend fun createLeadFromNumber(rawPhone: String): RepoResult<String> = withContext(Dispatchers.IO) {
        if (!canCreateLeadFor(rawPhone)) return@withContext RepoResult.Error("That number cannot be saved as a lead.")
        val normalized = PhoneNormalizer.normalize(rawPhone)
        dealDao.findByNormalizedPhone(normalized)?.let { return@withContext RepoResult.Success(it.name) }
        leadDao.findByNormalizedPhone(normalized)?.let { return@withContext RepoResult.Success(it.name) }
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Error("Sign in first.")
        val (_, service) = ensureCsrfService(session)
        runCatching {
            val payload = leadPayloadForNumber(rawPhone)
            val resp = service.createResource("CRM Lead", payload)
            if (!resp.isSuccessful) {
                return@withContext RepoResult.Error(
                    "Could not create lead (${extractFrappeError(resp.code(), resp.errorBody()?.string())})."
                )
            }
            val docname = resp.body()?.data?.str("name").orEmpty()
            if (docname.isBlank()) return@withContext RepoResult.Error("CRM did not return a lead id.")
            leadDao.upsertAll(
                listOf(
                    LeadEntity(
                        name = docname, leadName = payload.getValue("first_name") as String, organization = "",
                        status = "New", email = "", phone = "", mobileNo = payload.getValue("mobile_no") as String,
                        normalizedPhone = normalized, source = "", lastNote = "", modified = ""
                    )
                )
            )
            RepoResult.Success(docname)
        }.getOrElse { RepoResult.Error("Could not reach Frappe to create the lead.") }
    }

    /** Attaches one photo of a card to a lead as a private file. A failure is reported, never hidden. */
    suspend fun uploadCardImage(leadName: String, file: File, index: Int, doctype: String = "CRM Lead"): RepoResult<Unit> = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() == 0L) return@withContext RepoResult.Error("Card image was not attached: photo is missing.")
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Error("Card image was not attached: sign in first.")
        val (_, service) = ensureCsrfService(session)
        runCatching {
            val filePart = MultipartBody.Part.createFormData(
                "file", cardImageFileName(leadName, index), file.asRequestBody("image/jpeg".toMediaTypeOrNull())
            )
            val parts = listOf(filePart) + recordUploadFields(doctype, leadName)
                .map { (k, v) -> MultipartBody.Part.createFormData(k, v) }
            val resp = service.uploadPrivateFile(parts)
            if (resp.isSuccessful) RepoResult.Success(Unit)
            else RepoResult.Error("Card image was not attached: ${extractFrappeError(resp.code(), resp.errorBody()?.string())}")
        }.getOrElse { RepoResult.Error("Card image was not attached: could not reach Frappe.") }
    }

    /** Saves where the agent is now against a lead or deal, as a `Customer Visit` the whole team can see. */
    suspend fun checkIn(doctype: String, docname: String, draft: com.example.visits.VisitDraft): RepoResult<String> =
        withContext(Dispatchers.IO) {
            val session = credentialStore.getAuthSession()
            if (!session.isAuthenticated) return@withContext RepoResult.Error("Sign in first.")
            val (_, service) = ensureCsrfService(session)
            runCatching {
                val payload = com.example.visits.visitPayload(
                    doctype, docname, session.loggedInUser,
                    formatVisitTime(System.currentTimeMillis(), java.util.TimeZone.getDefault()), draft
                )
                val resp = service.createResource("Customer Visit", payload)
                if (resp.isSuccessful) RepoResult.Success(resp.body()?.data?.str("name").orEmpty())
                else RepoResult.Error(visitErrorText(resp.code(), extractFrappeError(resp.code(), resp.errorBody()?.string())))
            }.getOrElse { RepoResult.Error("Not saved: could not reach the CRM. Check the connection and try again.") }
        }

    private val visitFields = "[\"name\",\"reference_doctype\",\"reference_docname\",\"visited_by\",\"visited_at\",\"latitude\",\"longitude\",\"accuracy\",\"note\",\"maps_link\"]"

    suspend fun visitsFor(doctype: String, docname: String): RepoResult<List<com.example.visits.Visit>> =
        withContext(Dispatchers.IO) {
            val session = credentialStore.getAuthSession()
            if (!session.isAuthenticated) return@withContext RepoResult.Error("Sign in first.")
            val (_, service) = ensureCsrfService(session)
            runCatching {
                val filters = "[[\"reference_doctype\",\"=\",\"${esc(doctype)}\"],[\"reference_docname\",\"=\",\"${esc(docname)}\"]]"
                val resp = service.listResources("Customer Visit", visitFields, 20, 0, "visited_at desc", filters)
                if (resp.isSuccessful) RepoResult.Success(resp.body()?.data.orEmpty().mapNotNull { com.example.visits.visitFromRow(it) })
                else RepoResult.Error(visitErrorText(resp.code(), extractFrappeError(resp.code(), resp.errorBody()?.string())))
            }.getOrElse { RepoResult.Error("Could not reach the CRM.") }
        }

    suspend fun recentVisits(days: Int = 14): RepoResult<List<com.example.visits.Visit>> = withContext(Dispatchers.IO) {
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Error("Sign in first.")
        val (_, service) = ensureCsrfService(session)
        runCatching {
            val filters = recentVisitFilters(System.currentTimeMillis(), days, java.util.TimeZone.getDefault())
            val resp = service.listResources("Customer Visit", visitFields, 200, 0, "visited_at desc", filters)
            if (resp.isSuccessful) RepoResult.Success(resp.body()?.data.orEmpty().mapNotNull { com.example.visits.visitFromRow(it) })
            else RepoResult.Error(visitErrorText(resp.code(), extractFrappeError(resp.code(), resp.errorBody()?.string())))
        }.getOrElse { RepoResult.Error("Could not reach the CRM.") }
    }

    suspend fun searchLeadsByName(query: String): List<LeadMatch> = withContext(Dispatchers.IO) {
        if (query.trim().length < 2) emptyList()
        else leadDao.searchByName(query.trim(), 20).map { LeadMatch(it.name, it.leadName, it.organization, it.status) }
    }

    /** Leads that may already be this card's owner: same phone first, then a similar name. */
    suspend fun findExistingForCard(card: com.example.cardscan.ScannedCard): List<LeadMatch> = withContext(Dispatchers.IO) {
        val byPhone = card.phones.mapNotNull { leadDao.findByNormalizedPhone(PhoneNormalizer.normalize(it)) }
        val fullName = listOf(card.firstName, card.lastName).filter { it.isNotBlank() }.joinToString(" ")
        val byName = if (fullName.length >= 3) leadDao.searchByName(fullName, 5) else emptyList()
        (byPhone + byName).distinctBy { it.name }.map { LeadMatch(it.name, it.leadName, it.organization, it.status) }
    }

    /**
     * Creates a lead from a reviewed card. A number that already belongs to a lead or deal returns that record
     * instead of a duplicate. Numbers beyond the first two are kept in a note on the new lead.
     */
    suspend fun createLeadFromCard(card: com.example.cardscan.ScannedCard): RepoResult<CardLead> = withContext(Dispatchers.IO) {
        if (!canCreateLeadFromCard(card)) return@withContext RepoResult.Error("Add a name or company first.")
        for (phone in card.phones) {
            val normalized = PhoneNormalizer.normalize(phone)
            if (normalized.isBlank()) continue
            dealDao.findByNormalizedPhone(normalized)?.let {
                return@withContext RepoResult.Success(CardLead("CRM Deal", it.name, it.dealTitle.ifBlank { it.name }, existing = true))
            }
            leadDao.findByNormalizedPhone(normalized)?.let {
                return@withContext RepoResult.Success(CardLead("CRM Lead", it.name, it.leadName.ifBlank { it.name }, existing = true))
            }
        }
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Error("Sign in first.")
        val (_, service) = ensureCsrfService(session)
        runCatching {
            val payload = leadPayloadForCard(card)
            val resp = service.createResource("CRM Lead", payload)
            if (!resp.isSuccessful) {
                return@withContext RepoResult.Error(
                    "Could not create lead (${extractFrappeError(resp.code(), resp.errorBody()?.string())})."
                )
            }
            val docname = resp.body()?.data?.str("name").orEmpty()
            if (docname.isBlank()) return@withContext RepoResult.Error("CRM did not return a lead id.")
            val mobile = payload["mobile_no"] as? String ?: ""
            leadDao.upsertAll(
                listOf(
                    LeadEntity(
                        name = docname,
                        leadName = listOf(card.firstName, card.lastName).filter { it.isNotBlank() }.joinToString(" ")
                            .ifBlank { card.company },
                        organization = card.company, status = "New", email = card.email,
                        phone = payload["phone"] as? String ?: "", mobileNo = mobile,
                        normalizedPhone = PhoneNormalizer.normalize(mobile),
                        source = "", lastNote = "", modified = ""
                    )
                )
            )
            if (card.phones.size > 2) {
                addNoteToRecord("CRM Lead", docname, "Other numbers on card", card.phones.drop(2).joinToString(", "))
            }
            RepoResult.Success(
                CardLead("CRM Lead", docname, listOf(card.firstName, card.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { card.company }, existing = false)
            )
        }.getOrElse { RepoResult.Error("Not saved: could not reach the CRM. Check the connection and tap Create lead again.") }
    }

    suspend fun createLeadFromCall(callLogId: Long, fullName: String): RepoResult<String> = withContext(Dispatchers.IO) {
        val log = callLogDao.getById(callLogId) ?: return@withContext RepoResult.Error("Call not found.")
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext RepoResult.Error("Sign in first.")
        val (_, service) = ensureCsrfService(session)
        val cleanName = fullName.trim()
        val first = cleanName.substringBefore(' ')
        val last = cleanName.substringAfter(' ', "")
        // A number that already has a lead gets that lead, not a second one.
        com.example.queue.linkableDuplicate(log.phoneNumber, leadDao.getAll())?.let { existing ->
            callLogDao.linkToRecord(callLogId, "CRM Lead", existing.name, existing.leadName)
            enqueueSyncWorker()
            if (log.frappeDocName.isNotBlank()) {
                runCatching {
                    service.updateResource(
                        "CRM Call Log", log.frappeDocName,
                        mapOf("reference_doctype" to "CRM Lead", "reference_docname" to existing.name)
                    )
                }
            }
            return@withContext RepoResult.Success(existing.name)
        }
        runCatching {
            val payload = buildMap<String, Any?> {
                put("first_name", first)
                if (last.isNotBlank()) put("last_name", last)
                put("mobile_no", log.phoneNumber)
                put("status", "New")
            }
            val resp = service.createResource("CRM Lead", payload)
            if (!resp.isSuccessful) {
                return@withContext RepoResult.Error(
                    "Could not create lead (${extractFrappeError(resp.code(), resp.errorBody()?.string())})."
                )
            }
            val docname = resp.body()?.data?.str("name").orEmpty()
            if (docname.isBlank()) return@withContext RepoResult.Error("CRM did not return a lead id.")
            leadDao.upsertAll(
                listOf(
                    LeadEntity(
                        name = docname, leadName = cleanName, organization = "", status = "New",
                        email = "", phone = "", mobileNo = log.phoneNumber,
                        normalizedPhone = PhoneNormalizer.normalize(log.phoneNumber),
                        source = "", lastNote = "", modified = ""
                    )
                )
            )
            callLogDao.linkToRecord(callLogId, "CRM Lead", docname, cleanName)
            enqueueSyncWorker()
            if (log.frappeDocName.isNotBlank()) {
                runCatching {
                    service.updateResource(
                        "CRM Call Log", log.frappeDocName,
                        mapOf("reference_doctype" to "CRM Lead", "reference_docname" to docname)
                    )
                }
            }
            RepoResult.Success(docname)
        }.getOrElse { RepoResult.Error("Could not reach Frappe to create the lead.") }
    }

    suspend fun leadStatusOf(docname: String): String? = leadDao.getByName(docname)?.status

    /**
     * Safety net: every 15 minutes, while online, upload anything still waiting. Without it a run of
     * failures can push the one-off retry hours into the future (WorkManager backoff reaches 5 h).
     */
    /**
     * Frappe CRM calls its note document "FCRM Note"; older installs used "CRM Note". Try the current
     * name first and fall back only when the site says it does not have (or will not show) the other.
     */
    private suspend fun createNoteDoc(
        service: FrappeApiService,
        payload: Map<String, Any?>
    ): retrofit2.Response<com.example.data.remote.FrappeDocEnvelope> {
        var last = service.createResource("FCRM Note", payload)
        if (!last.isSuccessful && last.code() in NOTE_FALLBACK_CODES) last = service.createResource("CRM Note", payload)
        return last
    }

    private suspend fun listNoteDocs(
        service: FrappeApiService,
        fields: String = "[\"*\"]",
        filters: String? = null
    ): retrofit2.Response<com.example.data.remote.FrappeListEnvelope> {
        var last = service.listResources("FCRM Note", fields = fields, filters = filters, orderBy = "creation desc")
        if (!last.isSuccessful && last.code() in NOTE_FALLBACK_CODES) {
            last = service.listResources("CRM Note", fields = fields, filters = filters, orderBy = "creation desc")
        }
        return last
    }

    /** True when the signed-in user has a manager role. Any failure means "not a manager". */
    suspend fun fetchIsManager(): Boolean = withContext(Dispatchers.IO) {
        val session = credentialStore.getAuthSession()
        if (!session.isAuthenticated) return@withContext false
        runCatching {
            // The CRM has no get_roles method; a user can read their own User document, which lists roles.
            val service = FrappeClientFactory.createService(session)
            val resp = readWithRetry { service.getUser(session.loggedInUser.trim()) }
            resp.isSuccessful && isManagerRole(rolesFromUserDoc(resp.body()?.data.orEmpty()))
        }.getOrDefault(false)
    }

    /**
     * Like [listAllPaged] but reports whether any rows were left unread, reads only [fields], and
     * allows a larger [maxRows]; used by the dashboard, which must not present partial data as complete.
     */
    private suspend fun listAllPagedResult(
        service: FrappeApiService,
        doctype: String,
        fields: String,
        filters: String?,
        fallbackDoctype: String? = null,
        maxRows: Int = DASHBOARD_MAX_ROWS,
        onFailure: (code: Int?) -> Unit = {}
    ): com.example.data.remote.PagedRows? {
        suspend fun read(dt: String) = com.example.data.remote.fetchAllPages(PAGE_SIZE, maxRows) { start, limit ->
            val resp = try {
                readWithRetry { service.listResources(dt, fields = fields, limit = limit, start = start, orderBy = "creation desc", filters = filters) }
            } catch (e: IOException) {
                null
            }
            if (resp?.isSuccessful == true) {
                resp.body()?.data.orEmpty()
            } else {
                android.util.Log.w("CrmRepository", "$dt list failed at row $start: HTTP ${resp?.code() ?: "no answer"}")
                onFailure(resp?.code())
                null
            }
        }
        return read(doctype) ?: fallbackDoctype?.let { read(it) }
    }

    /** The last dashboard loaded, so a failed refresh or reopening the screen does not leave it empty. Memory only. */
    @Volatile
    var lastDashboard: LastDashboard? = null

    /**
     * Calls, leads and deals created since [sinceMs] for the dashboard. With [teamWide] false only the
     * signed-in user's rows are fetched; true fetches every agent's. Both views attribute a row the same
     * way (see dashCallFromRow / dashRecordFromRow), so an agent sees the same numbers their manager does.
     * The user's calls that have not been uploaded yet are added from the phone. [DashboardData.partial]
     * is set when any list could not be read in full.
     */
    suspend fun fetchDashboardData(sinceMs: Long, teamWide: Boolean): RepoResult<DashboardData> =
        withContext(Dispatchers.IO) {
            val session = credentialStore.getAuthSession()
            if (!session.isAuthenticated) return@withContext RepoResult.Error("Not authenticated.")
            val me = session.loggedInUser.trim()
            if (!teamWide && me.isBlank()) return@withContext RepoResult.Error("Signed-in user is unknown.")
            val service = FrappeClientFactory.createService(session)
            val since = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(sinceMs))
            runCatching {
                coroutineScope {
                    // The own view reads every row the team view would attribute to this user: as caller,
                    // as receiver, and as plain owner (calls whose caller was never set).
                    fun ownerFilters(vararg fields: String): List<String?> =
                        if (teamWide) listOf(dashboardFilters("creation", since))
                        else fields.map { dashboardFilters("creation", since, it, me) }
                    suspend fun readAll(
                        doctype: String, fields: String, filterList: List<String?>, fallback: String? = null, onFailure: (Int?) -> Unit = {}
                    ) = filterList.map { f -> async { listAllPagedResult(service, doctype, fields, f, fallback, onFailure = onFailure) } }
                            .map { it.await() }

                    val callFields = "[\"name\",\"id\",\"type\",\"status\",\"duration\",\"caller\",\"receiver\",\"owner\",\"note\",\"start_time\",\"creation\",\"from\",\"to\",\"reference_docname\"]"
                    val callFailure = java.util.concurrent.atomic.AtomicReference<Int?>(null)
                    val calls = async {
                        readAll("CRM Call Log", callFields, ownerFilters("caller", "receiver", "owner")) { callFailure.set(it) }
                    }
                    val leads = async { readAll("CRM Lead", "[\"name\",\"lead_owner\",\"owner\",\"creation\",\"source\",\"status\"]", ownerFilters("lead_owner", "owner"), "Lead") }
                    val deals = async { readAll("CRM Deal", "[\"name\",\"deal_owner\",\"owner\",\"creation\"]", ownerFilters("deal_owner", "owner"), "Opportunity") }
                    val notes = async {
                        // Outcomes live in the title of the note each call links to. If notes cannot be read the
                        // dashboard still works, with every outcome shown as "No outcome logged", and says so.
                        runCatching {
                            listAllPagedResult(
                                service, "FCRM Note", "[\"name\",\"title\"]",
                                if (teamWide) dashboardFilters("creation", since) else dashboardFilters("creation", since, "owner", me),
                                fallbackDoctype = "CRM Note"
                            )
                        }.getOrNull()
                    }

                    val callResults = calls.await()
                    if (callResults.all { it == null }) {
                        return@coroutineScope RepoResult.Error(readProblem("call logs", callFailure.get()))
                    }
                    val leadResults = leads.await()
                    val dealResults = deals.await()
                    val noteResult = notes.await()
                    val noteTitles = noteResult?.rows.orEmpty().associate { it.str("name") to it.str("title") }

                    val remoteCalls = callResults.filterNotNull().flatMap { it.rows }
                        .mapNotNull { dashCallFromRow(it, parseFrappeDate(callTimeText(it)), noteTitles) }
                    val localCalls = if (me.isBlank()) emptyList() else callLogDao.getNotYetSynced().map { item ->
                        val direction = runCatching { CallDirection.valueOf(item.direction) }.getOrDefault(CallDirection.OUTGOING)
                        DashCall(
                            id = "onebook-${item.id}-${item.timestampMs}",
                            agent = me,
                            timestampMs = item.timestampMs,
                            outgoing = direction == CallDirection.OUTGOING,
                            missed = direction == CallDirection.MISSED,
                            durationSeconds = item.durationSeconds,
                            status = callLogStatus(direction, item.durationSeconds),
                            outcome = outcomeOf(item.disposition, item.note),
                            contactKey = com.example.dashboard.contactKeyOf(item.phoneNumber, item.referenceDocname)
                        )
                    }
                    val partial = callResults.any { it == null || it.truncated } ||
                        leadResults.any { it == null || it.truncated } ||
                        dealResults.any { it == null || it.truncated } ||
                        noteResult == null || noteResult.truncated
                    RepoResult.Success(
                        DashboardData(
                            // A call read as caller, receiver and owner appears more than once; aggregate() counts each id once.
                            calls = (remoteCalls + localCalls),
                            leads = leadResults.filterNotNull().flatMap { it.rows }.distinctBy { it.str("name") }.map {
                                dashRecordFromRow(it, "lead_owner", parseFrappeDate(it.str("creation")))
                            },
                            deals = dealResults.filterNotNull().flatMap { it.rows }.distinctBy { it.str("name") }.map {
                                dashRecordFromRow(it, "deal_owner", parseFrappeDate(it.str("creation")))
                            },
                            loadedAtMs = System.currentTimeMillis(),
                            partial = partial
                        )
                    )
                }
            }.getOrElse { RepoResult.Error(it.localizedMessage ?: "Could not load the dashboard.") }
        }

    fun schedulePeriodicSync() {
        // Up to 1.3.0 these could be waiting hours for their next try, holding back everything behind them.
        listOf("onebook_call_sync", "onebook_call_sync_periodic").forEach { WorkManager.getInstance(context).cancelUniqueWork(it) }
        val request = androidx.work.PeriodicWorkRequestBuilder<CallSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_SYNC_WORK,
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun enqueueSyncWorker() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<CallSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            SYNC_WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    private fun parseFrappeDate(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        val formats = listOf(
            "yyyy-MM-dd HH:mm:ss.SSSSSS",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (pattern in formats) {
            runCatching {
                val df = SimpleDateFormat(pattern, Locale.US)
                df.parse(raw)?.time?.let { return it }
            }
        }
        return System.currentTimeMillis()
    }

    companion object {
        private const val SYNC_WORK = "onebook_sync"
        private const val PERIODIC_SYNC_WORK = "onebook_sync_periodic"
        private const val LEADS_MAX_AGE_MS = 60 * 60_000L
        private val NOTE_FALLBACK_CODES = setOf(403, 404)

        /** Records whose CRM page shows notes. */
        private val NOTE_PARENTS = setOf("CRM Lead", "CRM Deal", "Lead", "Opportunity")

        internal fun noteFilters(record: CrmRecordRef, title: String): String =
            "[[\"reference_doctype\",\"=\",\"${esc(record.doctype)}\"]," +
                "[\"reference_docname\",\"=\",\"${esc(record.docname)}\"],[\"title\",\"=\",\"${esc(title)}\"]]"
        private const val DASHBOARD_MAX_ROWS = 25_000
        private const val PAGE_SIZE = 500
        private const val MAX_SYNC_ROWS = 5000
        private const val CALL_HISTORY_DAYS = 30L

        /**
         * Frappe `filters` JSON for one rep's calls on one side of the call ("caller" or "receiver")
         * since [sinceDate] (yyyy-MM-dd). [user] is a Frappe user id, usually an email.
         */
        internal fun dashboardFilters(
            dateField: String,
            sinceDate: String,
            ownerField: String? = null,
            owner: String? = null
        ): String {
            fun esc(v: String) = v.replace("\\", "\\\\").replace("\"", "\\\"")
            val clauses = mutableListOf("[\"${esc(dateField)}\",\">=\",\"${esc(sinceDate)}\"]")
            if (ownerField != null && owner != null) clauses += "[\"${esc(ownerField)}\",\"=\",\"${esc(owner)}\"]"
            return clauses.joinToString(",", "[", "]")
        }

        /** A number can become a lead when it is a real phone number: not a USSD code and at least 8 digits. */
        internal fun canCreateLeadFor(rawPhone: String): Boolean =
            rawPhone.none { it == '*' || it == '#' } && PhoneNormalizer.toDialable(rawPhone).count { it.isDigit() } >= 8

        /** The lead created for a ringing number nobody has a record for: named after the number, to rename later. */
        private fun esc(v: String) = v.replace("\\", "\\\\").replace("\"", "\\\"")

        private const val KEY_LEAD_STATUSES = "lead_statuses"
        private const val KEY_DEAL_STAGES = "deal_stages"
        private const val KEY_UPDATE_CHECKED = "update_checked_ms"
        private const val KEY_UPDATE_FOUND = "update_found"
        private const val KEY_UPDATE_DISMISSED = "update_dismissed"
        private const val KEY_PENDING_STATUSES = "pending_lead_statuses"
        private const val KEY_PENDING_TASKS = "pending_task_statuses"

        internal fun formatVisitTime(ms: Long, zone: java.util.TimeZone): String =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = zone }.format(Date(ms))

        internal fun visitErrorText(code: Int, detail: String): String =
            when (code) {
                404 -> "Visits are not set up in the CRM yet."
                // A 403 is also what an expired session returns, so do not claim the CRM is missing the doctype.
                403 -> "The CRM refused this ($detail). Sign in again; if it keeps happening, visits may not be allowed for your role."
                else -> "Could not save the visit ($detail)."
            }

        internal fun recentVisitFilters(nowMs: Long, days: Int, zone: java.util.TimeZone): String =
            "[[\"visited_at\",\">=\",\"${formatVisitTime(nowMs - days * 86_400_000L, zone)}\"]]"

        internal fun cardImageFileName(leadName: String, index: Int): String =
            "card-${leadName.replace(Regex("[^A-Za-z0-9-]+"), "-")}-${index + 1}.jpg"

        internal fun recordUploadFields(doctype: String, docname: String): Map<String, String> =
            mapOf("is_private" to "1", "doctype" to doctype, "docname" to docname)

        internal fun canCreateLeadFromCard(card: com.example.cardscan.ScannedCard): Boolean =
            card.firstName.isNotBlank() || card.company.isNotBlank()

        /** The lead made from a reviewed visiting card; blank fields are left out so the CRM keeps its defaults. */
        internal fun leadPayloadForCard(card: com.example.cardscan.ScannedCard): Map<String, Any?> = buildMap {
            if (card.firstName.isNotBlank()) put("first_name", card.firstName.trim())
            else put("first_name", card.company.trim())
            if (card.lastName.isNotBlank()) put("last_name", card.lastName.trim())
            card.phones.getOrNull(0)?.let { put("mobile_no", PhoneNormalizer.toDialable(it)) }
            card.phones.getOrNull(1)?.let { put("phone", PhoneNormalizer.toDialable(it)) }
            if (card.email.isNotBlank()) put("email", card.email.trim())
            if (card.company.isNotBlank()) put("organization", card.company.trim())
            if (card.jobTitle.isNotBlank()) put("job_title", card.jobTitle.trim())
            if (card.website.isNotBlank()) put("website", card.website.trim())
            put("status", "New")
        }

        internal fun leadPayloadForNumber(rawPhone: String): Map<String, Any?> = mapOf(
            "first_name" to PhoneNormalizer.formatDisplay(PhoneNormalizer.toDialable(rawPhone)),
            "mobile_no" to PhoneNormalizer.toDialable(rawPhone),
            "status" to "New"
        )

        internal fun ownCallLogFilters(field: String, user: String, sinceDate: String): String {
            fun esc(v: String) = v.replace("\\", "\\\\").replace("\"", "\\\"")
            return "[[\"${esc(field)}\",\"=\",\"${esc(user)}\"],[\"creation\",\">=\",\"${esc(sinceDate)}\"]]"
        }

        /**
         * "No Answer" for a missed call and for an outgoing call that never connected (0 seconds),
         * otherwise "Completed". Frappe's other statuses (Busy, Failed) cannot be told apart from
         * the phone's call history.
         */
        internal fun callLogStatus(direction: CallDirection, durationSeconds: Int): String = when {
            direction == CallDirection.MISSED -> "No Answer"
            direction == CallDirection.OUTGOING && durationSeconds <= 0 -> "No Answer"
            else -> "Completed"
        }

        /**
         * Builds the minimal CRM Call Log payload. `from`/`to` are both required and phone-validated
         * by Frappe: the customer number on one side, the rep's SIM number (or placeholder) on the other.
         */
        internal fun buildCallLogBasePayload(
            callUniqueId: String,
            direction: CallDirection,
            customerNumber: String,
            repNumber: String,
            durationSeconds: Int,
            startTime: String,
            endTime: String,
            recordingUrl: String?
        ): Map<String, Any?> = buildMap {
            // Both ends are written as +<country code><number>, whatever format Android or the CRM used.
            val customer = PhoneNormalizer.toDialable(customerNumber).ifBlank { customerNumber }
            val rep = PhoneNormalizer.toDialable(repNumber).ifBlank { repNumber }
            put("id", callUniqueId)
            put("type", direction.frappeType)
            put("status", callLogStatus(direction, durationSeconds))
            put("duration", durationSeconds)
            put("start_time", startTime)
            put("end_time", endTime)
            if (direction == CallDirection.OUTGOING) {
                put("from", rep)
                put("to", customer)
            } else {
                put("from", customer)
                put("to", rep)
            }
            if (!recordingUrl.isNullOrBlank()) put("recording_url", recordingUrl)
        }
    }
}
