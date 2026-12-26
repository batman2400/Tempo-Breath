# TempoBreath verification record — Phase 4

[Build guide](implementation.md) · [Test definitions](implementation.md#regression-suite) · [Device protocol](implementation.md#physical-validation)

Working verification record for Phase 4 (template [verification.md](verification.md) kept unmodified).

## Candidate

| Field | Record |
|---|---|
| Full code commit from `git rev-parse HEAD` | Base `b19b125` + uncommitted Phase 2–4 changes |
| Build variant and engine configuration version | `debug` · `EngineConfig.version = "v1.2"` (Ghost Cue fading + Cadence Stability v1 enabled) |
| Android Studio, JDK, SDK and Gradle versions | Gradle `8.13` wrapper · AGP `8.10.1` · Kotlin `2.1.21` · KSP `2.1.21-2.0.1` · JDK `17.0.11` (JBR) · Android SDK Platform `36` |
| Test dates and reviewer roles | 2026-12-26 · Phase 4 automated & device verification |
| Modes and device combinations claimed | Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36), front-pocket live Run/Walk with Ghost Cue fading and 10-second cadence stability summary. Physical locked-screen onset timing & live fading trials **UNTESTED**. |
| Deferred scope and known problems | Room persistence, History (`S09`), Settings (`S11`), and isolated Demo (`S13`) land in Phase 5; physical locked-screen onset timing and live fading walk remain **UNTESTED** until tested on the phone. |

## Phase progress

| Phase | Evidence to attach or summarise | Status | Actual result or issue |
|---|---|---|---|
| [0](implementation.md#phase-0) | Second checkout, Gradle results, installed Home screen | Pass (local + device; 2nd checkout pending commit) | Verified on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [1](implementation.md#phase-1) | Reducer trace and Compose walkthrough | Pass | Verified on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [2](implementation.md#phase-2) | Sensor trials, stationary check and loss of lock | Retest pending (`v1.2`) | `v1` normal PASS (`101`, `97`, `96`); `v1.2` bout gate + slow/turn fixes awaiting physical retest. |
| [3](implementation.md#phase-3) | Real locked-screen session and independent onset measurements | In progress (automated T01–T07 PASS; physical onset timing UNTESTED) | Live cues + foreground `RunService` built and installed; physical onset timing **UNTESTED**. |
| [4](implementation.md#phase-4) | Played cycle indices and coverage cases | Pass (automated T07–T11 & 3/3 device UI tests PASS; live fading walk UNTESTED) | `:engine:test` **PASS** (33/33 incl. `T07`–`T11`), `:app:testDebugUnitTest` **PASS** (3/3), `:app:lintDebug` **PASS** (0 errors), `:app:connectedDebugAndroidTest` **PASS** (3/3 on Samsung Galaxy F05 `SM-E055F`, Android 16), `:app:installDebug` **PASS**. Physical live Ghost Cue walk & summary check remain **UNTESTED**. |
| [5](implementation.md#phase-5) | Restart, retry, cascade deletion and simulator isolation | Not run | — |
| [6](implementation.md#phase-6) | Interval totals and tempo-only cancellation trace | Not run | — |
| [7](implementation.md#phase-7) | Share receiver, restore test and accessibility observations | Not run | — |
| [8](implementation.md#phase-8) | Clean build, independent walkthrough and handoff | Not run | — |

## Regression results

| ID | Phase | Check | Status | Observed result and evidence |
|---|---|---|---|---|
| T01 | 3 | 3:2 indices and deadlines | Pass | `Phase3SchedulerTest.t01_150SpmAfterLock3To2ProducesExactRelativeIndicesAndDeadlines` |
| T02 | 3 | All four pattern rates | Pass | `Phase3SchedulerTest.t02_150SpmAllFourPresetsMatchExpectedPromptRates` |
| T03 | 3 | Pattern switch on next inhale | Pass | `Phase3SchedulerTest.t03_changeRatio3To2To2To3MidCycleAppliesOnceAtNextInhaleWithZeroDuplicates` |
| T04 | 2–3 | Signal gap, late delivery and relock | Pass | `StepDetectorTest.t04_stopStepsDeliverLateSamplesThenResumeThroughSessionController` |
| T05 | 3 | Denials and absent accelerometer | Pass (engine + UI paths; live OS dialog UNTESTED) | `Phase3SchedulerTest.t05_distinctPathsForMissingSensorAndDeniedRecognitionWithNoSyntheticFallback` |
| T06 | 3, 5 | One owner, one save and cancelled output | Pass (in-memory store; repeat with Room in Phase 5) | `Phase3SchedulerTest.t06_routeLossRequiresExplicitResumeAndDoubleFinishSavesOnceWithZeroStaleOutput` |
| T07 | 3–4 | Half-step and full-step timing errors | Pass (rolling 10 s windows + fixed ref) | `Phase4GhostAndWindowsTest.t07AndGhostIndependence_fadingOnVsOffAndOutputDelaysProduceIdenticalCadenceStability` (166.7 ms half-step, 333.3 ms full-step, counts `5/4/4` unchanged) |
| T08 | 4 | Ghost Cue and manual restoration | Pass | `Phase4GhostAndWindowsTest.t08_ghostCuePlaysExactOrdinalsRestoresOnDriftAndManualFullCues` (played cycles `1,2,3,4,5,7,9,13`, skipped `6,8,10,11,12`, drift & manual Full cues restore at next inhale) |
| T09 | 4 | Inclusive stability bounds | Pass | `Phase4GhostAndWindowsTest.t09_inclusiveStabilityBoundsAndNoFutureSampleInTarget` (`95.0` steady, `105.0` steady, `105.01` outside; zero future sample leakage into target) |
| T10 | 4 | Coverage and suppressed percentages | Pass | `Phase4GhostAndWindowsTest.t10_countsAndDisplaySuppressionMatchExactSpecificationExamples` (`5/3/2` → 67% & 60%; `30/10/9` → suppressed & 33%; `0/0/0` → Too short; `5/3/0` → real 0%) |
| T11 | 4–5 | Pauses and interrupted records | Pass (window boundaries & pause segments; process death with Room in Phase 5) | `Phase4GhostAndWindowsTest.t11_pauseAt19sResume21sYieldsThreeCompleteWindowsAndLockLossInvalidatesWindow` (3 complete windows across 19 s + 21 s, lock loss invalidates window) |
| T12–T16 | 5–7 | Future phases | Not run | — |

## Device trials

**Status:** Physical locked-screen onset timing remains **UNTESTED**.
- **User observation (`EngineConfig v1.2` on Samsung Galaxy F05):** Holding the phone in hand feels okay, while front-pocket tracking still feels less optimal than in-hand. Kept open for physical tuning/validation before claiming precise front-pocket synchronisation.

## Handoff decision

**Decision** — Phase 4 automated regression suite (`T07`–`T11`) passes; awaiting user approval (and optional physical phone walk check) before starting Phase 5 (Room persistence, History `S09`, Settings `S11`, and isolated Demo `S13`).
