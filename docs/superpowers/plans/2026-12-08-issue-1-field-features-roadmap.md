# Issue #1 — field features roadmap

Covers the four open parts of GitHub issue #1 (the WhatsApp button is done on `feature/whatsapp-button`).
This is a roadmap, not a task-by-task build plan: each feature gets its own short design and TDD plan
after the open decisions below are answered.

## What exists today (checked 2026-12-08)

- `CallerIdOverlayService` already shows a floating banner on a ringing call (plain Android views, 45 s
  auto-dismiss, heads-up notification fallback). `CallStateReceiver` starts it with name, company, stage and
  last note from `CrmRepository.matchPhoneToCrm` (lead, then deal, then contact, by last 10 digits).
- The app can attach files to the CRM already (`api/method/upload_file` for recordings). The live CRM allows
  files on `CRM Lead`; `CRM Lead` has `image` and `organization_logo` but no card, location or visit field.
- `Address` is readable on the CRM; no Geolocation custom field exists. `FCRM Note` takes title, content and
  a reference to a lead or deal (the app now saves wrap-up notes there).
- Frappe's real-time channel (socket.io) answers on the CRM, but there is no Firebase project: no
  `google-services.json`, and the Firebase, CameraX and location dependencies are commented out in
  `app/build.gradle.kts`.

## Order and why

| # | Feature | Size | Needs from you / the CRM | Why this position |
|---|---------|------|--------------------------|-------------------|
| 1 | Incoming-call screen redesign | S–M | Nothing new | Extends code that exists; no new permission or server work. |
| 2 | Visiting-card scan → lead | M | Nothing on the CRM | New camera + text-reading dependency, but only existing CRM calls. |
| 3 | Location check-in + route planning | M–L | Decision A or B below | Needs a place in the CRM to store visits. |
| 4 | Click-to-call from desktop | L | Firebase project + a server-side sender + a desktop trigger | Biggest, and depends on things outside this repo. |

Each feature ships as its own branch and release. Shared pieces built once, in feature 2: a
`RecordImageUpload` helper (photo → CRM File on a lead) and a "camera/location" step in the permission wizard.

## 1. Incoming-call screen (Truecaller-style)

**Goal:** when a call rings, show who it is and what to do about it, from CRM data.

- **Shows (known number):** avatar initials, name, company, lead status or deal stage, deal value, last call
  (when, how long, outcome), last note (one line), next follow-up task, owner.
- **Shows (unknown number):** "New number", number, and a "Create lead" button (reuses `createLeadFromCall`).
- **Actions:** Open record, Dismiss, Create lead. Never an Answer/Decline button (Android reserves that).
- **Data:** extend `CrmMatch` with `dealValue`, `lastCallAt`, `lastCallOutcome`, `nextTaskTitle`, `ownerName`,
  all read from the local Room cache so the banner appears instantly and works offline.
- **How:** keep the view-based overlay (a Compose view inside a service needs lifecycle workarounds that
  are fragile on some phones). Split layout building from data into a pure `CallerCardModel` so the content
  rules (what to show for each case, truncation, missing data) are unit-tested.
- **Permissions:** unchanged ("Display over other apps" already requested). Fallback notification stays.
- **Risks:** OEM overlay restrictions (OPPO/Samsung can block it until the user allows it); showing during
  an ongoing call. Test on the Samsung and OPPO phones.
- **Done when:** known, unknown, overlay-denied and no-data cases are each shown correctly on a real ring.

## 2. Visiting-card scan

**Goal:** photograph a card, then create a lead or attach the card to an existing one.

- **Flow:** FAB menu "Scan card" → system camera (no camera permission needed with the capture intent) →
  text recognised on the phone → editable form (name, company, title, phone(s), email, website) →
  "Create lead" or "Add to existing lead" (search, with the phone-match suggested first) → image uploaded
  as a private File on that lead.
- **Text reading:** ML Kit text recognition, bundled model (works offline, no Play-Services download,
  adds about 4 MB to the APK). Parsing is a pure `CardParser` (regex and line heuristics for phones,
  email, website, then name/company/title by position); unit-tested on a set of sample card texts.
- **CRM calls:** create `CRM Lead` (first_name, last_name, mobile_no, email, organization, job_title,
  website, source) through the existing create path; duplicate check by last 10 digits before creating;
  `upload_file` with `attached_to_doctype=CRM Lead`.
- **Risks:** misread names/numbers (hence the editable form, never auto-save); two-sided cards (allow a
  second photo); cards with several phone numbers (pick one for `mobile_no`, put the rest in a note).
- **Done when:** a real card creates a correct lead with the image visible in the CRM; an existing lead
  gets the card without a duplicate.

## 3. Location check-in and route planning

**Goal:** record where a visit happened so colleagues can see it, and plan a route through several visits.

- **Check-in:** a "Check in here" button on lead and deal detail. Takes the phone's location (foreground
  only, `ACCESS_FINE_LOCATION`, no background tracking), shows a confirm sheet (place, accuracy, optional
  note), then saves.
- **Storage — decision needed:**
  - **A. No CRM change:** save an `FCRM Note` titled `Visit` whose content holds the Google Maps link and
    coordinates. Shows in the CRM timeline today; harder to query or map later.
  - **B. A `Customer Visit` document type** (fields: lead/deal link, user, latitude, longitude, accuracy,
    visited at, note, photo) created once in the CRM by an admin, about ten minutes in the UI. Clean to
    query, report on, and show on a map.
  - The app talks to a `VisitRepository` interface, so A can be replaced by B later without UI changes.
- **Others see it:** the record screen lists visits (who, when, "Open in Maps").
- **Route planning:** "Plan route" on a list of selected leads that have a visit or address; order by
  nearest-first from the current position (pure `RouteOrder`, unit-tested) and open Google Maps with the
  stops (the maps link takes about 9 waypoints, so longer lists are split).
- **Dependency:** `play-services-location` for good fixes, or the platform `LocationManager` with no new
  dependency. Recommendation: platform `LocationManager` first; revisit if accuracy complaints appear.
- **Risks:** location permission denials; GPS indoors; privacy (agents' locations are only saved on an
  explicit check-in, never in the background).
- **Done when:** a check-in appears on the record for another user, and a 4-stop route opens in Maps.

## 4. Click-to-call from desktop

**Goal:** choose a number on the desktop CRM and have your signed-in phone dial it.

This needs three parts, only one of which lives in this app:

1. **Phone side (this app):** receive a "dial this number" message and show a notification with a Call
   button (Android blocks dialling from the background without a tap). Needs Firebase Cloud Messaging:
   a Firebase project, `google-services.json`, the FCM dependency, and a device-token registration step
   after login.
2. **Server side (outside this repo):** something that, on a dial request for user X, sends an FCM message
   to X's registered phones. Needs an FCM service-account key kept on a server. Options: a small custom
   Frappe app, or a small separate service the CRM calls.
3. **Desktop trigger:** an action on a phone number in the browser. Options: a small Chrome extension
   (right-click a number → "Call on my phone"), or a custom button in the CRM page if the CRM version
   allows custom scripts.

- **Why not the CRM's real-time channel:** it works only while the app keeps a connection open, which
  Android and the OEM battery managers kill in the background. FCM is the standard answer.
- **Token storage:** a `Device Token` document type (user, token, phone label) or a field on the user.
- **Risks:** this is the only feature that depends on infrastructure you must own and run; a lost or
  leaked FCM key lets someone send messages to your agents' phones.
- **Done when:** a number chosen in desktop Chrome rings a notification on the signed-in phone within a
  few seconds, and tapping it opens the dialler with the number.

## Decisions (2026-12-08)

1. **Location storage: B.** A `Customer Visit` document type is created once in the CRM by an admin;
   the app writes and reads it through a `VisitRepository`.
2. **Click-to-call (feature 4): on hold.** No Firebase or server work until asked.
3. **Order:** 1 (call screen), then 2 (card scan), then 3 (location).
4. **Card scanning:** ML Kit bundled text recognition approved.

## Not in this roadmap

- Releasing, pushing, the Play Store split (issue #2), and the dashboard follow-ups.
