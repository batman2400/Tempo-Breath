# TempoBreath verification record — Phase 5

[Build guide](implementation.md) · [Test definitions](implementation.md#regression-suite) · [Device protocol](implementation.md#physical-validation)

Working verification record for Phase 5 (template [verification.md](verification.md) kept unmodified).

## Candidate

| Field | Record |
|---|---|
| Full code commit from `git rev-parse HEAD` | Base `b19b125` + uncommitted Phase 2–5 changes |
| Build variant and engine configuration version | `debug` · `EngineConfig.version = "v1.2"` · Room schema `v1` exported |
| Android Studio, JDK, SDK and Gradle versions | Gradle `8.13` wrapper · AGP `8.10.1` · Kotlin `2.1.21` · KSP `2.1.21-2.0.1` · JDK `17.0.11` (JBR) · Android SDK Platform `36` |
| Test dates and reviewer roles | 2026-12-26 · Phase 5 Room persistence, DataStore, backup rules & S13 demo verification |
| Modes and device combinations claimed | Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36): Run/Walk (persisted to Room), History (`S09`), Settings (`S11`), isolated 70 s Demo (`S13`). Gym (`S05`), Recovery (`S06`), and Share (`S10`) land in Phases 6–7. |
| Deferred scope and known problems | Front-pocket step timing remains less optimal than in-hand per user's Phase 4 report (open physical calibration item). Share cache deletion repeat lands after Phase 7 adds `S10`. |

## Phase progress

| Phase | Evidence to attach or summarise | Status | Actual result or issue |
|---|---|---|---|
| [0](implementation.md#phase-0) | Second checkout, Gradle results, installed Home screen | Pass (local + device; 2nd checkout pending commit) | Verified on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [1](implementation.md#phase-1) | Reducer trace and Compose walkthrough | Pass | Verified on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [2](implementation.md#phase-2) | Sensor trials, stationary check and loss of lock | Retest pending (`v1.2`) | Front-pocket vs in-hand calibration open for physical validation. |
| [3](implementation.md#phase-3) | Real locked-screen session and independent onset measurements | In progress (automated T01–T07 PASS; physical onset timing UNTESTED) | Independent physical onset measurement remains **UNTESTED**. |
| [4](implementation.md#phase-4) | Played cycle indices and coverage cases | Pass (automated T07–T11 PASS; live pocket walk noted suboptimal) | `T07`–`T11` pass. |
| [5](implementation.md#phase-5) | Restart, retry, cascade deletion and simulator isolation | Pass | `:engine:test` **PASS** (34/34 incl. `DemoScriptTest`), `:app:testDebugUnitTest` **PASS** (3/3), `:app:lintDebug` **PASS** (0 errors), Room schema `1.json` exported, `:app:connectedDebugAndroidTest` **PASS** (4/4 on Samsung Galaxy F05 `SM-E055F`, Android 16: `HomeHeadingTest` `6.939s`, `Phase1WalkthroughTest` `5.585s`, `RoomPersistenceAndDemoIsolationTest` `0.236s`, `SensorDiagnosticsTest` `2.465s`), `:app:installDebug` **PASS**. (Share cache deletion repeat lands in Phase 7.) |
| [6](implementation.md#phase-6) | Interval totals and tempo-only cancellation trace | Not run | — |
| [7](implementation.md#phase-7) | Share receiver, restore test and accessibility observations | Not run | — |
| [8](implementation.md#phase-8) | Clean build, independent walkthrough and handoff | Not run | — |

## Regression results

| ID | Phase | Check | Status | Observed result and evidence |
|---|---|---|---|---|
| T01–T05 | 2–3 | Scheduler, detector, permissions | Pass | Verified in `:engine:test` |
| T06 | 3, 5 | One owner, one save and cancelled output (Room) | Pass | `RoomPersistenceAndDemoIsolationTest` PASS on Galaxy F05 (`0.236s`) |
| T07–T10 | 3–4 | Timing, Ghost Cue, bounds, suppression | Pass | Verified in `:engine:test` |
| T11 | 4–5 | Pauses and interrupted records (Room) | Pass | `Phase4GhostAndWindowsTest` + `RoomPersistenceAndDemoIsolationTest` PASS on Galaxy F05 |
| T12 | 5, 7 | Demo isolation, retry and deletion (Room; repeat with share cache in Phase 7) | Pass (Room; repeat share cache in Phase 7) | `DemoScriptTest` + `RoomPersistenceAndDemoIsolationTest` PASS on Galaxy F05 |
| T13–T16 | 6–7 | Future phases | Not run | — |

## Handoff decision

**Decision** — Phase 5 **PASS** on Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36); Core Prototype Checkpoint achieved (live tracking, Ghost Cue, Room persistence, DataStore settings, backup exclusions, and isolated 70 s Demo). Ready for user approval to start Phase 6.
