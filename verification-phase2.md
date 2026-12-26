# TempoBreath verification record — Phase 2

[Build guide](implementation.md) · [Test definitions](implementation.md#regression-suite) · [Device protocol](implementation.md#physical-validation)

Working verification record for Phase 2 (template [verification.md](verification.md) kept unmodified).

## Candidate

| Field | Record |
|---|---|
| Full code commit from `git rev-parse HEAD` | Base `b19b125` + uncommitted Phase 0–2 changes |
| Build variant and engine configuration version | `debug` · `EngineConfig.version = "v1"` (`passband 0.7–3.5 Hz`, `minPeak 0.45 m/s²`, `dup 280 ms`, `intervals 300–1200 ms`, `6-interval MAD/med ≤ 0.12`) |
| Android Studio, JDK, SDK and Gradle versions | Gradle `8.13` wrapper · AGP `8.10.1` · Kotlin `2.1.21` · KSP `2.1.21-2.0.1` · JDK `17.0.11` (JBR) · Android SDK Platform `36` |
| Test dates and reviewer roles | 2026-12-26 · Phase 2 automated + live sensor smoke verification |
| Modes and device combinations claimed | Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36), front pocket normal walk (`101`, `97`, `96` — PASS ≤5%). Slow (`106`, 6.0% FAIL) and fast (`93`, 7.0% FAIL) need tuning; 60 s stationary trial **UNTESTED**. |
| Deferred scope and known problems | On `EngineConfig v1`: slow front-pocket trial over-counted (`106`, 6.0% > 5% gate), fast front-pocket trial under-counted (`93`, 7.0% > 5% gate), and casual hand-waving triggers raw step peaks (unsupported carry position; threshold `0.45 m/s²` is sensitive). 60 s stationary observation still **UNTESTED**. |

## Phase progress

| Phase | Evidence to attach or summarise | Status | Actual result or issue |
|---|---|---|---|
| [0](implementation.md#phase-0) | Second checkout, Gradle results, installed Home screen | Pass (local + device; 2nd checkout pending commit) | All local & device checks pass on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [1](implementation.md#phase-1) | Reducer trace and Compose walkthrough | Pass | 10 `:engine` tests, 3 `:app` unit tests, and 2 connected Compose tests pass on Samsung Galaxy F05 (`SM-E055F`, Android 16). |
| [2](implementation.md#phase-2) | Sensor trials, stationary check and loss of lock | Partial (normal walk PASS; slow & fast FAIL on `v1`; 60 s stationary UNTESTED) | Automated tests (`20` engine + `3` app + `3` connected) **PASS**. Galaxy F05 front-pocket `EngineConfig v1`: normal `101` (1%), `97` (3%), `96` (4%) **PASS**; slow `106` (6% **FAIL**); fast `93` (7% **FAIL**); casual hand-waving counts peaks (unsupported hand-held motion, sensitive `0.45 m/s²` floor). 60 s stationary check **UNTESTED**. |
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
| T04 | 2–3 | Signal gap, late delivery and relock | Pass (Phase 2 detector + controller boundary) | `StepDetectorTest.t04_stopStepsDeliverLateSamplesThenResumeThroughSessionController`, `pauseDropsLockAndResumeRequiresSixFreshIntervalsWithoutBurst`, `staleBatchOver250MsLateDropsLockAndProducesNoBurst`, `independentWatchdogDropsLockWhenCallbacksStopCompletely` |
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

## Device trials — Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36)

**Front-pocket trials (Samsung Galaxy F05, Android 16 / API 36, `EngineConfig v1`):**

| Step trial | Independent count | App count | Absolute error | Pass condition |
|---|---:|---:|---:|---|
| 1 (Front pocket, normal walk) | 100 | 101 | 1.0% (PASS) | ≤5% |
| 2 (Front pocket, normal walk) | 100 | 97 | 3.0% (PASS) | ≤5% |
| 3 (Front pocket, normal walk) | 100 | 96 | 4.0% (PASS) | ≤5% |
| Slow effort trial | 100 | 106 | 6.0% (FAIL) | ≤5% |
| Fast effort trial | 100 | 93 | 7.0% (FAIL) | ≤5% |
| Stationary for 60 s | 0 | UNTESTED | UNTESTED | No false lock |

**Additional observation (`EngineConfig v1`):** Standing still while waving the phone in the air triggers step counts (unsupported carry position; linear accelerometer magnitude cannot distinguish periodic hand waves from footfalls, and `minPeakThresholdMps2 = 0.45 m/s²` is low enough to pick up gentle waves and secondary slow-walk bounces).

## Failed check and retest

- **Check ID / config:** Phase 2 slow & fast front-pocket trials on `EngineConfig v1` (`Samsung Galaxy F05`, Android 16).
- **Observed:** Slow = `106/100` (`6.0%` error, +6 extra steps); Fast = `93/100` (`7.0%` error, -7 missed steps); casual hand-waving registers peaks.
- **Suspected causes:** (1) `minPeakThresholdMps2 = 0.45 m/s²` is slightly too low (admitting soft secondary toe-off ripples during slow walks and gentle hand waves); (2) `adaptiveNoiseMultiplier = 0.55` + `3.5 Hz` LP raises the adaptive floor too much during high-impact fast steps, hiding softer opposite-leg steps.
- **Proposed next step:** Version `EngineConfig` to `v1.1` (adjust threshold/adaptive multiplier cleanly, confirm on synthetic fixtures, and retest slow, fast, normal, and 60 s stationary trials on Galaxy F05).
- **Retest config (`v1.1`):** `minPeakThresholdMps2 = 0.65` (from `0.45`), `adaptiveNoiseMultiplier = 0.40` (from `0.55`), `passbandHighHz = 4.2` (from `3.5`). Synthetic fixture tests updated/verified; physical Galaxy F05 slow, fast, normal, and 60 s stationary retest trials are **UNTESTED** until run on the phone.

## Handoff decision

- [ ] The tested commit and install instructions work on a second checkout.
- [ ] Every shipped mode has evidence. Deferred or unverified combinations are declared.
- [ ] The live demonstration and labelled simulator are clearly distinguished.
- [ ] No open cancellation, data loss, privacy or tempo-only failure affects the delivered build.
- [ ] A second teammate reviewed the results and repeated the walkthrough.

**Decision** — Normal front-pocket trials **PASS** (`101`, `97`, `96`), while slow (`106`, 6%) and fast (`93`, 7%) **FAIL** the ≤5% gate on `EngineConfig v1` and require parameter tuning (`v1.1`) plus a 60-second stationary observation.
