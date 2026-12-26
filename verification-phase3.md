# TempoBreath verification record — Phase 3

[Build guide](implementation.md) · [Test definitions](implementation.md#regression-suite) · [Device protocol](implementation.md#physical-validation)

Working verification record for Phase 3 (template [verification.md](verification.md) kept unmodified).

## Candidate

| Field | Record |
|---|---|
| Full code commit from `git rev-parse HEAD` | Base `b19b125` + uncommitted Phase 2–3 changes |
| Build variant and engine configuration version | `debug` · `EngineConfig.version = "v1.2"` (`minPeak 0.38 m/s²`, `adaptive 0.32`, `passband 0.7–4.2 Hz`, `boutConfirmIntervals = 3`, `watchdog = 1.8×`) |
| Android Studio, JDK, SDK and Gradle versions | Gradle `8.13` wrapper · AGP `8.10.1` · Kotlin `2.1.21` · KSP `2.1.21-2.0.1` · JDK `17.0.11` (JBR) · Android SDK Platform `36` |
| Test dates and reviewer roles | 2026-12-26 · Phase 3 automated & Samsung Galaxy F05 install verification |
| Modes and device combinations claimed | Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36), front pocket live Run/Walk (audio/haptic/both, Ghost Cue off baseline). Physical locked-screen onset timing & `v1.1` walk retest **UNTESTED**. |
| Deferred scope and known problems | Independent physical cue onset measurement (≥ 50 cues, median ≤ 60 ms, p95 ≤ 120 ms), locked-screen live walk, and `v1.1` slow/fast/stationary step retests remain **UNTESTED** until run physically by the user on Samsung Galaxy F05. Ghost Cue fading & Room persistence arrive in Phases 4–5. |

## Phase progress

| Phase | Evidence to attach or summarise | Status | Actual result or issue |
|---|---|---|---|
| [0](implementation.md#phase-0) | Second checkout, Gradle results, installed Home screen | Pass (local + device; 2nd checkout pending commit) | Verified on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [1](implementation.md#phase-1) | Reducer trace and Compose walkthrough | Pass | Verified on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [2](implementation.md#phase-2) | Sensor trials, stationary check and loss of lock | Retest pending (`v1.1`) | `v1` normal front pocket PASS (`101`, `97`, `96`), slow (`106`) & fast (`93`) failed `v1` gate; tuned to `v1.1` (all unit tests pass; physical `v1.1` retest & 60 s stationary **UNTESTED**). |
| [3](implementation.md#phase-3) | Real locked-screen session and independent onset measurements | In progress (automated T01–T07, 3/3 device UI tests & APK install PASS; physical locked-screen walk & onset timing UNTESTED) | `:engine:test` **PASS** (27/27 incl. `T01`–`T07`), `:app:testDebugUnitTest` **PASS** (3/3), `:app:lintDebug` **PASS** (0 errors), `:app:assembleDebug` **PASS**, `:app:connectedDebugAndroidTest` **PASS** (3/3 on Samsung Galaxy F05 `SM-E055F`, Android 16: `HomeHeadingTest` `3.089s`, `Phase1WalkthroughTest` `5.913s`, `SensorDiagnosticsTest` `2.410s`), `:app:installDebug` **PASS**. Physical locked-screen walk, `v1.1` step retest, and independent onset measurement remain **UNTESTED**. |
| [4](implementation.md#phase-4) | Played cycle indices and coverage cases | Not run | — |
| [5](implementation.md#phase-5) | Restart, retry, cascade deletion and simulator isolation | Not run | — |
| [6](implementation.md#phase-6) | Interval totals and tempo-only cancellation trace | Not run | — |
| [7](implementation.md#phase-7) | Share receiver, restore test and accessibility observations | Not run | — |
| [8](implementation.md#phase-8) | Clean build, independent walkthrough and handoff | Not run | — |

## Regression results

| ID | Phase | Check | Status | Observed result and evidence |
|---|---|---|---|---|
| T01 | 3 | 3:2 indices and deadlines | Pass | `Phase3SchedulerTest.t01_150SpmAfterLock3To2ProducesExactRelativeIndicesAndDeadlines` (indices `0,3,5,8,10`, deadlines `0,1200,2000,3200,4000 ms`) |
| T02 | 3 | All four pattern rates | Pass | `Phase3SchedulerTest.t02_150SpmAllFourPresetsMatchExpectedPromptRates` (`3:4 ≈ 42.9`, `2:3 = 60`, `3:2 = 60`, `2:2 = 75` prompts/min) |
| T03 | 3 | Pattern switch on next inhale | Pass | `Phase3SchedulerTest.t03_changeRatio3To2To2To3MidCycleAppliesOnceAtNextInhaleWithZeroDuplicates` |
| T04 | 2–3 | Signal gap, late delivery and relock | Pass | `StepDetectorTest.t04_stopStepsDeliverLateSamplesThenResumeThroughSessionController` |
| T05 | 3 | Denials and absent accelerometer | Pass (engine + UI paths; live OS dialog UNTESTED) | `Phase3SchedulerTest.t05_distinctPathsForMissingSensorAndDeniedRecognitionWithNoSyntheticFallback` + distinct `ACTIVITY_RECOGNITION` / `POST_NOTIFICATIONS` / `NO_ACCELEROMETER` flows in `TempoBreathNavHost` |
| T06 | 3, 5 | One owner, one save and cancelled output | Pass (in-memory store; repeat with Room in Phase 5) | `Phase3SchedulerTest.t06_routeLossRequiresExplicitResumeAndDoubleFinishSavesOnceWithZeroStaleOutput` + `Phase1WalkthroughTest` |
| T07 | 3–4 | Half-step and full-step timing errors | Pass (fixed reference cadence; repeat with Phase 4 rolling windows) | `Phase3SchedulerTest.t07_halfStepDelayAndFullStepSlipAt180SpmLeaveCadenceStabilityUnchanged` (166.7 ms half-step, 333.3 ms full-step, stability unchanged) |
| T08–T16 | 4–7 | Future phases | Not run | — |

## Device trials — Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36)

### Step trials (`EngineConfig v1.1` retest — UNTESTED)

| Step trial | Independent count | App count | Absolute error | Pass condition |
|---|---:|---:|---:|---|
| 1 (Front pocket, normal) | 100 | UNTESTED | UNTESTED | ≤5% |
| Slow effort (`v1.1`) | 100 | UNTESTED | UNTESTED | ≤5% |
| Fast effort (`v1.1`) | 100 | UNTESTED | UNTESTED | ≤5% |
| Stationary for 60 s (`v1.1`) | 0 | UNTESTED | UNTESTED | No false lock |

### Live cue timing observation (screen locked — UNTESTED)

| Timing observation | Result | Proposed criterion |
|---|---|---|
| Independent measurement method and sync reference | UNTESTED | Same timebase for cue and foot contact |
| Intended cues after planned quiet cycles are removed | UNTESTED | At least 50 |
| Matched, missed and duplicate events | UNTESTED | Matched + missed equals intended. Duplicates = 0. |
| Miss rate | UNTESTED | 100 × missed / intended ≤5% |
| Median absolute timing error | UNTESTED | ≤60 ms |
| 95th percentile absolute timing error | UNTESTED | ≤120 ms |
| Stale prompts after pause, stop or route loss | UNTESTED | 0 |
| Time to restore guidance after signal loss | UNTESTED | Record delay and verify fresh lock |
| Battery change and sensor gaps over 20 min locked | UNTESTED | Record percentage points and gap count |
| Final route status | Not run | Unverified until physical onset measurement is recorded |

## Handoff decision

### Failed check and retest (`v1.1` → `v1.2`)
- **Check / device:** Phase 3 live pocket walk & diagnostics on Samsung Galaxy F05 (`SM-E055F`, Android 16) with `EngineConfig v1.1`.
- **Observed by user:** (1) Turning wrist to check screen or setting phone down while standing still counted as steps; (2) In-hand live walk worked better than front-pocket walk, where `"In"` took long to start and `"Out"` felt late; (3) Small turns / slow room turns dropped lock immediately (`"Steps unclear"`).
- **Root causes fixed in `v1.2`:**
  1. `StepDetector` incremented `detectedSteps` on isolated single bumps (`locked = false`). Added a 3-interval rhythmic bout confirmation gate (`boutConfirmIntervals = 3`, back-crediting opening bout steps once confirmed) so wrist-turns/set-downs count **0 steps**.
  2. `v1.1`'s raised `minPeakThresholdMps2 = 0.65` dropped softer opposite-leg and slow-turn steps inside a front pocket (breaking lock and delaying `"In"`/`"Out"`). Set `minPeakThresholdMps2 = 0.38`, `adaptiveNoiseMultiplier = 0.32`, and `watchdogPeriodMultiplier = 1.8` (safe with the bout gate, tolerates a slightly slower pivot step during indoor turns while still silencing within ~0.7–1.1 s on stop).
  3. `RunService` now holds the bounded renewable `PARTIAL_WAKE_LOCK` during active live Run/Walk (always released on pause/stop/error) and `CuePlayer.scheduleNextWakeup()` uses ceiling ms sleep + 2 ms tolerance so screen-off pocket cues never stall in CPU sleep or spin-loop.
- **Retest status (`v1.2`):** Automated tests pending below; physical Galaxy F05 retest **UNTESTED** until installed and walked again.

**Decision** — Phase 3 `v1.2` fixes applied; awaiting physical Galaxy F05 re-check of pocket timing and wrist-turn rejection.
