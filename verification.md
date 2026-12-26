# TempoBreath verification record

[Build guide](implementation.md) · [Test definitions](implementation.md#regression-suite) · [Device protocol](implementation.md#physical-validation)

**Blank template.** Copy this file for a candidate, for example `verification-abc1234.md` at the repository root. Replace example values with observations. Keep raw recordings, phone identifiers, credentials and identifiable participant data out of Git. Use role initials and aggregate results here.

## Candidate

| Field | Record |
|---|---|
| Full code commit from `git rev-parse HEAD` | Pending |
| Build variant and engine configuration version | Pending |
| Android Studio, JDK, SDK and Gradle versions | Pending |
| Test dates and reviewer roles | Pending |
| Modes and device combinations claimed | Pending |
| Deferred scope and known problems | Pending |

Use **Not run**, **Pass**, **Fail**, **Blocked** or **Deferred**. A blocked result needs a reason. Deferred means omitted from this build's advertised scope. No row starts as a pass. If code changes during a retest, record the new commit and preserve the original result.

## Phase progress

| Phase | Evidence to attach or summarise | Status | Actual result or issue |
|---|---|---|---|
| [0](implementation.md#phase-0) | Second checkout, Gradle results, installed Home screen | Not run | — |
| [1](implementation.md#phase-1) | Reducer trace and Compose walkthrough | Not run | — |
| [2](implementation.md#phase-2) | Sensor trials, stationary check and loss of lock | Not run | — |
| [3](implementation.md#phase-3) | Real locked-screen session and independent onset measurements | Not run | — |
| [4](implementation.md#phase-4) | Played cycle indices and coverage cases | Not run | — |
| [5](implementation.md#phase-5) | Restart, retry, cascade deletion and simulator isolation | Not run | — |
| [6](implementation.md#phase-6) | Interval totals and tempo-only cancellation trace | Not run | — |
| [7](implementation.md#phase-7) | Share receiver, restore test and accessibility observations | Not run | — |
| [8](implementation.md#phase-8) | Clean build, independent walkthrough and handoff | Not run | — |

## Regression results

Use the stimuli and expected values in [T01–T16](implementation.md#regression-suite). In the last column give a test name, observed value or short reproduction reference. A successful Gradle command alone cannot establish that these tests exist or ran.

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

Repeat this section for each phone model, OS version, carry position, pace and output route. Write down whether the screen was locked, power saving was enabled and airplane mode was active. During a Both test, measure sound and vibration separately.

| Step trial | Independent count | App count | Absolute error | Pass condition |
|---|---:|---:|---:|---|
| 1 | 100 | — | — | ≤5% |
| 2 | 100 | — | — | ≤5% |
| 3 | 100 | — | — | ≤5% |
| Stationary for 60 s | 0 | — | Report count | No false lock |

For a nonzero reference, error percentage is `100 × abs(appCount − reference) / reference`. Never average away a failed trial. Describe any false stationary steps even when lock was never obtained.

| Timing observation | Result | Proposed criterion |
|---|---|---|
| Independent measurement method and sync reference | — | Same timebase for cue and foot contact |
| Intended cues after planned quiet cycles are removed | — | At least 50 |
| Matched, missed and duplicate events | — | Matched + missed equals intended. Duplicates = 0. |
| Miss rate | — | 100 × missed / intended ≤5% |
| Median absolute timing error | — | ≤60 ms |
| 95th percentile absolute timing error | — | ≤120 ms |
| Stale prompts after pause, stop or route loss | — | 0 |
| Time to restore guidance after signal loss | — | Record delay and verify fresh lock |
| Battery change and sensor gaps over 20 min locked | — | Record percentage points and gap count |
| Final route status | Not run | List restrictions for failed or unmeasured routes |

For each matched ordinal subtract intended footfall time from observed onset time in milliseconds. Positive means late. Use the absolute values for the two thresholds. Sort the errors and take the middle value or mean of the two middle values for the median. For p95 use the value at one-based position `ceil(0.95 × matched)`. With no matched cues leave timing unverified. Record misses separately. Never replace an unobserved output with its scheduled timestamp.

## Failed check and retest

- Check ID, commit, mode and conditions —
- Smallest sequence that reproduces it —
- Expected behaviour and actual observation —
- Effect on users and temporary restriction —
- Owner, issue link and fix commit —
- Retest result and adjacent checks rerun —

## Handoff decision

- [ ] The tested commit and install instructions work on a second checkout.
- [ ] Every shipped mode has evidence. Deferred or unverified combinations are declared.
- [ ] The live demonstration and labelled simulator are clearly distinguished.
- [ ] No open cancellation, data loss, privacy or tempo-only failure affects the delivered build.
- [ ] A second teammate reviewed the results and repeated the walkthrough.

**Decision** — Pending. Record ready, limited demo or blocked, with the reasons and remaining work.
