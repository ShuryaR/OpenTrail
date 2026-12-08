# Location Check-in and Route Planning Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (native). Steps use checkbox syntax.

**Goal:** An agent taps "Check in here" on a lead or deal, confirms the place, and a `Customer Visit` is saved in the CRM so colleagues can see it. A Visits screen lists recent visits and opens Google Maps with a multi-stop route.

**Architecture:** Platform `LocationManager` (no Google Play services dependency), foreground only, one fix per tap. Visits are plain `Customer Visit` documents read and written through the existing Frappe client; no Room table, so no database migration. Pure helpers build the payload, Maps links and distance sort.

**Tech Stack:** Kotlin, Compose, Retrofit (existing), Android `LocationManager`.

**Spec:** `docs/superpowers/plans/2026-12-08-issue-1-field-features-roadmap.md`, section 3, decision B (approved: "go with B, for feature 3").

## Global Constraints

- The `Customer Visit` doctype already exists on the live CRM (created 2026-12-08). Fields: `reference_doctype` (Link DocType), `reference_docname` (Dynamic Link), `visited_by` (Link User), `visited_at` (Datetime, `yyyy-MM-dd HH:mm:ss`), `latitude`, `longitude`, `accuracy` (Float), `maps_link` (Data), `address` (Small Text), `note` (Small Text), `photo` (Attach Image, unused here). Sales User: create, read, write, no delete.
- Foreground location only: `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`, requested when the agent taps Check in. No background location, no tracking.
- Never save silently: a confirm sheet shows accuracy and note first.
- minSdk 24, no `java.time` in main code. Room stays version 1.
- Commits end with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Review Focus

- Location off, permission denied, or no fix in 20 s: clear message, nothing saved, button usable again. (Task 3, 4)
- Poor accuracy (over 100 m): shown in the sheet with a warning, still saveable. (Task 1, 4)
- Double tap on Save: one visit only. (Task 4)
- Offline: save fails with a retry, the sheet keeps the fix and note. (Task 2, 4)
- Doctype missing or forbidden (403/404): message says the CRM is not set up for visits, no crash. (Task 2)
- More than 9 stops for a route: only the nearest 9 are sent and the screen says so. (Task 1, 5)

---

### Task 1: Visit helpers

**Files:** Create `app/src/main/java/com/example/visits/VisitMath.kt`; Test `app/src/test/java/com/example/VisitMathTest.kt`

**Interfaces:**
- Produces: `data class VisitDraft(val latitude: Double, val longitude: Double, val accuracyM: Float, val note: String = "")`
- Produces: `data class Visit(val name: String, val doctype: String, val docname: String, val visitedBy: String, val visitedAt: String, val latitude: Double, val longitude: Double, val accuracyM: Float, val note: String, val mapsLink: String)`
- Produces: `fun mapsLink(lat: Double, lon: Double): String` → `https://www.google.com/maps/search/?api=1&query=<lat>,<lon>` (6 decimals, dot separator regardless of locale)
- Produces: `fun visitPayload(doctype: String, docname: String, user: String, visitedAt: String, draft: VisitDraft): Map<String, Any?>` with every field of the doctype above (blank note omitted)
- Produces: `fun visitFromRow(row: Map<String, Any?>): Visit?` — null when name or coordinates are missing
- Produces: `fun distanceMeters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double` (haversine)
- Produces: `fun routeUrl(stops: List<Visit>, fromLat: Double?, fromLon: Double?): RouteLink` where `data class RouteLink(val url: String, val used: Int, val skipped: Int)`: Google Maps `https://www.google.com/maps/dir/?api=1&travelmode=driving`, origin = given position when not null, destination = last stop, `waypoints` = the others joined with `|` (URL-encoded); stops sorted nearest-first from the origin when given; at most 9 stops used, the rest counted in `skipped`
- Produces: `fun accuracyWarning(accuracyM: Float): Boolean` → true above 100 m

- [ ] **Step 1: Write failing tests**: `mapsLink(13.0827, 80.2707)` ends `query=13.082700,80.270700`; payload contains `reference_doctype`, `reference_docname`, `visited_by`, `visited_at`, `latitude`, `longitude`, `accuracy`, `maps_link` and omits a blank note; `visitFromRow` returns null without coordinates; `distanceMeters` Chennai Central to Marina Beach about 3.5 km (within 5%); `routeUrl` with 3 stops and an origin has 2 waypoints and the nearest stop first; with 12 stops reports `used = 9, skipped = 3`; no stops gives an empty url; `accuracyWarning(150f)` true, `(30f)` false.
- [ ] **Step 2: Run** `--tests "com.example.VisitMathTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** in `VisitMath.kt`.
- [ ] **Step 4: Run** the test and the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(visits): visit payload, map links and route helpers`.

### Task 2: Save and read visits

**Files:** Modify `app/src/main/java/com/example/data/repository/CrmRepository.kt`; Test `app/src/test/java/com/example/VisitRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1.
- Produces: `suspend fun CrmRepository.checkIn(doctype: String, docname: String, draft: VisitDraft): RepoResult<String>` — POST `Customer Visit` with `visitPayload` (user = logged-in user, time = now formatted in device time zone); error text for 403/404: `"Visits are not set up in the CRM yet."`; other failures use `extractFrappeError`.
- Produces: `suspend fun CrmRepository.visitsFor(doctype: String, docname: String): RepoResult<List<Visit>>` — newest first, limit 20.
- Produces: `suspend fun CrmRepository.recentVisits(days: Int = 14): RepoResult<List<Visit>>` — everyone's visits since `days` ago, newest first, limit 200.
- Produces: pure `internal fun formatVisitTime(ms: Long, zone: TimeZone): String` in the companion and `internal fun visitErrorText(code: Int, detail: String): String`.

- [ ] **Step 1: Write failing tests** for `formatVisitTime(0L, UTC)` = `"1970-01-01 00:00:00"` and a +05:30 zone, and `visitErrorText(403, …)` / `(404, …)` giving the not-set-up message while `(500, "boom")` keeps the detail.
- [ ] **Step 2: Run** `--tests "com.example.VisitRepositoryTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the helpers and three functions, following `createLeadFromNumber` for the HTTP calls and `fetchDashboardData` for list filters.
- [ ] **Step 4: Run** the test and the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(visits): save and read customer visits`.

### Task 3: Getting the location

**Files:** Modify `app/src/main/AndroidManifest.xml` (two location permissions); Create `app/src/main/java/com/example/visits/LocationFix.kt`

**Interfaces:**
- Produces: `suspend fun currentFix(context: Context, timeoutMs: Long = 20_000): FixResult` where `sealed interface FixResult { data class Ok(val draft: VisitDraft): FixResult; data object NoPermission: FixResult; data object LocationOff: FixResult; data object Timeout: FixResult }`. Uses `LocationManager.getCurrentLocation` on API 30+, `requestSingleUpdate` below; tries GPS then network; never holds a listener after returning.

- [ ] **Step 1: Add** permissions, implement, build (`assembleDebug`). Expected: builds; no unit test (needs a device), verified in Task 4.
- [ ] **Step 2: Run** the full suite. Expected: PASS.
- [ ] **Step 3: Commit** `feat(visits): one-shot foreground location fix`.

### Task 4: Check in from a lead or deal

**Files:** Create `app/src/main/java/com/example/visits/CheckInState.kt`, `app/src/main/java/com/example/ui/components/CheckInSheet.kt`; Modify `ui/viewmodel/RecordDetailViewModel.kt`, `ui/screens/RecordDetailScreen.kt`; Test `app/src/test/java/com/example/CheckInStateTest.kt`

**Interfaces:**
- Produces: `data class CheckInState(val phase: CheckInPhase, val draft: VisitDraft?, val message: String?)`, `enum class CheckInPhase { IDLE, LOCATING, CONFIRM, SAVING, DONE }`, pure transitions `fun CheckInState.locating()`, `fun CheckInState.fixed(draft)`, `fun CheckInState.failed(message)`, `fun CheckInState.saving()`, `fun CheckInState.saved()`, `fun CheckInState.withNote(note)`, and `fun CheckInState.canSave(): Boolean` (true only in CONFIRM, so a second tap while SAVING is ignored).
- Consumes: `currentFix`, `CrmRepository.checkIn`, `CrmRepository.visitsFor`.

- [ ] **Step 1: Write failing tests**: `canSave` true in CONFIRM, false in SAVING/LOCATING/IDLE/DONE; `failed` returns to IDLE with the message and keeps a prior draft; `withNote` keeps coordinates; `saving` then `saved` ends in DONE.
- [ ] **Step 2: Run** `--tests "com.example.CheckInStateTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the state, a "Check in here" button on lead and deal detail (not contacts), a runtime permission request, the confirm sheet (coordinates, accuracy with a warning when `accuracyWarning`, note field, Save), and a "Visits" list on the detail screen (who, when, note, tap opens the map link). On failure keep the fix and note so Retry does not re-locate.
- [ ] **Step 4: Run** the test, the full suite, `assembleDebug`. Expected: PASS.
- [ ] **Step 5: Verify on the phone**: permission prompt, locating, sheet, denied-permission message, location-off message. Saving to the live CRM is left for the user to try.
- [ ] **Step 6: Commit** `feat(visits): check in from a lead or deal`.

### Task 5: Visits screen and route planning

**Files:** Create `app/src/main/java/com/example/ui/viewmodel/VisitsViewModel.kt`, `ui/screens/VisitsScreen.kt`; Modify `ui/navigation/AppDestinations.kt` (`AppRoute.Visits`), `MainActivity.kt`, `ui/screens/HomeScreen.kt` (entry in the header next to the dashboard icon); Test `app/src/test/java/com/example/VisitsSelectionTest.kt`

**Interfaces:**
- Produces: `data class VisitsState(val visits: List<Visit>, val selected: Set<String>, val loading: Boolean, val error: String?)` with pure `toggle(name)` and `selectedVisits()`.
- Consumes: `recentVisits`, `routeUrl`, `currentFix`.

- [ ] **Step 1: Write failing tests**: `toggle` adds then removes; `selectedVisits` keeps list order; selection survives a reload for names still present.
- [ ] **Step 2: Run** `--tests "com.example.VisitsSelectionTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the state, view model and screen: list grouped by day, tap row to select, "Plan route" opens the Maps URL from `routeUrl` (origin = a fresh fix when permitted, else Maps uses the device position), and a line "Using 9 of 12 stops" when `skipped > 0`. Empty state and offline error with Retry.
- [ ] **Step 4: Run** the test, the full suite, `assembleDebug`. Expected: PASS.
- [ ] **Step 5: Verify on the phone**: screen opens, empty state, no crash offline.
- [ ] **Step 6: Commit** `feat(visits): visits list and route planning`.
