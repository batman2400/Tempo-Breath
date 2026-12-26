# TempoBreath verification record — Phase 1

[Build guide](implementation.md) · [Test definitions](implementation.md#regression-suite) · [Device protocol](implementation.md#physical-validation)

Working verification record for Phase 1 (template [verification.md](verification.md) kept unmodified).

## Candidate

| Field | Record |
|---|---|
| Full code commit from `git rev-parse HEAD` | Base `b19b125` + uncommitted Phase 0 & Phase 1 changes |
| Build variant and engine configuration version | `debug` · `EngineConfig.version = "v1"` |
| Android Studio, JDK, SDK and Gradle versions | Gradle `8.13` wrapper · AGP `8.10.1` · Kotlin `2.1.21` · KSP `2.1.21-2.0.1` · JDK `17.0.11` (JBR) · Android Studio / SDK 36: **Downloading / not yet installed** |
| Test dates and reviewer roles | 2026-12-26 · Phase 1 pure `:engine` verification |
| Modes and device combinations claimed | Synthetic Run/Walk test path only (in-memory fake store; live sensing starts in Phase 2) |
| Deferred scope and known problems | `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:connectedDebugAndroidTest` (`HomeHeadingTest`, `Phase1WalkthroughTest`), and `:app:installDebug` are **UNTESTED** pending Android Studio + SDK 36 installation. |

## Phase progress

| Phase | Evidence to attach or summarise | Status | Actual result or issue |
|---|---|---|---|
| [0](implementation.md#phase-0) | Second checkout, Gradle results, installed Home screen | Blocked | `:engine:test`, `projects`, `--version` PASS; `:app` SDK/install/second checkout pending Android Studio + SDK 36. |
| [1](implementation.md#phase-1) | Reducer trace and Compose walkthrough | Blocked | `:engine:test` **PASS** (10/10 executed: `EngineInfoTest`, 6 `SessionReducerTest` cases, 3 `SessionControllerTest` cases including 150 spm 19 s + 21 s = 40 s walk, stale event rejection, zero queued cues after cancel, idempotent save/retry, confirmed discard). `:app` compilation, `SessionViewModelTest`, and `Phase1WalkthroughTest` are **UNTESTED** pending Android Studio + SDK 36 + emulator/device. |
| [2](implementation.md#phase-2) | Sensor trials, stationary check and loss of lock | Not run | — |
| [3](implementation.md#phase-3) | Real locked-screen session and independent onset measurements | Not run | — |
| [4](implementation.md#phase-4) | Played cycle indices and coverage cases | Not run | — |
| [5](implementation.md#phase-5) | Restart, retry, cascade deletion and simulator isolation | Not run | — |
| [6](implementation.md#phase-6) | Interval totals and tempo-only cancellation trace | Not run | — |
| [7](implementation.md#phase-7) | Share receiver, restore test and accessibility observations | Not run | — |
| [8](implementation.md#phase-8) | Clean build, independent walkthrough and handoff | Not run | — |

## Regression results

| ID | Phase | Check | Status | Observed result and evidence |
|---|---|---|---|---|
| T01 | 3 | 3:2 indices and deadlines | Not run | — |
| T02 | 3 | All four pattern rates | Not run | — |
| T03 | 3 | Pattern switch on next inhale | Not run | — |
| T04 | 2–3 | Signal gap, late delivery and relock | Not run | — |
| T05 | 3 | Denials and absent accelerometer | Not run | — |
| T06 | 3, 5 | One owner, one save and cancelled output | Not run | — |
| T07 | 3–4 | Half-step and full-step timing errors | Not run | — |
| T08 | 4 | Ghost Cue and manual restoration | Not run | — |
| T09 | 4 | Inclusive stability bounds | Not run | — |
| T10 | 4 | Coverage and suppressed percentages | Not run | — |
| T11 | 4–5 | Pauses and interrupted records | Not run | — |
| T12 | 5, 7 | Demo isolation, retry and deletion | Not run | — |
| T13 | 6 | Tempo-only override | Not run | — |
| T14 | 6 | Recovery ends at 60 active seconds | Not run | — |
| T15 | 7 | Share preview, receiving app and restore | Not run | — |
| T16 | 7 | Accessibility and route changes | Not run | — |

## Device trials

**Status:** UNTESTED — no physical Android device or emulator runs executed yet.

## Handoff decision

- [ ] The tested commit and install instructions work on a second checkout.
- [ ] Every shipped mode has evidence. Deferred or unverified combinations are declared.
- [ ] The live demonstration and labelled simulator are clearly distinguished.
- [ ] No open cancellation, data loss, privacy or tempo-only failure affects the delivered build.
- [ ] A second teammate reviewed the results and repeated the walkthrough.

**Decision** — Pending (Phase 1 engine tests pass; `:app` build/lint/Compose walkthrough awaiting Android Studio + SDK 36).
