# TempoBreath architecture

**Android prototype · Team FADE · Design v1**

[Implementation](implementation.md) · [UI and UX](ui-ux.md) · [App flow](app-flow.md) · [Revised proposal](TempoBreath_Proposal_Revised.docx)

The first build should let someone walk with a phone in a front pocket, hear or feel prompts change with their steps, stop, and understand the saved summary offline. The app estimates movement. It has no observation of breathing, left or right foot, exercise load or completed reps.

This file owns the signal, timing, storage and scoring rules. Numbers below are starting parameters to validate with real devices. Keep them in one versioned `EngineConfig`. No device performance has been established.

## Boundaries

Build one Kotlin application with Jetpack Compose, a pure Kotlin engine and small Android adapters. Use constructor injection and a single application container. Keep the engine free of Android clocks, UI, storage and audio APIs so recorded traces and a virtual clock can exercise it.

```mermaid
flowchart TD
    UI[Compose and notification actions] --> CTRL[Session controller]
    HW[Accelerometer] --> DET[Step detector]
    TRACE[Test motion replay] --> DET
    DET --> STEP[Step event and confidence]
    SIM[Labelled demo generator] --> STEP
    STEP --> CTRL
    CTRL --> PH[Run phase tracker or mode timer]
    PH --> GATE[Ghost Cue and mode rules]
    GATE --> OUT[Deadline queue]
    OUT --> DEV[Audio and haptic adapters]
    CTRL --> WIN[Live cadence windows]
    WIN --> DATA[Real session repository]
    CTRL --> DATA
    DATA --> DB[(Room)]
    DB --> HISTORY[History and share preview]
    CTRL --> UI
```

| Boundary | Contract |
|---|---|
| Session controller | One serial event loop owns the state machine in [App flow](app-flow.md). Validate commands against session ID and current state. Expose immutable `StateFlow<SessionUiState>`. |
| Live Run/Walk | A started and bound health foreground service owns the loop, sensor listener, output and ongoing notification. Activity recreation reattaches by ID. |
| Gym, Recovery and demo | One foreground-only controller uses the same engine interfaces. Pause when the app leaves the foreground, including screen lock. Preserve across configuration change. |
| Step source | Exactly one of live accelerometer, synthetic steps or test-only replay. Demo cannot switch to live inside a session. Only live Run/Walk enters the scoring engine. |
| Repository | Receives real sessions only. Inject an in-memory discard repository for demo and tests. Reject demo at every persistent boundary. |

Run the event loop on a dedicated dispatcher. Send database work to IO. Keep sensor callbacks short, copy samples immediately and use a bounded queue. On overflow invalidate confidence and flush stale work. Deliver state changes immediately and throttle display-only cadence updates to 4 Hz. Never schedule cues from recomposition.

## Event and time contracts

```kotlin
data class Sample(val tNs: Long, val x: Float, val y: Float, val z: Float)
data class Step(val index: Long, val tNs: Long, val periodNs: Long, val locked: Boolean)
data class Cue(val sessionId: String, val generation: Long, val cycle: Long,
               val phase: Phase, val intendedStep: Long?, val targetNs: Long)
data class Counts(val complete: Int, val measured: Int, val steady: Int)
```

Use nanoseconds since boot for live decisions, using `SensorEvent.timestamp` and `elapsedRealtimeNanos()`. Wall time serves history only. Record sensor arrival separately from event time. Translate remaining duration to the scheduler clock at enqueue and check monotonic time again at dispatch. Never store boot-relative deadlines for a later launch.

### Detect, lock and recover

1. Request 20,000 µs between samples with no intentional batching. Check actual timestamps. Compute acceleration magnitude, remove gravity with a running baseline and smooth the residual. Start with a 0.7–3.5 Hz passband. Compare adaptive local peaks against recent noise and suppress duplicates within 280 ms.
2. Start with accepted step intervals of 300–1,200 ms. A candidate outside that range breaks the chain. Lock after six consecutive plausible intervals whose median absolute deviation divided by their median is at most 0.12. Estimate period using their median. Cadence in steps/min is `60e9 / periodNs`. Test for half and double counts against independent footfalls.
3. Lose lock on invalid intervals, excessive dispersion, a sensor delivery gap over 250 ms, a sample arriving over 250 ms late, or no step for 1.6 estimated periods. A watchdog must run even if no callback arrives. Cancel output, invalidate the current scoring window, reset the detector and acquire six fresh intervals. Never expand old events into a burst.
4. Validate front pocket first. Treat waist belt, armband and firm hand hold as experimental until each passes the same tests. Report device, operating system and position together.

### Schedule by step identity

Use one predicted step ahead. After lock, anchor the next predicted step as index zero of a new pattern. With inhale `a` and exhale `b`, compute `offset = (nextIndex - anchor) mod (a + b)`. Offset zero starts inhale and offset `a` starts exhale. Other steps are silent. A 3:2 pattern cues indices 0, 3, 5, 8, 10. Odd cycle lengths alternate the starting foot only if steps alternate and detection stays correct.

- Predict the next onset from the last step timestamp plus period. Apply only a measured route-specific lead time, initially zero. If the output path cannot meet a one-step horizon, mark it unsupported for precise sync and offer a tested alternative. A dispatch timestamp cannot establish audible onset.
- Keep at most one pending boundary per output. Deduplicate by session, generation, cycle, phase and channel. Drop commands over 80 ms late. On pause, stop, loss, route change or safety switch, advance generation, cancel pending jobs, stop active sounds and vibration, and reject callbacks with an old token.
- Keep the count moving during silent cycles. Ghost Cue starts full. For each completed cycle compare the latest period with the period at cycle start. With lock throughout and drift ≤5%, advance the stable streak. After 4 stable cycles play one in two, after 8 play one in four. Start each new density with a played cycle. Decide once per cycle for both transitions. Reset the streak on larger drift or lock loss. Resume full prompts at the next inhale. **Full cues** disables fading for the rest of the session unless re-enabled.
- Apply a ratio change at the next inhale and reset the pattern and fade streak there. Show the pending choice until then. Pause and loss discard partial cycles. On reacquisition start a new inhale with full guidance.

### Timers

Gym runs a selected exercise template for N timed intervals. Each has lowering and lifting phases, timed from absolute monotonic deadlines. Offer only a curl and squat in v1. The user must explicitly choose moderate effort to enable optional breathing cues. Heavy or unsure forces tempo only. Default to tempo only on every new setup. Switching to tempo only takes effect immediately and removes outstanding breath prompts. Timer and neutral cues continue. Re-enabling breath guidance requires a new session.

Recovery offers six cycles of 4 s in and 6 s out. Pause freezes remaining phase time. On resume continue the remaining time without replaying elapsed boundaries. After a long scheduler stall pause for explicit resume. Both timers are optional and can finish early.

## Cadence stability v1

This metric answers “How often did my pace stay close to its recent value?” It cannot establish cue synchronisation or breathing adherence. Measure output timing separately in [Implementation](implementation.md).

1. Partition each unpaused live segment from Start or Resume into half-open intervals of 10 s. Count every complete interval, including acquisition and lost signal. Discard a partial tail at pause or finish. Never bridge pauses.
2. At the opening boundary take the six latest consecutive valid step intervals ending strictly before it from the current uninterrupted lock. Freeze `target = 60e9 / median(intervalsNs)`. A missing target makes the window unmeasured. The first window of a segment therefore contributes only to coverage's denominator.
3. Require lock throughout and at least six steps inside the window. Use `observed = 60e9 × (count - 1) / (lastNs - firstNs)`. Count as measured, then steady if `abs(observed - target) ≤ 0.05 × target`. Compare before rounding. Intentional pace changes can lower this descriptive value. Never slow the live scheduler to match the frozen target.
4. Let C, M and S be complete, measured and steady counts. Enforce `0 ≤ S ≤ M ≤ C`. Coverage is M/C if C > 0. Show stability S/M only when M ≥ 3 and 5M ≥ 3C. Round percentages to the nearest integer for display only. Show counts even when suppressing percentages. C = 0 gets “Too short to measure”. M = 0 with C > 0 gets “Insufficient signal”. A pass with S = 0 is a real 0%.
5. Fading changes no scoring inputs. Timer, demo and interrupted sessions have no published score. Example C=5, M=3, S=2 gives 60% coverage and 67% stability. C=30, M=10, S=9 shows counts and 33% coverage only.

## Storage and lifecycle

| Store | Fields and constraints |
|---|---|
| Room `Session` | UUID primary key, mode, status (active, finished, interrupted), UTC start, active duration ms, configuration snapshot, algorithm version, nullable C/M/S and completed timer intervals. No demo mode in the stored enum. |
| Room `Window` | Composite key (session ID, ordinal), nullable target and observed spm, reason if unmeasured, steady flag if measured. Foreign key cascades on delete. |
| DataStore | Last Run/Walk ratio, cue preference, Ghost Cue preference, reduced motion and onboarding flag. Never retain gym effort consent. |
| Memory | Raw motion, short-lived step and cue timestamps, pending jobs, preview state and synthetic data. Test traces require a dedicated debug build and consent. |

Insert one active record after successful start. Checkpoint at completed windows or timer intervals. Commit final counts and status in one idempotent transaction. On process restart with no owner, mark unfinished records interrupted and offer deletion. Never resume sensing automatically. During save failures keep a volatile final summary and retry with the same ID.

No network, accounts, ads, cloud analytics, microphone, location or camera. Exclude databases, settings and files from cloud backup and device transfer using legacy and Android 12+ rules. Test restoration. Share a redacted cache image via `FileProvider` and one temporary read grant. Clean up expired previews and remove associated files on deletion. Copies already sent are outside app control.

## Platform references

Use Android’s [sensor guidance](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview), [non-wake-up event behaviour](https://developer.android.com/reference/android/hardware/Sensor#isWakeUpSensor()), [health service requirements](https://developer.android.com/develop/background-work/services/fgs/service-types#health), [Room](https://developer.android.com/training/data-storage/room) and [backup rules](https://developer.android.com/identity/data/autobackup) when implementing the adapters.
