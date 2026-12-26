# TempoBreath verification record — Phase 6

[Build guide](implementation.md) · [Test definitions](implementation.md#regression-suite) · [Device protocol](implementation.md#physical-validation)

Working verification record for Phase 6 (template [verification.md](verification.md) kept unmodified).

## Candidate

| Field | Record |
|---|---|
| Full code commit from `git rev-parse HEAD` | Base `b19b125` + uncommitted Phase 2–6 changes |
| Build variant and engine configuration version | `debug` · `EngineConfig.version = "v1.2"` · Room schema `v1` |
| Android Studio, JDK, SDK and Gradle versions | Gradle `8.13` wrapper · AGP `8.10.1` · Kotlin `2.1.21` · KSP `2.1.21-2.0.1` · JDK `17.0.11` (JBR) · Android SDK Platform `36` |
| Test dates and reviewer roles | 2026-12-26 · Phase 6 Gym (`S05`) & Recovery (`S06`) foreground timer verification |
| Modes and device combinations claimed | Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36): Run/Walk, Gym (`S05` Curl/Squat), Recovery (`S06` 6×4+6 s), History (`S09`), Settings (`S11`), isolated 70 s Demo (`S13`). Share card (`S10`) lands in Phase 7. |
| Deferred scope and known problems | Share preview (`S10`) and full accessibility/backup-restore verification land in Phase 7. Physical front-pocket Run/Walk timing tuning remains open. |

## Phase progress

| Phase | Evidence to attach or summarise | Status | Actual result or issue |
|---|---|---|---|
| [0](implementation.md#phase-0)–[5](implementation.md#phase-5) | Core prototype & Room persistence | Pass (local + device; physical Run/Walk timing open) | All automated checks pass on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [6](implementation.md#phase-6) | Interval totals and tempo-only cancellation trace | Pass (automated T13–T14 + 4/4 device tests + install PASS; manual phone walkthrough UNTESTED) | `:engine:test` **PASS** (37/37 incl. `T13`, `T14`, 1 ms pause boundary, stall guard, sensorless), `:app:testDebugUnitTest` **PASS** (4/4 incl. non-carried consent & separate Recovery record), `:app:lintDebug` **PASS** (0 errors), `:app:connectedDebugAndroidTest` **PASS** (4/4 on Samsung Galaxy F05 `SM-E055F`, Android 16), `:app:installDebug` **PASS**. |
| [7](implementation.md#phase-7) | Share receiver, restore test and accessibility observations | Not run | — |
| [8](implementation.md#phase-8) | Clean build, independent walkthrough and handoff | Not run | — |

## Regression results

| ID | Phase | Check | Status | Observed result and evidence |
|---|---|---|---|---|
| T01–T12 | 2–5 | Run/Walk, Ghost Cue, Windows, Room, Demo | Pass | Verified in `:engine:test` & `RoomPersistenceAndDemoIsolationTest` |
| T13 | 6 | Tempo-only override | Pass | `Phase6TimersTest.t13_moderateCurlTempoOnlyCancelsQueuedBreathAndHeavyUnsureCannotEnableBreathing` + `SessionViewModelTest` (zero stray breath cues; Heavy & Unsure blocked; consent never carries over) |
| T14 | 6 | Recovery ends at 60 active seconds | Pass | `Phase6TimersTest.t14_recoveryEndsExactlyAt60ActiveSecondsWithZeroExtraInhaleAndOneMsPauseBoundaryWorks` (0 s Inhale, 1 ms pause-before-change, 4 s Exhale once, 10 s Inhale, 60 s exact finish with zero extra Inhale; sensorless config passes) |
| T15–T16 | 7 | Share preview, backup restore, accessibility | Not run | — |

## Handoff decision

**Decision** — Phase 6 automated suite (`T13`, `T14`, 1 ms pause, sensorless config) and device install **PASS** on Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36). Ready for user walkthrough & approval to start Phase 7.
