# Incoming-call card Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the plain incoming-call banner with a card that shows who is calling from CRM data (status, deal value, last call and outcome, last note, next follow-up, owner), or offers "Create lead" for an unknown number.

**Architecture:** A pure `CallerCardModel` (what rows to show and how they read) is built from a plain input object and unit-tested. The repository assembles that input from the local Room cache so the card works offline. The existing view-based `CallerIdOverlayService` renders the model. A sync step keeps each call's outcome and note text on the phone, because the card's "last call" and "last note" rows need them.

**Tech Stack:** Kotlin, Android Views (service overlay), Room, Retrofit, JUnit/Robolectric.

**Spec:** `docs/superpowers/plans/2026-12-08-issue-1-field-features-roadmap.md` (section 1) and the content approved in chat on 2026-12-08 (rows, rules below).

**Branch:** `feature/caller-card`, stacked on `feature/dashboard` because it reuses `Outcome`, `outcomeOf`, `FCRM Note` handling and `listAllPagedResult` from there.

## Global Constraints

- Known number, rows in this order, each **hidden when empty** (never "none"): header (initials, name, company), chips (Lead/Deal/Contact + status or stage), deal value (deals only), last call (when, duration, outcome if recorded), last note (one line, at most 90 characters, then "…"), next follow-up (open task with the earliest due date; "overdue N days" in amber when late), owner.
- Unknown number: "New number", the number, chip "Not in your CRM", the line "No lead, deal or contact has this number.", button "Create lead".
- Buttons: known → "Open record" and "Dismiss"; unknown → "Create lead" and "Dismiss". No Answer or Decline buttons.
- A number matching both a lead and a deal shows the deal (existing `matchPhoneToCrm` order: lead, then deal, then contact; this plan makes deal win over lead).
- Works offline from the local cache. Dismisses itself on answer or hang-up (existing behaviour). Fallback heads-up notification carries the same text lines when "Display over other apps" is not allowed.
- Card height at most about seven lines; grows with the system text size; each row is one TalkBack sentence (`contentDescription` on the card with the full spoken text).
- Money: `₹1,20,000` style (Indian digit grouping) for INR; other currencies as `CODE 1,200`.
- Commits carry no Claude authorship line (user's standing instruction).

## Review Focus

- A ringing number with no digits (private/unknown caller): card shows "Unknown caller" with no Create lead button. (Task 1)
- A task due today is "due today", not overdue; no due date is simply not shown. (Task 1)
- A very long note or company name is truncated, never pushes the buttons off screen. (Task 1)
- A deal with value 0 or currency blank: no value row, no "₹0". (Task 1)
- Synced call whose note is HTML from the CRM web UI (`<p>…</p>`, `&nbsp;`): shown as plain text. (Task 2)
- Number is both a lead and a deal, or in two leads: the deal wins; ties pick the most recently modified. (Task 3)
- Overlay permission denied, or notification permission denied: nothing crashes and the call is not blocked. (Task 5)

---

### Task 1: CallerCardModel (pure content rules)

**Files:**
- Create: `app/src/main/java/com/example/callercard/CallerCardModel.kt`
- Test: `app/src/test/java/com/example/CallerCardModelTest.kt`

**Interfaces:**
- Produces: `data class CardLastCall(val timestampMs: Long, val durationSeconds: Int, val outcome: Outcome)` (`Outcome` is `com.example.dashboard.Outcome`).
- Produces: `data class CardTask(val title: String, val dueDate: String)` (`dueDate` is `yyyy-MM-dd`, may be blank).
- Produces: `data class CallerCardInput(val phone: String, val known: Boolean, val displayName: String, val company: String, val kind: String, val status: String, val dealValue: Double, val currency: String, val lastCall: CardLastCall?, val lastNote: String, val nextTask: CardTask?, val owner: String, val docType: String, val docName: String)` (`kind` is "Lead", "Deal" or "Contact").
- Produces: `enum class CardRowTone { NORMAL, WARNING, VALUE }`; `data class CardRow(val label: String, val text: String, val tone: CardRowTone = CardRowTone.NORMAL)`.
- Produces: `enum class CardAction { OPEN_RECORD, CREATE_LEAD }`.
- Produces: `data class CallerCardModel(val initials: String, val title: String, val subtitle: String, val chips: List<String>, val rows: List<CardRow>, val primary: CardAction?, val spoken: String)`.
- Produces: `fun buildCallerCard(input: CallerCardInput, nowMs: Long, zone: java.util.TimeZone = TimeZone.getDefault()): CallerCardModel`.
- Produces: `fun formatMoney(value: Double, currency: String): String`.

- [ ] **Step 1: Write failing tests** in `CallerCardModelTest` (fixed zone `Asia/Kolkata`, fixed `nowMs`), one test each:
  - `knownLeadShowsAllRows`: chips `["Lead","Contacted"]`, rows labels in order `Last call, Last note, Next follow-up, Owner`, `primary == OPEN_RECORD`, initials `"AN"` for "Anu".
  - `emptyRowsAreHidden`: no note, no task, no owner, no last call → rows empty.
  - `dealShowsValueRow`: value `120000.0`, currency `INR` → row `Deal value` text `₹1,20,000`, tone `VALUE`; value `0.0` → no row; blank currency with value → `1,20,000` without symbol.
  - `lastCallText`: yesterday 16:10, 135 s, `INTERESTED` → `Yesterday 4:10 PM, 02:15, Interested`; `Outcome.NONE` → no outcome part; same day → `Today 4:10 PM, …`; 3 days earlier → `3 days ago, …`.
  - `overdueTaskIsWarning`: due 1 day ago → `Send pricing, overdue 1 day`, tone `WARNING`; due today → `Send pricing, due today`, `NORMAL`; blank due date → just the title.
  - `longNoteIsTruncated`: 200-character note → at most 90 characters plus `…`.
  - `unknownNumber`: `known=false` → title `New number`, subtitle is the number, chips `["Not in your CRM"]`, one row `No lead, deal or contact has this number.`, `primary == CREATE_LEAD`.
  - `blankPhoneUnknownCaller`: `known=false`, phone blank → title `Unknown caller`, `primary == null`.
  - `spokenReadsAllRows`: `spoken` contains the name and each row's `label: text`.
  - `formatMoneyGrouping`: `formatMoney(120000.0,"INR") == "₹1,20,000"`, `formatMoney(1234567.0,"INR") == "₹12,34,567"`, `formatMoney(1200.0,"USD") == "USD 1,200"`.
- [ ] **Step 2: Run** `gradle :app:testDebugUnitTest --tests "com.example.CallerCardModelTest" --offline -q`. Expected: FAIL (unresolved reference).
- [ ] **Step 3: Implement** `buildCallerCard` and `formatMoney` in `CallerCardModel.kt`. Use `java.util.Calendar` for day differences (minSdk 24, no `java.time`) and hand-rolled Indian grouping (last three digits, then pairs).
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(caller-card): card content model`.

### Task 2: Keep outcome and note text on synced calls

**Files:**
- Create: `app/src/main/java/com/example/callercard/NoteContent.kt`
- Modify: `app/src/main/java/com/example/data/repository/CrmRepository.kt` (call-log import in `refreshAllPipeline`, around the `remoteLogs` block)
- Test: `app/src/test/java/com/example/NoteContentTest.kt`

**Interfaces:**
- Consumes: `Outcome`, `outcomeOf` (`com.example.dashboard`); `listAllPagedResult(service, doctype, fields, filters, fallbackDoctype, maxRows)`, `dashboardFilters` (CrmRepository, from the dashboard branch).
- Produces: `data class ParsedNote(val outcome: Outcome, val text: String)`.
- Produces: `fun parseNoteContent(title: String?, contentHtml: String?): ParsedNote` — outcome from the title (the wrap-up writes the disposition as the title), else from a leading `[Label]` in the content; `text` is the content as plain text (tags removed, `&nbsp;`/`&amp;`/`&lt;`/`&gt;` decoded, whitespace collapsed) with a leading `[Label] ` removed.

- [ ] **Step 1: Write failing tests**: `titleGivesOutcome` (`"Interested"`, `"[Interested] wants demo"` → INTERESTED, text `wants demo`); `htmlIsStripped` (`"<p>Call <b>back</b>&nbsp;Friday</p>"` → `Call back Friday`); `entitiesDecoded`; `noTitleUsesPrefix`; `unknownTitleIsNone` (`"Updates"`, content `"hi"` → NONE, `hi`); `blankInputs` (nulls → NONE, `""`).
- [ ] **Step 2: Run** `--tests "com.example.NoteContentTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** `parseNoteContent` in `NoteContent.kt` (regex tag strip, small entity table).
- [ ] **Step 4: Run.** Expected: PASS.
- [ ] **Step 5: In `refreshAllPipeline`**, before building `remoteLogs`, read this user's `FCRM Note` rows (`name, title, content`, own notes, last 30 days) with `listAllPagedResult(..., fallbackDoctype = "CRM Note")`, build `noteByName`, and for each remote call row set `CallLogEntity.disposition` (outcome label, null for NONE) and `note` (parsed text, null when blank) from `noteByName[row.str("note")]`. If the notes fetch fails, import calls as before (no outcome). No schema change.
- [ ] **Step 6: Run** the full suite `gradle :app:testDebugUnitTest --offline -q`. Expected: PASS.
- [ ] **Step 7: Commit** `feat(caller-card): keep outcome and note text on synced calls`.

### Task 3: Card input from the local cache

**Files:**
- Modify: `app/src/main/java/com/example/data/local/Daos.kt` (add `CallLogDao.latestForPhone`, `TaskDao.openForRecord`)
- Modify: `app/src/main/java/com/example/data/repository/CrmRepository.kt` (add `callerCardInput`)
- Test: `app/src/test/java/com/example/CallerCardInputTest.kt` (Robolectric, in-memory `AppDatabase`)

**Interfaces:**
- Consumes: `CallerCardInput`, `CardLastCall`, `CardTask` (Task 1); `Outcome` and `outcomeOf` (Task 1 of the dashboard work); entities `LeadEntity`, `DealEntity`, `ContactEntity`, `TaskEntity`, `CallLogEntity`.
- Produces: `@Query("SELECT * FROM call_logs WHERE normalizedPhone = :normalizedPhone ORDER BY timestampMs DESC LIMIT 1") suspend fun latestForPhone(normalizedPhone: String): CallLogEntity?` on `CallLogDao`.
- Produces: `@Query("SELECT * FROM tasks WHERE isCompleted = 0 AND referenceDoctype = :doctype AND referenceDocname = :docname ORDER BY CASE WHEN dueDate = '' THEN 1 ELSE 0 END, dueDate ASC LIMIT 1") suspend fun nextOpenForRecord(doctype: String, docname: String): TaskEntity?` on `TaskDao`.
- Produces: `suspend fun CrmRepository.callerCardInput(rawPhone: String?): CallerCardInput` — never throws; blank `rawPhone` gives `known=false`.

- [ ] **Step 1: Write failing tests** with an in-memory database: `unknownNumberIsNotKnown`; `leadMatchFillsHeader` (name, company, kind `Lead`, status); `dealWinsOverLead` (same normalized phone in both → kind `Deal`, value and currency set); `lastCallComesFromNewestLog` (two logs → newest, outcome from its `disposition`); `lastNoteComesFromLastCallNote` and `fallsBackToLeadLastNote`; `nextTaskIsEarliestOpen` (completed task ignored, blank due date sorted last); `blankPhone`.
- [ ] **Step 2: Run** `--tests "com.example.CallerCardInputTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the two DAO queries and `callerCardInput`: normalise with `PhoneNormalizer.normalize`, check deal before lead before contact (ties: newest `modified`), then load `latestForPhone` and `nextOpenForRecord` for the matched record. `owner` is `""` until Task 6.
- [ ] **Step 4: Run** the test, then the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(caller-card): build card input from the local cache`.

### Task 4: Create lead from a ringing number

**Files:**
- Modify: `app/src/main/java/com/example/data/repository/CrmRepository.kt`
- Test: `app/src/test/java/com/example/CreateLeadPayloadTest.kt`

**Interfaces:**
- Produces: `internal fun leadPayloadForNumber(rawPhone: String): Map<String, Any?>` in `CrmRepository`'s companion — `first_name` = `PhoneNormalizer.formatDisplay(rawPhone)`, `mobile_no` = `PhoneNormalizer.toDialable(rawPhone)`, `status` = `"New"`.
- Produces: `suspend fun CrmRepository.createLeadFromNumber(rawPhone: String): RepoResult<String>` — returns the new lead name; refuses blank numbers; if the number already matches a lead or deal returns that record's name instead of creating a duplicate; on success upserts the lead into Room so the next ring recognises it.

- [ ] **Step 1: Write failing tests** for `leadPayloadForNumber` (`"7904183832"` → `first_name "+91 79041 83832"`, `mobile_no "+917904183832"`, `status "New"`) and for a blank input returning an empty-number refusal via a small pure `canCreateLeadFor(rawPhone): Boolean`.
- [ ] **Step 2: Run** `--tests "com.example.CreateLeadPayloadTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the helpers and `createLeadFromNumber`, following `createLeadFromCall` for the HTTP call and the Room upsert.
- [ ] **Step 4: Run** the test and the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(caller-card): create a lead from a ringing number`.

### Task 5: Render the card in the overlay and notification

**Files:**
- Modify: `app/src/main/java/com/example/service/CallerIdOverlayService.kt` (rebuild `showOverlayCard`, `showFallbackNotification`)
- Modify: `app/src/main/java/com/example/service/CallStateReceiver.kt` (RINGING branch: build the model for every ringing number, known or not)
- Modify: `app/src/main/java/com/example/MainActivity.kt`, `app/src/main/java/com/example/OneBookApplication.kt` (open a record from the card, same pattern as the wrap-up intent)

**Interfaces:**
- Consumes: `buildCallerCard`, `CallerCardModel`, `CardAction` (Task 1); `callerCardInput` (Task 3); `createLeadFromNumber` (Task 4).
- Produces: `CallerIdOverlayService.EXTRA_CARD_JSON` — the model passed to the service as a small JSON string (use `org.json`, no new dependency) with `fromJson`/`toJson` helpers `CallerCardModel.toJson()` and `callerCardFromJson(String)` in the `callercard` package, round-trip tested in `CallerCardJsonTest`.
- Produces: `OneBookApplication.EXTRA_OPEN_DOCTYPE`, `EXTRA_OPEN_DOCNAME`, `pendingOpenRecord: StateFlow<Pair<String,String>?>`, `clearPendingOpenRecord()`.

- [ ] **Step 1: Write failing test** `CallerCardJsonTest`: a model with chips, rows (tones), primary and spoken survives `toJson()` then `callerCardFromJson()` unchanged; malformed JSON returns null.
- [ ] **Step 2: Run** `--tests "com.example.CallerCardJsonTest"`. Expected: FAIL. Implement the two helpers; run again. Expected: PASS.
- [ ] **Step 3: In `CallStateReceiver` RINGING**, replace the "only when matched" branch: build `callerCardInput(incomingNumber)` (also when the number is blank) → `buildCallerCard` → start the service with `EXTRA_CARD_JSON` and `EXTRA_PHONE`, wrapped in `runCatching`.
- [ ] **Step 4: Rebuild the overlay** as views from the model: dark card as today (`#0F172A`, teal border), initials circle, title and subtitle, chips, one TextView per row (label in grey, text in white; `WARNING` amber, `VALUE` larger), then two buttons. "Open record" sends an activity `PendingIntent` to `MainActivity` with the doctype/name extras; "Create lead" calls `createLeadFromNumber` on a background scope, then changes the card to "Lead created" and the button to "Open record"; "Dismiss" stops the service. Set `contentDescription = model.spoken` on the card; text sizes in `sp` so they follow the system text size.
- [ ] **Step 5: Fallback notification** uses `title` and the first three rows as lines (`InboxStyle`), with the same Open record action.
- [ ] **Step 6: `MainActivity`** reads the extras like the wrap-up intent, sets `app.pendingOpenRecord`, and the nav host opens `AppRoute.RecordDetail(doctype, docname)` then clears it.
- [ ] **Step 7: Verify** `gradle :app:testDebugUnitTest :app:assembleDebug --offline -q` passes, install on the test phone, and (a) ring the phone from another phone for a known lead, a deal, an unknown number, (b) with "Display over other apps" off, (c) at font scale 2.0. Screenshot each. Expected: each case matches the approved sketch; no row shows "none"; buttons stay on screen.
- [ ] **Step 8: Commit** `feat(caller-card): rebuilt incoming-call card`.

### Task 6 (optional): Owner row

**Files:**
- Modify: `app/src/main/java/com/example/data/local/Entities.kt`, `AppDatabase.kt` (version 2, `MIGRATION_1_2`), `CrmRepository.kt` (store `lead_owner` / `deal_owner` on sync; fill `owner` in `callerCardInput`)
- Test: `app/src/test/java/com/example/MigrationTest.kt` (Robolectric)

**Interfaces:**
- Produces: `LeadEntity.owner: String` and `DealEntity.owner: String` (column default `''`), `val MIGRATION_1_2: Migration` adding both columns, registered with `addMigrations`.

This is its own task because the database has no migration setup yet and holds calls that have not uploaded; a mistake here would wipe them. It also carries the least value: most live leads have no lead owner, so the row usually stays hidden.

- [ ] **Step 1: Write failing test**: create a version-1 database file with a lead row and an un-synced call log, open it with the version-2 database, assert both rows survive and `owner` is `''`.
- [ ] **Step 2: Run** `--tests "com.example.MigrationTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the entity fields with `@ColumnInfo(defaultValue = "")`, the migration, the sync fill, and the `callerCardInput` owner. Run the test and full suite. Expected: PASS.
- [ ] **Step 4: Commit** `feat(caller-card): owner row with a database migration`.
