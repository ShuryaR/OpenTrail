# Follow-ups List, New vs Follow-up Calls, and CRM Lead Statuses Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (native). Steps use checkbox syntax.

**Goal (issue #5):** (1) list the day's follow-up calls in the app, (2) split the day's call total into follow-ups and new calls, (3) make the wrap-up sheet's call disposition the CRM's own lead statuses.

**Architecture:** Pure rules first (status options, outcome mapping, task and call classification), each unit-tested; then the repository reads the CRM's status list; then the wrap-up sheet, the Tasks tab, the Home goal strip and the dashboard use them. No Room schema change (version stays 1).

**Tech Stack:** Kotlin, Compose, Room (unchanged), Retrofit (existing `listResources`).

**Spec:** [issue #5](https://github.com/ShuryaR/OpenTrail/issues/5) plus the live-CRM facts below.

## What the live CRM shows (read 2026-12-10)

- **CRM Lead Status** (name, position, type): New 1 Open; Attempting Contact 2 Open; Maybe - ICP Less Indent 2 Open; Connected 3 Ongoing; Nurture 4 On Hold; Qualified 5 Won; Disqualified 6 Lost; Not Connected 7 Open; Warm 8 Ongoing.
- **CRM Deal Status:** Meeting to Book, Discovery Done, Demo / Process Audit, Proposal Sent, Negotiation, Ready to Close, Won, Stalled, Lost.
- **CRM Task:** title, priority, start_date, due_date (Datetime), assigned_to, status (Backlog, Todo, In Progress, Done, Canceled), reference_doctype/docname. Agents also type their own task titles: "CB", "WM", "mail", "next mail", "1/3 CB", "Call back"; the app writes "Follow-up Call: <name>".
- **CRM Call Log:** has no follow-up field and no disposition field.
- **Bug found:** the wrap-up sheet today suggests the lead statuses "Contacted" and "Unqualified" (`PostCallNoteSheet.kt`), which do not exist in this CRM (it has Connected and Disqualified), so those status updates are probably refused by the CRM.
- **Data oddity:** task 15359 is due 2028-12-11, probably a typo for 2026, so it would never show as due.

## Decisions (my calls, change any of them)

1. **A follow-up call** is a call to a number whose lead, deal or contact had an earlier call logged. A new call is the first call to that number. This needs no task data and no CRM change; it can only see as far back as the loaded history (62 days on the dashboard, the local cache on the phone).
2. **The follow-up list** is every open task (Backlog, Todo, In Progress) due today or earlier, split into "Calls" (titles like CB, call back, callback, follow-up call, call, FU) and "Other" (mail, WM, anything else). Overdue ones are marked.
3. **Wrap-up chips** are the CRM lead statuses, read from the CRM so renames follow, in the CRM's own order, without "New". Picking one is both the call's outcome and the lead's new status (applied for leads; the existing "apply" switch stays so an agent can opt out). For deals and unknown numbers no status is changed.
4. **The dashboard keeps its six outcome groups**; CRM statuses map into them (table in Task 1), so the dashboard needs no redesign and old notes titled with the old labels still count.

## Global Constraints

- minSdk 24, no `java.time` in main code; Room stays version 1.
- Existing call logs and notes keep working: old outcome labels (Interested, Callback Later, Busy, Not Interested, Junk) still map to the dashboard groups.
- The status list falls back to the built-in list above when the CRM cannot be reached.
- Commits end with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Review Focus

- A status renamed or added in the CRM: chips follow it; an unknown status maps to "No outcome logged" without crashing. (Task 1, 2)
- Offline wrap-up: the chosen status is saved locally and sent later, never lost. (Task 3)
- A call to a number with no lead: no status is applied. (Task 3)
- Tasks with no due date, due in the far future, or already done: never listed as due today. (Task 4)
- First call to a number is "new" even when a task exists for it. (Task 5)
- Midnight and time zone: "today" uses the phone's day, matching the goal strip. (Task 4, 5)

---

### Task 1: Status options and outcome mapping

**Files:** Modify `app/src/main/java/com/example/dashboard/Outcome.kt`; Create `app/src/main/java/com/example/dashboard/LeadStatuses.kt`; Test `app/src/test/java/com/example/LeadStatusesTest.kt`, extend `OutcomeTest`.

**Interfaces:**
- Produces: `data class LeadStatusOption(val name: String, val position: Int, val type: String)`
- Produces: `val BUILT_IN_LEAD_STATUSES: List<LeadStatusOption>` (the nine above)
- Produces: `fun callStatusOptions(all: List<LeadStatusOption>): List<LeadStatusOption>` — sorted by position then name, without `New`.
- Produces: `fun outcomeForStatus(name: String?): Outcome` — Connected → CONNECTED; Warm, Qualified → INTERESTED; Nurture → CALLBACK_LATER; Attempting Contact, Not Connected → BUSY; Disqualified, Maybe - ICP Less Indent → NOT_INTERESTED; New or unknown → NONE (case-insensitive).
- Changes: `Outcome.fromLabel` and `outcomeOf` also accept CRM status names through `outcomeForStatus`, so a note titled `Warm` counts as Interested while the old labels still work.

- [ ] **Step 1: Write failing tests**: `callStatusOptions` drops New and orders by position; every built-in status maps as listed; unknown status → NONE; case-insensitive; `outcomeOf(null, "[Warm] asked for demo")` → INTERESTED; `outcomeOf("Not Connected", null)` → BUSY; old `[Junk]` still JUNK.
- [ ] **Step 2: Run** `--tests "com.example.LeadStatusesTest" --tests "com.example.OutcomeTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the options, the mapping, and the `fromLabel` extension.
- [ ] **Step 4: Run** the tests and the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(statuses): CRM lead status options and outcome mapping`.

### Task 2: Read the statuses from the CRM

**Files:** Modify `app/src/main/java/com/example/data/repository/CrmRepository.kt`; Test `app/src/test/java/com/example/LeadStatusRowsTest.kt`

**Interfaces:**
- Consumes: Task 1.
- Produces: `internal fun leadStatusFromRow(row: Map<String, Any?>): LeadStatusOption?` (null without a name; position defaults to 99).
- Produces: `suspend fun CrmRepository.leadStatusOptions(): List<LeadStatusOption>` — fetches `CRM Lead Status` (fields name, position, type; order by position), keeps the last good list in memory and in shared preferences, returns the cached list when offline and `BUILT_IN_LEAD_STATUSES` when nothing was ever fetched. Called once per sync.

- [ ] **Step 1: Write failing tests** for `leadStatusFromRow` (full row; missing position → 99; blank name → null; numeric position given as Double or String).
- [ ] **Step 2: Run** `--tests "com.example.LeadStatusRowsTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the parser and the fetch-with-cache.
- [ ] **Step 4: Run** the test and the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(statuses): read lead statuses from the CRM`.

### Task 3: Wrap-up sheet uses the lead statuses

**Files:** Modify `app/src/main/java/com/example/ui/components/PostCallNoteSheet.kt`, `ui/viewmodel/PipelineViewModel.kt`, `ui/screens/HomeScreen.kt`; Test `app/src/test/java/com/example/WrapUpStatusTest.kt`

**Interfaces:**
- Consumes: `callStatusOptions`, `outcomeForStatus`, `leadStatusOptions`.
- Produces: pure `fun wrapUpStatusChange(selected: String?, hasLead: Boolean, currentStatus: String?, apply: Boolean): String?` — the lead status to send, or null (no selection, no lead, already that status, or the switch is off).
- Changes: the chips come from `callStatusOptions(...)`; the chosen chip name is stored as the call's disposition (the note title), so the dashboard reads it back with `outcomeForStatus`; the "Contacted"/"Unqualified" suggestion code is removed.

- [ ] **Step 1: Write failing tests** for `wrapUpStatusChange`: no lead → null; same status as now → null; switch off → null; "Connected" on a "New" lead → "Connected"; null selection → null.
- [ ] **Step 2: Run** `--tests "com.example.WrapUpStatusTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the function and wire the sheet and view model; an offline status change is kept with the call and sent on the next sync as today's wrap-up already does for notes.
- [ ] **Step 4: Run** the test, the full suite, `assembleDebug`. Expected: PASS.
- [ ] **Step 5: Verify on the phone**: chips match the CRM list, picking Connected updates the lead in the CRM, no chip for New.
- [ ] **Step 6: Commit** `feat(statuses): wrap-up disposition is the CRM lead status`.

### Task 4: Follow-up tasks due today

**Files:** Create `app/src/main/java/com/example/tasks/FollowUps.kt`; Modify `ui/screens/PipelineTabContents.kt` (Tasks tab), `ui/viewmodel/PipelineViewModel.kt`; Test `app/src/test/java/com/example/FollowUpsTest.kt`

**Interfaces:**
- Produces: `enum class TaskKind { CALL, OTHER }`, `fun taskKind(title: String): TaskKind` (case-insensitive: cb, call back, callback, follow-up call, followup call, call, fu, with an optional leading "1/3" style counter → CALL; mail, wm, whatsapp, anything else → OTHER).
- Produces: `data class DueToday(val calls: List<TaskEntity>, val other: List<TaskEntity>, val overdue: Int)` and `fun dueToday(tasks: List<TaskEntity>, nowMs: Long, zone: TimeZone): DueToday` — open tasks (not Done or Canceled) due on the local day of `nowMs` or earlier, sorted by due time; tasks without a due date or after today are left out; `overdue` counts those before today.
- Changes: the Tasks tab gets a top "Today" section (Calls, then Other) with an overdue badge, above the existing list.

- [ ] **Step 1: Write failing tests**: titles from the live CRM ("CB", "1/3 CB", "Call back", "Follow-up Call: Anu", "WM", "mail", "next mail") classify as above; `dueToday` keeps due today and overdue, drops done, canceled, no-date and tomorrow; a task due 23:59 today still counts; a task due 2028 does not; the zone changes the day boundary.
- [ ] **Step 2: Run** `--tests "com.example.FollowUpsTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the rules and the Today section.
- [ ] **Step 4: Run** the test, the full suite, `assembleDebug`. Expected: PASS.
- [ ] **Step 5: Verify on the phone**: the Today section matches the CRM's tasks due today for the signed-in user.
- [ ] **Step 6: Commit** `feat(followups): list today's follow-up tasks`.

### Task 5: New vs follow-up calls

**Files:** Create `app/src/main/java/com/example/dashboard/CallKinds.kt`; Modify `ui/components/DailyMomentumCard.kt` (Home goal strip), `dashboard/Aggregator.kt`, `ui/components/dashboard/DashboardParts.kt`; Test `app/src/test/java/com/example/CallKindsTest.kt`

**Interfaces:**
- Produces: `data class CallKindCounts(val newCalls: Int, val followUps: Int)` and `fun classifyCalls(calls: List<DashCall>, windowStartMs: Long, windowEndMs: Long): CallKindCounts` — within the window, a call is a follow-up when an earlier call (in `calls`, by phone number last 10 digits, else by lead/deal link) exists before it; otherwise new.
- Changes: `PeriodStats` gains `newCalls` and `followUps`; the Home strip shows "15/50 · 4 follow-ups, 11 new"; the dashboard's call card shows the same split for the chosen period and for the previous period.

- [ ] **Step 1: Write failing tests**: first call to a number is new; second call (same day or later) is follow-up; same number written two ways (+91 98765 43210, 9876543210) counts as one; a call before the window makes a call inside it a follow-up; calls with no number fall back to the record link and, without either, count as new; outgoing and incoming both count.
- [ ] **Step 2: Run** `--tests "com.example.CallKindsTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** the rule, extend `aggregate`, and show the split. Note on screen "based on the last 62 days" for the dashboard.
- [ ] **Step 4: Run** the test, the full suite, `assembleDebug`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(followups): split calls into new and follow-up`.

### Task 6: Release prep

- [ ] **Step 1:** Run the full suite and `assembleDebug`; run a final whole-branch review; fix Critical and Important findings test-first.
- [ ] **Step 2:** Ledger the deferred minors; comment on issue #5 with what shipped and what was assumed (the three definitions above). Release only on the user's word.

## Open questions for you

1. Is "first call to that number = new, any later call = follow-up" the right meaning? The alternative is "a call made because a follow-up task was due" (needs agents to keep task titles consistent).
2. Should calls on a deal also change the deal's status? This plan changes lead status only.
3. Task 15359 is due 2028-12-11; do you want the app to flag due dates more than a year ahead as probably mistyped?
