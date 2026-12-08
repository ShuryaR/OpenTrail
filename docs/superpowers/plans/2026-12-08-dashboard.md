# Dashboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Dashboard screen where each agent sees their own calling results for Today / This week / This month against the previous period, and a manager also sees every agent.

**Architecture:** Pure Kotlin code in a new `com.example.dashboard` package (outcome parsing, period maths, aggregation) is unit-tested first. A repository function fetches ~62 days of CRM `CRM Call Log`, `CRM Lead` and `CRM Deal` rows and maps them to the aggregator's inputs. A ViewModel holds the period, the Me/Team switch and the loaded snapshot. A Compose screen renders it. No Room schema change and no CRM change.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Retrofit/Moshi, Room (read only), JUnit unit tests in `app/src/test/java/com/example/`.

**Spec:** `docs/superpowers/specs/2026-12-08-dashboard-design.md`

## Global Constraints

- Periods: Today, This week (Monday start), This month (calendar), in the device's local time zone.
- Comparison is against the same elapsed point of the previous period (yesterday, last week, last month).
- Conversation = the existing `CallLogEntity.isConversation()` rule: `durationSeconds >= MIN_CONVERSATION_SECONDS` (10) or disposition "Connected". Daily goal comes from `SecureCredentialStore.DEFAULT_DAILY_GOAL` (50) / the user's setting.
- Outcomes: Connected, Interested, Callback Later, Busy, Not Interested, Junk, plus "No outcome logged" shown as its own category, never hidden.
- Outcome of a CRM call is read from the `[Disposition]` prefix of its `note`.
- Attribution: call logs by `caller` (outgoing) or `receiver` (incoming), falling back to `owner`; leads by `lead_owner`; deals by `deal_owner`.
- Manager = role "Sales Manager" or "System Manager". Role lookup failure means agent view.
- No CRM server script, permission change, new CRM field, or back-fill.
- Layout must use `LocalDimens`; touch targets at least 48dp; counts must be readable as text, not colour only.
- Commit messages carry no Claude authorship line (user's standing instruction).

## Review Focus

- Sunday "now": the week must start on the previous Monday, not the next one. (Task 2)
- Day 31 of a month compared with a shorter previous month: the comparison point must clamp, not overflow. (Task 2)
- Previous-period value of zero: the change shows as "new"/no change, never a divide by zero or "Infinity%". (Task 3)
- A call fetched both as caller and as receiver (or an agent calling a colleague): counted once per agent, not twice for the same agent. (Task 3)
- A call row with blank `caller`, `receiver` and `owner`: grouped under "Unassigned", never crashes or vanishes from totals. (Task 3)
- Note with no prefix, a malformed prefix (`[Connected`), or an unknown prefix: "No outcome logged". (Task 1)
- Manager's team fetch fails: show own numbers with a visible message. (Task 5)

---

### Task 1: Outcome type, parsing, and two new wrap-up chips

**Files:**
- Create: `app/src/main/java/com/example/dashboard/Outcome.kt`
- Modify: `app/src/main/java/com/example/ui/components/PostCallNoteSheet.kt` (the `CALL_DISPOSITIONS` list at line 66)
- Test: `app/src/test/java/com/example/OutcomeTest.kt`

**Interfaces:**
- Produces: `enum class Outcome(val label: String)` with entries `CONNECTED("Connected")`, `INTERESTED("Interested")`, `CALLBACK_LATER("Callback Later")`, `BUSY("Busy")`, `NOT_INTERESTED("Not Interested")`, `JUNK("Junk")`, `NONE("No outcome logged")`.
- Produces: `fun outcomeOf(disposition: String?, note: String?): Outcome` — uses `disposition` when it matches a label (case-insensitive), otherwise the `[Label]` prefix of `note`, otherwise `Outcome.NONE`.

- [ ] **Step 1: Write the failing tests** in `OutcomeTest`: `prefix_in_note_is_read` (`outcomeOf(null, "[Interested] wants demo")` is `INTERESTED`), `disposition_field_wins_over_note`, `case_insensitive`, `no_prefix_is_none`, `unclosed_bracket_is_none` (`"[Connected"`), `unknown_prefix_is_none` (`"[Maybe] x"`), `null_and_blank_are_none`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "com.example.OutcomeTest"` (use `gradle` if there is no wrapper). Expected: FAIL, `Outcome` not defined.
- [ ] **Step 3: Implement** `Outcome` and `outcomeOf` in `Outcome.kt`.
- [ ] **Step 4: Run the same command.** Expected: PASS.
- [ ] **Step 5: Add "Interested" and "Junk"** to `CALL_DISPOSITIONS` in `PostCallNoteSheet.kt`, using the `Outcome` labels as the single source (derive the list from `Outcome.entries` minus `NONE`, keeping the sheet's existing order for the first four). Do not change the lead-status suggestion logic. Build with `gradle :app:compileDebugKotlin`; expected: success.
- [ ] **Step 6: Commit** `feat(dashboard): outcome parsing and Interested/Junk wrap-up chips`.

### Task 2: Periods and comparison ranges

**Files:**
- Create: `app/src/main/java/com/example/dashboard/Periods.kt`
- Test: `app/src/test/java/com/example/PeriodsTest.kt`

**Interfaces:**
- Produces: `enum class DashboardPeriod(val label: String) { TODAY("Today"), WEEK("This week"), MONTH("This month") }`.
- Produces: `data class MillisRange(val startMs: Long, val endMs: Long)` (end exclusive; `contains(ms)`).
- Produces: `data class PeriodWindows(val current: MillisRange, val previous: MillisRange)`.
- Produces: `fun periodWindows(period: DashboardPeriod, nowMs: Long, zone: java.time.ZoneId = ZoneId.systemDefault()): PeriodWindows` — `current` runs from the period start to `nowMs`; `previous` is the previous period's start to the same elapsed offset, clamped to the previous period's end.

- [ ] **Step 1: Write failing tests** with fixed `ZoneId.of("Asia/Kolkata")`: `today_vs_yesterday_same_time` (now 2026-12-08 15:00 → previous is 2026-12-07 00:00–15:00), `week_starts_monday` (Wed 2026-12-09), `sunday_belongs_to_week_ending_that_sunday` (Sun 2026-12-13 starts 2026-12-07), `month_start_and_previous_same_day`, `day_31_clamps_to_previous_month_end` (now 2026-03-31 10:00: previous ends at the end of Feb, not into March), `first_instant_of_period_has_empty_current` edge (now equals period start).
- [ ] **Step 2: Run** `--tests "com.example.PeriodsTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** with `java.time` (`LocalDate`, `DayOfWeek.MONDAY`, `YearMonth`). Check `minSdk` supports `java.time` (desugaring or API 26+); if not, enable core library desugaring in `app/build.gradle.kts`.
- [ ] **Step 4: Run.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(dashboard): period windows with same-point comparison`.

### Task 3: Aggregator

**Files:**
- Create: `app/src/main/java/com/example/dashboard/Aggregator.kt`
- Test: `app/src/test/java/com/example/DashboardAggregatorTest.kt`

**Interfaces:**
- Consumes: `Outcome`, `outcomeOf` (Task 1); `MillisRange`, `PeriodWindows` (Task 2); `MIN_CONVERSATION_SECONDS` from `data/local/Entities.kt`.
- Produces: `data class DashCall(val id: String, val agent: String, val timestampMs: Long, val outgoing: Boolean, val missed: Boolean, val durationSeconds: Int, val status: String, val outcome: Outcome)` — `agent` is the attributed Frappe user id, `""` for unassigned.
- Produces: `data class DashRecord(val agent: String, val createdMs: Long)` (used for leads and deals).
- Produces: `data class PeriodStats(val callsMade: Int, val pickedUp: Int, val notAnswered: Int, val conversations: Int, val talkSeconds: Long, val outcomes: Map<Outcome, Int>, val leads: Int, val deals: Int)`; `fun PeriodStats.talkHours(): Double`.
- Produces: `data class AgentStats(val agent: String, val current: PeriodStats, val previous: PeriodStats)`.
- Produces: `fun aggregate(calls: List<DashCall>, leads: List<DashRecord>, deals: List<DashRecord>, windows: PeriodWindows): List<AgentStats>` — one entry per agent seen in any input, sorted by `current.conversations` descending, then name; blank agent shown as `"Unassigned"` is a display concern, the id stays `""`.
- Produces: `fun changeLabel(current: Int, previous: Int): String` — `"+3"`, `"-2"`, `"0"`, and `"new"` when previous is 0 and current > 0.
- Rules: `callsMade` counts outgoing calls (missed incoming are not "made"); `pickedUp` = outgoing calls with `status` not "No Answer"/"Busy" and `durationSeconds > 0`; `notAnswered` = `callsMade - pickedUp`; a conversation = `!missed && (durationSeconds >= MIN_CONVERSATION_SECONDS || outcome == CONNECTED)`; calls are de-duplicated by `id` before counting.

- [ ] **Step 1: Write failing tests**: `counts_made_picked_not_answered`, `missed_incoming_not_counted_as_made`, `conversation_rule_matches_isConversation` (9 s and no outcome is not one; 9 s with CONNECTED is), `talk_seconds_sum_and_hours`, `outcomes_counted_with_none_bucket`, `window_boundaries` (call at `startMs` included, at `endMs` excluded; previous window counted separately), `duplicate_ids_counted_once`, `blank_agent_is_grouped_not_dropped`, `leads_and_deals_per_agent`, `change_label_zero_previous` (`changeLabel(5,0) == "new"`, `changeLabel(0,0) == "0"`), `sorted_by_conversations_desc`.
- [ ] **Step 2: Run** `--tests "com.example.DashboardAggregatorTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the types and `aggregate` as one pass per input list, grouping by `agent`.
- [ ] **Step 4: Run.** Expected: PASS (together with Tasks 1–2: `--tests "com.example.*Test"` on the three new classes).
- [ ] **Step 5: Commit** `feat(dashboard): aggregate calls, leads and deals per agent`.

### Task 4: Fetching CRM data and roles

**Files:**
- Modify: `app/src/main/java/com/example/data/remote/FrappeApiService.kt` (add `getRoles`)
- Modify: `app/src/main/java/com/example/data/repository/CrmRepository.kt` (add dashboard fetch; companion `dashboardFilters`)
- Test: `app/src/test/java/com/example/DashboardFiltersTest.kt`

**Interfaces:**
- Consumes: `DashCall`, `DashRecord`, `Outcome`/`outcomeOf` (Tasks 1, 3); existing `listAllPaged(service, doctype, orderBy, fallbackDoctype, fallbackOrderBy, filters)`, `ensureCsrfService`, `parseFrappeDate`, `RepoResult`.
- Produces: `data class DashboardData(val calls: List<DashCall>, val leads: List<DashRecord>, val deals: List<DashRecord>, val loadedAtMs: Long)`.
- Produces: `suspend fun CrmRepository.fetchDashboardData(sinceMs: Long, teamWide: Boolean): RepoResult<DashboardData>` — `teamWide = false` fetches only the signed-in user's calls (caller and receiver, via the existing `ownCallLogFilters`) and leads/deals owned by them; `true` fetches all agents' rows since `sinceMs`. Merges the signed-in agent's PENDING/FAILED/SYNCING local `call_logs` (use `callLogDao.getUploadQueue()` plus `SYNCING` rows) de-duplicated by `onebook-<id>-<timestamp>` id.
- Produces: `suspend fun CrmRepository.fetchIsManager(): Boolean` — calls `getRoles`; returns true for "Sales Manager" or "System Manager"; any failure returns false.
- Produces: `internal fun dashboardFilters(dateField: String, sinceDate: String, ownerField: String? = null, owner: String? = null): String` in the companion object (Frappe JSON filters, escaped like `ownCallLogFilters`).
- API: `@GET("api/method/frappe.core.doctype.user.user.get_roles") suspend fun getRoles(): Response<FrappeListEnvelopeOrMessage>` — use whichever existing envelope type decodes `{"message": [...]}`; confirm the endpoint against the live CRM before relying on it (see Task 7).

- [ ] **Step 1: Write failing tests** for `dashboardFilters`: with owner (`[["creation",">=","2026-10-07"],["lead_owner","=","a@b.com"]]` shape, order as chosen but both clauses present), without owner (only the date clause), and quote/backslash escaping in the owner value.
- [ ] **Step 2: Run** `--tests "com.example.DashboardFiltersTest"`. Expected: FAIL.
- [ ] **Step 3: Implement `dashboardFilters`**, then `getRoles`, `fetchIsManager`, and `fetchDashboardData`. Map rows with the same field names the sync already uses (`type`, `status`, `duration`, `creation`/`start_time`, `note`, `caller`, `receiver`, `owner`, `lead_owner`, `deal_owner`); `outgoing` = type not "Incoming"; `missed` = Incoming with status "No Answer"; attribution per the Global Constraints. Fetch calls, leads, deals in parallel with `coroutineScope`/`async`. If the team-wide call fetch returns null, return `RepoResult.Error`.
- [ ] **Step 4: Run** the filters test and the full unit suite `gradle :app:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(dashboard): fetch CRM calls, leads, deals and manager role`.

### Task 5: DashboardViewModel

**Files:**
- Create: `app/src/main/java/com/example/ui/viewmodel/DashboardViewModel.kt`
- Test: `app/src/test/java/com/example/DashboardViewModelTest.kt` (only if the existing ViewModels have tests that show a pattern; otherwise cover the pure helper below)

**Interfaces:**
- Consumes: `fetchDashboardData`, `fetchIsManager` (Task 4); `periodWindows`, `DashboardPeriod` (Task 2); `aggregate`, `AgentStats` (Task 3); the signed-in user id from the session (`session.loggedInUser`).
- Produces: `data class DashboardUiState(val period: DashboardPeriod, val showTeam: Boolean, val isManager: Boolean, val loading: Boolean, val error: String?, val lastUpdatedMs: Long?, val me: AgentStats?, val team: List<AgentStats>, val dailyGoal: Int)`.
- Produces: `class DashboardViewModel` with `val state: StateFlow<DashboardUiState>`, `fun selectPeriod(p: DashboardPeriod)`, `fun setShowTeam(team: Boolean)`, `fun refresh()`.
- Rules: on creation, fetch the role, then the data (`teamWide = isManager`). Changing the period re-aggregates already-loaded data without a refetch. If the team-wide fetch fails, fall back to the own-only fetch and set `error` to a short message. `showTeam` is only honoured when `isManager`.

- [ ] **Step 1: Extract the pure part** — `fun buildState(data: DashboardData, period: DashboardPeriod, me: String, nowMs: Long): Pair<AgentStats?, List<AgentStats>>` — and write failing tests: `me_is_the_matching_agent`, `me_is_zero_stats_when_absent` (agent with no calls sees zeros, not null crash), `team_sorted_by_conversations`.
- [ ] **Step 2: Run** the test. Expected: FAIL.
- [ ] **Step 3: Implement** `buildState` and the ViewModel following the pattern of `PipelineViewModel` (constructor/factory, `viewModelScope`).
- [ ] **Step 4: Run** the test and `gradle :app:compileDebugKotlin`. Expected: PASS and success.
- [ ] **Step 5: Commit** `feat(dashboard): view model with period and team state`.

### Task 6: Dashboard screen, navigation and entry points

**Files:**
- Create: `app/src/main/java/com/example/ui/screens/DashboardScreen.kt`
- Create: `app/src/main/java/com/example/ui/components/dashboard/` — `PeriodChips.kt`, `GoalRing.kt`, `FunnelCard.kt`, `OutcomesBar.kt`, `TeamTable.kt` (one composable each)
- Modify: `app/src/main/java/com/example/ui/navigation/AppDestinations.kt` (add `@Serializable data object Dashboard : AppRoute`)
- Modify: `app/src/main/java/com/example/MainActivity.kt` (NavHost destination near line 103)
- Modify: `app/src/main/java/com/example/ui/screens/HomeScreen.kt` and `ui/components/DailyMomentumCard.kt` (tap on the goal strip, and a header icon, call `onOpenDashboard`)

**Interfaces:**
- Consumes: `DashboardViewModel`, `DashboardUiState`, `Outcome`, `changeLabel` (Tasks 1, 3, 5); `LocalDimens`.
- Produces: `@Composable fun DashboardScreen(onBack: () -> Unit, viewModel: DashboardViewModel)`; `DailyMomentumCard` gains `onOpenDashboard: () -> Unit`.

- [ ] **Step 1: Build the pieces in this order, compiling after each**: period chips (Today/This week/This month); goal ring with "N of 50 conversations" as text; funnel rows (Calls made → Picked up → Conversations → Interested → Leads → Deals) each showing the count and `changeLabel` vs previous; outcomes bar plus a text list with counts, "No outcome logged" last; talk time ("2.4 h"); team table (agent display name = local part of the email, calls, conversations, interested, leads, deals; rows at least 48dp; tapping a row shows that agent's detail in place of "Me"); "Me | Team" switch shown only when `isManager`; loading skeleton (reuse `SkeletonList`), error banner with Retry, "Updated <time>" label, pull-to-refresh.
- [ ] **Step 2: Add semantics** — each funnel row and ring has a `contentDescription` reading its full sentence (for example "Conversations 32 of 50, up 5 from last week") so TalkBack reads it without colour.
- [ ] **Step 3: Wire navigation** — route, `NavHost` destination, back arrow, goal-strip tap and a header icon on Home.
- [ ] **Step 4: Verify** `gradle :app:assembleDebug` succeeds and `gradle :app:testDebugUnitTest` passes.
- [ ] **Step 5: Commit** `feat(dashboard): dashboard screen and navigation`.

### Task 7: Verify on the live CRM and a real phone

**Files:** none (fix anything found in the files above).

- [ ] **Step 1: Confirm the roles endpoint and fields** with the admin login (Chrome/curl, read-only): `get_roles` response shape; that `CRM Lead` has `lead_owner` and `CRM Deal` has `deal_owner`; that a wrapped-up call's `note` starts with `[Disposition]`. Fix `getRoles`, field names, or `outcomeOf` if any differ; add a test for each fix.
- [ ] **Step 2: Install the debug build** on the connected phone, open the Dashboard as an agent and as a manager account; compare each number against the CRM's Call Log list for the same filter. Record the share of "No outcome logged" calls and add it to GitHub issue #4.
- [ ] **Step 3: Check the layout** at default, 1.3 and 2.0 font scale on the small phone, and one TalkBack pass over the funnel.
- [ ] **Step 4: Run** `gradle :app:testDebugUnitTest :app:assembleRelease`-equivalent checks used by CI (`gradle :app:testDebugUnitTest :app:assembleDebug`). Expected: green.
- [ ] **Step 5: Do not tag or release** until the user asks.
