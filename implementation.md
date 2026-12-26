# TempoBreath prototype build guide

[Start here](README.md) · [Architecture](architecture.md) · [UI and UX](ui-ux.md) · [App flow](app-flow.md) · [Verification record](verification.md)

The first objective is a real phone tracking a walk with the screen locked. Get that working before expanding the feature set. This repository starts with design documents. The commands become runnable in Phase 0. All performance thresholds below are proposed engineering targets.

## How to use the guide

1. Pick the next unfinished phase in the [build sequence](README.md#build-sequence). Identify its owner and dependencies. Create a short-lived branch for one testable change.
2. Turn each checkbox into a task. Include the relevant screen IDs, test IDs and expected behaviour in the change description. Keep engine tests deterministic and repeat the affected physical checks on a handset.
3. Use the [verification record](verification.md) to record the commit, actual outcome and outstanding issues. Mark a phase complete only after its pass conditions have evidence. A fixture can establish logic. Physical cue timing requires observation on the device.
4. Review the diff, run regression checks, merge the working increment and update the status. Protect live pacing, cancellation, the summary and the labelled simulator first. Billing, wearables, AI, dashboards, extra exercises and iOS are outside v1.

## Code ownership and order

Proposed division for four teammates. Agree on the immutable event model and test fixtures before working independently.

| Area | Source files under the module’s Kotlin source root | First merge condition |
|---|---|---|
| A · Sensing | `engine/signal/StepDetector.kt`, `app/sensors/AccelerometerSource.kt` | Timestamped fake and real samples produce the same Step contract. Missing callbacks drop lock. |
| B · Pacing | `engine/session/Reducer.kt`, `engine/cues/PhaseTracker.kt`, `GhostGate.kt`, `app/output/CuePlayer.kt` | Virtual clock verifies exact phase indices, cancellation, full restoration and timer bounds. |
| C · Android and UX | `app/session/RunService.kt`, `app/ui/SessionViewModel.kt`, `app/ui/screens/` | Real launch, pause, finish and lock-screen operation work without a duplicate service. |
| D · Storage and QA | `engine/metrics/Windows.kt`, `app/data/SessionRepository.kt`, `app/share/CardRenderer.kt`, `fixtures/` | Counts survive reopening. Demo stays isolated. Evidence lists tested devices and failures. |

The module names above are shorthand. Keep production files under `<module>/src/main/kotlin/lk/fade/tempobreath/` and mirror that package under `src/test` and `src/androidTest`. Keep synthetic fixtures in version control. Exclude identifiable recordings, credentials and raw pilot exports.

## Phase 0

**Set up a repeatable build.** C leads. All four teammates check their local setup. Start here on a new checkout.

- [ ] Clone the repository into a new folder, or open the existing checkout. From its root run `git status --short --branch` and record the starting revision with `git rev-parse --short HEAD`. Avoid creating another Git repository under `android/`.
- [ ] Install Android Studio with SDK Platform 36, Build Tools and Platform Tools. Select the IDE's compatible bundled JDK for Gradle. Prepare an API 29 emulator for the minimum version and a physical Android phone for motion tests. Check the phone is authorised in Device Manager or with `adb devices` if Platform Tools is on PATH.
- [ ] Create the Empty Activity project in `android/` with Kotlin, Compose Material 3, Gradle Kotlin DSL, namespace `lk.fade.tempobreath`, min SDK 29 and compile/target SDK 36. Open that folder as the Gradle project. Initial dependency resolution may need internet.
- [ ] Create the Kotlin/JVM library `:engine`. Include it alongside `:app` in `settings.gradle.kts`. Add `implementation(project(":engine"))` in the app. Keep dependencies pointing from app to engine.
- [ ] Pin a compatible Android Gradle Plugin, Kotlin, KSP and Gradle wrapper. Use a version catalogue and Compose BOM. Add coroutines, lifecycle-aware Compose state, Navigation Compose, Room with KSP, Preferences DataStore and AndroidX Core. Add JVM tests, coroutine virtual time, Room test helpers and Compose instrumentation tests.
- [ ] Add one pure engine unit test and a Compose test that finds the Home heading. Record exact tool versions and build instructions in [README](README.md). Include the wrapper scripts, wrapper JAR, properties, module builds and catalogue. Exclude machine-local paths, caches, keys and APKs.

**Run these checks** from the repository root in PowerShell once the project exists. For later runs already inside `android/`, skip the first line.

```powershell
Set-Location android
.\gradlew.bat --version
.\gradlew.bat projects
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:installDebug
```

**Pass when** both modules are listed, the two smoke tests actually execute, lint has no errors and Home opens after install. Repeat from a second clean checkout after committing the scaffold. Record the commit, JDK and SDK versions. The default APK path relative to `android/` is `app/build/outputs/apk/debug/app-debug.apk`.

**If blocked** on SDK discovery, check the SDK Manager path and local `android/local.properties`. For a missing device, confirm USB authorisation. Keep the unit tests and debug build running independently while resolving device access.

## Phase 1

**Build a complete session with fake input.** B and C lead after Phase 0. A and D can develop against these contracts as soon as they are agreed.

- [ ] Implement the [event types and clock](architecture.md#event-and-time-contracts), `EngineConfig`, mode, cue channel, ratio and unique session ID. Define interfaces for step input, monotonic time, output and session storage. Add virtual time, a deterministic step fixture, a recording player and an in-memory store.
- [ ] Implement one serial reducer for the [session state diagram](app-flow.md#session-reducer). Accept events only for the correct session. Model active time separately from elapsed wall time. Cancel output before changing screens and invalidate outstanding callbacks on terminal events.
- [ ] Connect a ViewModel to immutable state. Build S01 Welcome, S02 Home, S03 setup, S04 workout, S07 pause, S08 summary and S12 errors with the [screen specifications](ui-ux.md#core-screens). Hide unavailable modes. Keep synthetic input in an explicitly labelled test path.
- [ ] Wire Start, Pause, Resume, Finish, confirmed Discard and Back. Use ID-based navigation. Add a disabled Start state while preparing and make repeated Finish harmless.
- [ ] Run a fake 150 steps/min walk. Pause at 19 active seconds, advance the clock while paused, resume for 21 seconds and finish twice. Rotate during the active state and send a stale event from an earlier session.

**Pass when** elapsed active time is 40 seconds, one summary exists in the fake store, no queued cue survives cancellation, and recreating the Activity makes no additional controller. Include a reducer test and a Compose walkthrough. No fake data may be written to real history.

## Phase 2

**Prove the step detector.** A leads with D after Phase 1 contracts are stable. B can start the synthetic scheduler tests in Phase 3 at the same time.

- [ ] Add `AccelerometerSource` behind the sensor interface. Request 20,000 µs samples with no intentional batching. Capture sample and arrival timestamps separately. Copy x/y/z on receipt, use a bounded queue and detach the listener on stop.
- [ ] Implement gravity removal, smoothing, peak detection, plausible intervals, duplicate suppression, six-interval lock and confidence loss using [the detector rules](architecture.md#detect-lock-and-recover). Use a watchdog independent of callbacks. Test reset on overflow and out-of-order timestamps.
- [ ] Add a debug-only diagnostic view showing measured sample rate, detected steps, cadence, confidence and event delay. Retain raw traces in memory by default. Keep synthetic fixtures under source control.
- [ ] Replay a stationary trace, regular 120 and 150 steps/min traces, a pause, an isolated spike and stale batches. At 120 steps/min expect a 500 ms period. At 150 expect 400 ms. Confirm lock requires seven credible peaks for six intervals.
- [ ] On a real phone, compare three independently counted 100-step front-pocket trials with app totals. Add a separate 60-second stationary observation. Record the model, OS and raw counts in the [device record](verification.md#device-trials). Repeat slow and fast efforts separately.

**Pass when** T04 passes at the detector boundary, every supported trial has at most five extra or missing steps per 100 and the stationary phone never locks. Check both detection and loss of lock. A real gap must not cause a burst on return.

**If counts double or halve**, compare peak timestamps with observed contacts. Adjust one filter or peak parameter at a time, version the config and confirm the change on a fresh trial. Leave unverified carry positions outside the supported list.

## Phase 3

**Make live Run/Walk work in a pocket.** A, B and C integrate. D measures the result. Requires Phase 2 live input for sign-off.

- [ ] Implement `PhaseTracker` and one-step prediction with a monotonic deadline queue. Apply the [cue scheduling rules](architecture.md#schedule-by-step-identity) for all four ratios. Keep Ghost Cue off for this baseline. Apply pending pattern changes only on the next inhale.
- [ ] Implement preloaded In and Out prompts, haptic patterns and Both. Add one-cycle preview at 120 steps/min. Cancel it before Start. Confirm channel readiness and route with the user before enabling playback.
- [ ] Complete the [Android integration checklist](#android-integration-checklist). Start a single live service from the visible Activity. Deliver Pause, Full cues and Finish actions through the reducer. Keep Full cues disabled until fading is available. Reattach after rotation and app reopening.
- [ ] Handle denied permissions, missing sensor, route loss, audio focus loss and screen lock per [interruption rules](app-flow.md#interruptions-and-recovery). Releasing the phone's lock must never replay buffered output. Explicit Resume must reacquire the step rhythm.
- [ ] Run T01–T07. At this stage use the in-memory repository for T06 and a fixed reference cadence for T07. Repeat both after scoring and persistence exist. Separately run the [device protocol](#physical-validation) with the screen locked. Capture an independently measured cue onset on at least one real route.

**Pass when** the user starts offline, pockets the phone, changes speed, stops, resumes and finishes without stale output. At least one front-pocket device and route must meet the measured timing gates to claim precise synchronisation. Record unmeasurable routes as unverified.

**If this fails**, check event lag first, then predicted deadlines, dispatch lateness and physical playback delay in order. Compare the same walk with haptics and speaker independently. Keep an affected route experimental. Work on fixtures may continue, but leave live validation open.

## Phase 4

**Add Ghost Cue and explain the summary.** B owns fading and D owns scoring. Start with Phase 3's tested scheduler.

- [ ] Keep phase counting active when cues are quiet. Start with four full cycles. Play alternate cycles after four stable cycles, then one in four after eight. Decide once for both prompts in each cycle. Restore full guidance on drift or relock and allow manual Full cues. Wire the notification action.
- [ ] Compute ten-second windows only in live Run/Walk. Follow [cadence stability v1](architecture.md#cadence-stability-v1) for target history, segment boundaries and missing data. Keep the scoring reference independent of live prompt scheduling. Store complete, measured and steady counts before rounding.
- [ ] Show both fractions in S08. Suppress the stability percentage below three measured windows or 60% coverage. Add too-short, low-signal, genuine zero and normal result states. Never grade breathing or timing from cadence.
- [ ] Automate T07–T11. Compare the same step trace with fading on and off. Inject half-step and whole-step output delays with unchanged input. Check window boundaries on pause, lock loss and resume.

**Pass when** cycle ordinals match T08, the count examples match T10 and output delays change measured timing without changing stability. Record the first differing event for any mismatch. Investigate timestamp units, boundary inclusion and rounding before adjusting thresholds.

## Phase 5

**Save real sessions and isolate the stage demo.** D and C lead after Phase 4 defines the counts.

- [ ] Implement [Room records and preferences](architecture.md#storage-and-lifecycle), foreign keys, migrations, active checkpoints and one final transaction by ID. Commit the exported Room schema. Support interrupted state after process death with no automatic sensing.
- [ ] Connect S08 to persisted summaries, S09 to newest-first History and S11 to preferences and confirmed clear history. Add the S12 retry panel. Keep paused state in memory. Make retry idempotent and confirm discard before removing an active record.
- [ ] Add backup exclusions before collecting any real pilot data. Cover older Android backup rules, cloud and device transfer. Exercise individual and bulk deletion, including child rows.
- [ ] Build S13 using the [70-second demo script](app-flow.md#other-journeys). Use the actual phase engine with a synthetic input source and discard-only storage. Show the demo banner through pause, finish and restart. Disable saving, sharing and motion permission requests.
- [ ] Repeat T06, T11 and T12 with Room. Trigger a write failure, retry twice, kill a separate session mid-run, then reopen the app. Compare row counts before and after at least two demos.

**Pass when** a completed run survives restart exactly once, an interrupted record has no score, retry adds no duplicate and demo leaves the database and share cache unchanged. Delete a session and inspect dependent windows. Repeat cache deletion after Phase 7 adds sharing.

**Core prototype checkpoint.** Demonstrate a real walk, deliberate loss and recovery of signal, a saved result and an isolated demo. If time is short, show only available features and list deferred ones. Keep all unrun checks visible.

## Phase 6

**Build the two foreground timers.** B and C lead. Timer logic can begin after Phase 1. Integrate with Phase 5 storage before sign-off.

- [ ] Implement monotonic phase deadlines, pause with remaining time and an exact finish boundary. Pause on app background or lock. Rotation must preserve one owner. Never convert missed boundaries into a burst.
- [ ] Build S05 with Curl and Squat, 1–5 seconds per phase, 1–20 intervals and the [Gym defaults](ui-ux.md#during-a-session). Default to Unsure and tempo only. Accept breathing cues only on explicit Moderate opt-in. Never carry consent to the next set.
- [ ] Cancel active and queued breath prompts immediately on Tempo only. Keep neutral movement cues going. Do not allow re-enabling breathing within that set.
- [ ] Build S06 as six 4-second inhale and 6-second exhale cycles. Allow early Finish. Starting Recovery from a summary creates a separate record. Neither timer requires the accelerometer.
- [ ] Run T13–T14 and test pause one millisecond before a phase change. Verify the next event occurs once on resume. Test a device configuration without a sensor.

**Pass when** the default eight 3+2 second Gym intervals take 40 active seconds, full Recovery takes 60, early stops count complete intervals only and neither summary shows cadence. Any stray breath cue in tempo-only mode blocks that mode's release.

## Phase 7

**Finish privacy, sharing and accessible controls.** C and D lead after Phase 5. Include every available mode in the accessibility pass.

- [ ] Render S10 from saved finished summaries only. Use an allowlist of mode, duration, eligible numbers and denominators. Omit personal details, timestamps, internal IDs, routes and raw events. Present the exact image before opening the chooser.
- [ ] Use a narrowly scoped FileProvider and a temporary read grant. Test cancel, missing receiver, renderer failure, expiration and deletion. Ensure a receiving test app can open only the selected image. Confirm the demo and interrupted records cannot reach preview.
- [ ] Check backups with a test record on a disposable emulator or test profile. Verify workout records and settings do not reappear after restore. Inspect the merged manifest against the [permission checklist](#android-integration-checklist).
- [ ] Walk through S01–S13 using [the accessibility checklist](ui-ux.md#accessibility-and-acceptance). Check 320 and 411 dp widths, landscape, both themes, 200% font, TalkBack, reduced motion, muted audio and one-handed Pause and Finish. Confirm phase words and states work without colour.
- [ ] Repeat T12 with a cached card, then run T15–T16. Confirm all navigation and interruption paths match [App flow](app-flow.md).

**Pass when** no private record leaks into sharing or restore, a cancelled share leaves history intact and the workout can always be stopped. Disable a failing export path while correcting it.

## Phase 8

**Reproduce, test and hand off the candidate.** All four teammates review the same commit.

- [ ] Freeze the candidate revision and config version. From a separate checkout rerun the [Phase 0 commands](#phase-0). Check the wrapper works without a developer's local Gradle installation and that test reports show executed cases. Install the resulting APK. Record the exact hash of the code tested.
- [ ] Run [T01–T16](#regression-suite) against the integrated build. Repeat the [physical validation](#physical-validation) for each claimed device, placement and output route. Check offline restart, a 20-minute screen-locked walk, an interruption and deletion. Separate physical evidence from virtual tests.
- [ ] Fill out a [verification record](verification.md). For every failure, capture reproduction steps, assign a fix, then repeat the failed check and neighbouring paths on the new commit. Restrict unsupported routes and list deferred features. Never count an unrun case as a pass.
- [ ] Update the README with verified build and install commands, exact versions, supported combinations, limitations, tested revision and demo instructions. Remove test-only permissions and debug trace controls from the handoff build.
- [ ] Have a teammate follow the README unaided. Record the [submission walkthrough](#pilot-and-submission) on the tested build, label synthetic sections and avoid exposing personal history. Check repository access and play back the video before submission.

**Pass when** the build is reproducible, every shipped feature has evidence for its checks, the live route meets its stated criteria, and no outstanding issue permits stale cues, unsafe mode changes, private data disclosure or silent data loss. If only a partial demo is ready, describe the exact limitations and keep failed and untested rows visible.

## Android integration checklist

- Declare `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_HEALTH`, `ACTIVITY_RECOGNITION`, `VIBRATE` and `POST_NOTIFICATIONS`. Declare the accelerometer optional so timer modes can still run. Keep the service non-exported with type `health`. Request activity recognition in context for live workout tracking and the [health service prerequisite](https://developer.android.com/develop/background-work/services/fgs/service-types#health) on API 34+. The 50 Hz raw accelerometer itself does not justify a high-rate permission. On earlier versions use the supported service flags and skip the extra runtime request when unused.
- From the visible Activity after validation, launch the service, immediately post its foreground notification, then initialise sensors and sound. Use immutable explicit action intents scoped by session ID. On Android 13+ explain [notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission). Denial can hide drawer actions. Keep posting the required notification and provide in-app controls. Handle denied starts and security exceptions without creating phantom sessions.
- Request a default accelerometer at 50 Hz. Inspect `isWakeUpSensor` and log arrival lag with the screen locked. If non-wake-up delivery stalls, test a bounded partial wake lock with `WAKE_LOCK` for active tracking only. Set a timeout, renew only during a valid session, and release on pause, stop and all errors. Compare battery use before enabling it. Follow [wake lock guidance](https://developer.android.com/develop/background-work/background-tasks/awake/wakelock/best-practices). Avoid blanket battery-exemption prompts.
- Preload short, distinguishable sounds and verify load completion before Start. Use SoundPool with separate stream handles and vibration patterns. Request transient audio focus with ducking for brief audible prompts where supported and abandon promptly. Measure music pumping. If focus is lost or a headset disconnects, stop pending audio, pause and require explicit resume. Never reroute to a loudspeaker without confirmation. [Android audio focus](https://developer.android.com/media/optimize/audio-focus) limits when focus can be requested.
- Use a non-sticky live service. Flush sensor and player resources on every terminal path. A paused session needs no sensor or wake lock. End foreground operation on pause and keep the paused state in the application controller. Resume from a visible Activity. Reopen an interrupted record without starting new sensing.
- Define legacy backup exclusions and `dataExtractionRules` for both cloud and device transfer. Cover Room files, DataStore and preferences. Use an internal cache subdirectory and a narrow FileProvider path with temporary read grants. Verify the merged manifest contains no internet, microphone, camera, location or broad storage permissions.

## Regression suite

Use synthetic step times generated from cumulative rational periods to avoid integer rounding drift. Test event-time calculations with a virtual monotonic clock. Route notifications and UI through the same commands.

| ID | Stimulus | Expected result |
|---|---|---|
| T01 | 150 spm after lock, 3:2, Ghost off | Relative indices 0, 3, 5, 8, 10. At 400 ms per step the first five deadlines are 0, 1200, 2000, 3200, 4000 ms. |
| T02 | 150 spm, all presets | 3:4 gives about 42.9 prompts/min, 2:3 and 3:2 give 60, 2:2 gives 75 before fading. |
| T03 | Change 3:2 to 2:3 mid-cycle | Old cycle finishes. New inhale applies the change once. No duplicate cue. |
| T04 | Stop steps, deliver late samples, then resume | Watchdog silences output. Old generation never plays. Six fresh valid intervals precede restart. |
| T05 | Deny recognition, deny notification separately, simulate missing sensor | Follow the three distinct paths in [App flow](app-flow.md). No synthetic fallback. |
| T06 | Rotate, lock, unplug headset, tap Finish twice | One owner, explicit resume for route loss, zero output after finish, one record. |
| T07 | Delay every physical cue by half a step at 180 spm | Stability unchanged. Timing error about 167 ms. Also inject a full-step slip and verify ordinal matching catches it. |
| T08 | Stable cycles, then a pace change and Full cues | Cycles 1–4 play, 5 and 7 play, 6 and 8 skip, 9 and 13 play if still steady. Restore at next inhale. |
| T09 | Window target 100, observed 95, 105, 105.01 | First two steady, third outside. No rounding before comparison. No future sample enters the target. |
| T10 | Counts C/M/S = 5/3/2, 30/10/9, 0/0/0, 5/3/0 | Display 67% with 60% coverage, suppress stability, show too short, show real 0%, respectively. |
| T11 | Pause at 19 s, resume for 21 s, process death during a separate run | Three complete windows across two segments. New segment reacquires. Interrupted record has no score. |
| T12 | Demo finish, failed save and retry, then delete a real record | Demo adds no rows or files. Retry is idempotent. Cascade removes windows and cached preview. |
| T13 | Moderate curl with prompts, then tempo only during a queued inhale | Pending breath sound and haptic cancelled. Neutral tempo continues. Heavy and unsure cannot enable breathing. |
| T14 | Recovery at 0, 4, 10 and 60 active seconds | Inhale, exhale, inhale, finished. Paused seconds never count. No extra inhale at 60 s. |
| T15 | Preview, cancel, share, inspect receiver and test backup restoration | Only the previewed image is shared. No private trace, session ID or restored workout. |
| T16 | 200% font, TalkBack, reduced motion, muted device, interrupted route | All primary actions remain reachable, phase has a text equivalent and no silent failure occurs. |

## Physical validation

Use at least two available handsets if possible. Record each model, OS, build hash, placement, route, power mode and whether the screen is locked. Test speaker, wired or Bluetooth if available, and haptics independently. Include airplane mode, an incoming interruption, a 20-minute screen-off session and a restart. Mark untested combinations explicitly.

1. With consent, record a short test on an independent device that captures foot contact and cue onset on one timebase. For headphones capture the actual earpiece output. For vibration use a contact sensor or recorded vibration with a shared sync marker. If a route cannot be observed, report it as unverified.
2. Mark a start reference and pair each intended cue ordinal with its designated footfall. Never pair to the closest step after the fact. Calculate signed onset delay and median and 95th percentile absolute errors, missed and duplicate counts. Report skipped Ghost cycles separately. Measure reacquisition time and battery percentage-point change.
3. Proposed initial gates per supported route and placement are step count error ≤5% over three 100-step trials, median absolute onset error ≤60 ms, p95 ≤120 ms over at least 50 intended cues, missed prompts ≤5%, zero duplicates, and zero stale prompts after cancellation. Use a separate 60-second stationary test for false positives. Report slow and fast trials separately. These targets guide engineering and have no clinical interpretation.
4. File a failed case with its trace, conditions and reproduction steps. Retest after tuning on independent trials. If a route fails, label it experimental or disable precise guidance on it. Do not present simulated performance as device evidence.

## Pilot and submission

Invite 20–30 consenting students for two weeks if the schedule permits. Counterbalance guided and unguided order. Match effort, route and duration. Preassign continuous and fading blocks to avoid selecting only steady periods for fading. Record comfort, perceived exertion, requests to restore prompts and voluntary third sessions divided by all enrolled users. Report withdrawals, incomplete tests, device coverage and limitations without identifying participants. Set retention and deletion arrangements before collecting research data.

For [SpiritX](https://spiritx.moraspirit.com/), prepare the repository link and a demo video within ten minutes. Show one uninterrupted live walk, pace change, lock and stop. Explain a saved result, demonstrate tempo-only and Recovery, then show the labelled simulator and unchanged History. Include the tested commit, actual device results and known limitations. The published prototype date is 13 January 2027. Report a pilot still running at handoff as interim.
