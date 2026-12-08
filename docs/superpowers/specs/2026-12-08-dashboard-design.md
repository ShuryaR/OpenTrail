# Dashboard ("Summary") — design

Status: draft for approval. Source: GitHub issue #3.

## Intent and why

Agents and the manager want to see how calling effort turns into results: how many contacts were
touched, how many picked up, how many said yes or no, and how many of those became leads and deals.
Each agent sees their own numbers. The manager also sees every agent. The 50-conversation daily
goal is the yardstick, and every figure is compared with the previous period so progress is visible.

## Goals

- Periods: Today, This week (Monday start), This month (calendar), each compared with the same
  point in the previous period (yesterday, last week, last month).
- Per agent, per period:
  - Calls made, picked up, not answered.
  - Conversations (the existing `isConversation()` rule) against the daily goal.
  - Outcomes: Connected, Interested, Callback Later, Busy, Not Interested, Junk, no outcome logged.
  - Talk time in hours.
  - Leads produced and deals created.
- Agent view: own numbers. Manager view: a "Me | Team" switch, with a team table (one row per
  agent, sortable) that opens an agent's detail.
- Works for the 4 current agents on the live CRM (`atom.onebook.app`) with no server change.

## Non-goals and anti-goals

- No CRM server script, no CRM permission changes, no new CRM fields.
- No back-filling or editing of existing call logs.
- No export, push alerts, or per-agent target setting.
- Anti-goal: an agent seeing the team screen by accident. Hiding it in the app is a courtesy, not
  security (the CRM already lets Sales Users read all call logs); say so in the UI copy and release notes.

## Constraints

- Android app: Kotlin, Compose, existing `Dimens` layout system, Room, Retrofit. Must stay legible
  on small phones and large font scales.
- The phone only stores the signed-in agent's own calls, so team numbers come from the CRM.
- The CRM `Call Log` has no disposition field. The wrap-up already writes `[Disposition] note` into
  the call's note, so outcomes for other agents are read from that prefix.
- Team data size is fine at 4 agents and a few hundred calls a month; revisit at roughly 20+ agents.

## Approaches considered

1. **Compute on the phone from raw CRM records — chosen.** No server change, ships with an app
   update. Heavier download for the manager as the team grows.
2. Server-side summary script on the CRM. Fast and lets the server enforce who sees what, but needs
   a script installed on the live CRM and breaks on CRMs without it. Possible later.
3. Frappe's built-in dashboards in a web view. No app code, but not native, not offline, no period
   comparison, and does not solve the missing outcomes.

## Decisions

- **Data source:** one aggregator reads CRM `Call Log`, `Lead` and `Deal` records for the last
  ~62 days (the current period plus the previous one), paged like the existing sync. The signed-in
  agent's not-yet-uploaded local calls are merged in, de-duplicated by call id. Own and team views
  use the same code, so the numbers always agree. Held in memory with a "last updated" label and
  pull-to-refresh; no Room schema change.
- **Attribution to an agent:** call logs by `caller` (outgoing) or `receiver` (incoming), falling
  back to `owner`; leads by `lead_owner`; deals by `deal_owner`.
- **Manager detection:** at login, ask Frappe for the user's roles. "Sales Manager" or "System
  Manager" means manager. Cached with the session; failure to find roles means agent view.
- **Picked up:** the call connected (status not "No Answer"/"Busy", or duration above zero).
  **Conversation:** unchanged `isConversation()` rule (10 seconds or marked Connected).
- **Comparison:** against the same elapsed point of the previous period, so "this week so far" is
  not measured against a full last week (my call; the user said "compared with last week").
- **Leads produced / deals:** leads and deals created in the period for that owner (my call;
  "won" deals can be added once agreed what counts).
- **Outcomes:** add "Interested" and "Junk" chips to the wrap-up. Existing four stay. Calls
  without a prefix count as "no outcome logged", shown separately and never hidden.
- **Placement:** tapping the daily-goal strip (and a header icon) opens a full-screen Dashboard.
  Not a sixth bottom tab (five already).
- **Look:** period chips at the top, a goal ring, a funnel (touched → picked up → conversation →
  interested → lead → deal), and an outcomes bar with plain-text counts as well as colour
  (accessibility). Team table rows are at least 48dp tall.
- **Testing:** the aggregator is a pure function with unit tests (period boundaries, week start,
  comparison point, outcome parsing, attribution fallback, de-duplication).

## Left to the builder

- Exact Frappe role endpoint and the filter syntax for 62-day queries; confirm against live data.
- Funnel and chart drawing (plain Compose canvas, no new dependency unless needed).
- Empty, loading and error states, including a manager whose team fetch fails (show own numbers).
- Whether the Dashboard entry sits in the goal strip only or also in the top bar.

## Open risk

Outcomes for older calls are missing, and for other agents' calls rely on the note prefix being
intact. The first look at live data may show many "no outcome logged" rows; that is expected.
