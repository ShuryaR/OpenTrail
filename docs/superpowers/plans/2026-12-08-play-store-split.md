# Play Store Split Plan (issue #2)

> **Status:** plan only, nothing built. Needs the decisions in section 2 before Phase 1 starts.
> **For agentic workers:** when approved, execute Phase 1 with superpowers:executing-plans. Phases 2 and 3 get their own detailed plans after Phase 1 ships.

**Goal:** Have a build of the app that can be listed on the Play Store (logging and CRM features), while the call recorder stays a separate sideloaded APK, the way SalesTrail ships a Play app plus a companion recorder.

**The request (issue #2):** "separate the application like SalesTrail: one in the Play Store that does the logging and everything else, and another APK that I install that does the recording."

## 1. Where the code stands

One Gradle module (`:app`), 74 Kotlin files, applicationId `com.aistudio.onebookdialer.k9m4px`, distributed only as a signed APK on GitHub Releases. The pieces Google restricts all live in a few files:

| Restricted area | Where it is today |
| --- | --- |
| Call recording through an Accessibility Service | `service/CallRecorderAccessibilityService.kt`, `service/RecorderWatchdogReceiver.kt`, accessibility steps in `PermissionWizardScreen.kt` and `util/PermissionHelper.kt` |
| Reading the phone's call history (`READ_CALL_LOG`) | `service/CallStateReceiver.kt`, `util/CallLogPicker.kt`, backlog in `PipelineViewModel`/`HomeScreen` |
| Placing calls directly (`CALL_PHONE`) | `util/SimManager.kt`, `util/PermissionHelper.kt`, detail and dialer screens |
| All-files access (`MANAGE_EXTERNAL_STORAGE`) for the phones' own recordings | `util/PermissionHelper.kt`, recording lookup in the repository |
| Everything else (CRM client, dashboard, caller card, card scan, visits, WhatsApp) | Plain features with no restricted permission, except the caller card, which needs `READ_PHONE_STATE` and the overlay permission |

**Not verified by me:** the current Play Console policy text. My understanding is that call-log and call-placing permissions are limited to the default phone app or to narrow approved exceptions, that Accessibility must not be used to record calls, and that all-files access needs a declaration most apps do not get. Phase 0 is to confirm this from Google's own pages before anything is built.

## 2. Decisions for you

1. **Is a Play listing realistic for the logging app?** The Play app can only log calls if Google approves the call-log declaration for a CRM use. If it is not approved, the Play app is a CRM client (leads, deals, dashboard, card scan, visits, WhatsApp) and call logging stays in the sideloaded app. Which do you want to aim for?
2. **Which package keeps today's id?** The 4 agents' phones update in place only if the package name and signing key stay the same. Recommendation: the sideloaded full app keeps `com.aistudio.onebookdialer.k9m4px`; the Play app gets a new id (for example `...k9m4px.play`) and Play App Signing.
3. **Recorder as a third APK or inside the full app?** SalesTrail's model is a separate recorder APK that talks to the logger. That is the largest piece of work. Recommendation: first ship the full app unchanged plus a Play flavor (Phase 1); extract the recorder only if you still want it after that.

## 3. Options

| | A. Build flavors in `:app` (`full` and `play`) | B. Modules: `:core`, `:app` (Play), `:recorder` (APK) |
| --- | --- | --- |
| Effort | Small to medium: move 5 to 8 files, add interfaces | Large: split a 1,500-line repository and 74 files, and add a way for two apps to talk |
| Agents' updates | Untouched | Recorder becomes a second install |
| Matches the SalesTrail model | Partly: the recorder stays inside the full app | Fully |
| Risk | Low | Medium: cross-app handoff of recordings and permissions |

**Recommendation:** A first (Phase 1), because it gives a Play-safe build quickly and builds the seams B needs. Then B, in Phases 2 and 3, only if you still want it.

## 4. Phases

### Phase 0: confirm the rules (no code, about an hour)
Read Google's current pages on sensitive permissions, Accessibility API use, all-files access, and what a listing needs (app signing, target API, data safety form, privacy policy URL). Write the findings into this document and let them settle decisions 1 and 3.

### Phase 1: a Play flavor beside the full app

**Files:** `app/build.gradle.kts`, new `app/src/full/` and `app/src/play/`, `.github/workflows/android-build.yml`, `docs/releasing.md`.

- [ ] **Task 1: Guard test first.** Add `scripts/check-play-manifest.sh`: builds `playRelease`'s merged manifest and fails if it contains any of `READ_CALL_LOG`, `CALL_PHONE`, `MANAGE_EXTERNAL_STORAGE`, `BIND_ACCESSIBILITY_SERVICE`, `RECORD_AUDIO`, or the recorder service. Expected now: FAIL (flavor missing).
- [ ] **Task 2: Flavor dimension `distribution`.** `full` keeps today's applicationId and behaviour. `play` has `applicationIdSuffix ".play"` and the app name "OneBook CRM". Run the full test suite on both flavors. Expected: PASS, and a `fullRelease` APK byte-for-byte equivalent in features.
- [ ] **Task 3: Seams.** Interfaces in `src/main` (`CallRecorder`, `CallHistorySource`, `DirectDialer`, `StorageAccess`), real implementations in `src/full`, no-op implementations in `src/play`. Move the files listed in section 1 into `src/full`. Unit tests use the no-op versions. Expected: both flavors compile and the suite passes.
- [ ] **Task 4: Play manifest.** `src/play/AndroidManifest.xml` removes every restricted permission and component with `tools:node="remove"`. Run the Task 1 script. Expected: PASS.
- [ ] **Task 5: Permission wizard and UI per flavor.** The Play flavor's wizard has no Accessibility or all-files steps, the dialer uses `ACTION_DIAL`, and the call-logging screens are hidden. Check on the phone.
- [ ] **Task 6: CI and release.** CI builds and tests both flavors and runs the Task 1 script. The release workflow still publishes the `full` APK exactly as today; the `play` bundle is built and kept as an artifact only. Update `docs/releasing.md`.

**Done when:** `fullRelease` installs over the agents' current app and behaves the same, and the Play manifest check passes.

### Phase 2 (later): extract `:core`
Move data, repository, dashboard, card scan, visits and shared UI into a library module so a second app can reuse them. Its own plan, after Phase 1.

### Phase 3 (later, only if wanted): separate recorder APK
A small APK with the accessibility recorder that hands recordings to the logger through a bound service or content provider. Its own plan, after Phases 0 to 2.

## 5. Risks

- Google may reject the call-log declaration, leaving the Play app without call logging.
- Cleartext traffic is enabled today (`usesCleartextTraffic`); a Play build should be HTTPS-only and the data safety form must describe call data accurately.
- The Play app must keep a different package from the sideloaded one, so agents could end up with both installed and syncing the same calls; the sync needs to tolerate that.
- Never lose the release key: the Play app needs its own Play App Signing, separate from the sideload key.
