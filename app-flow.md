# TempoBreath app flow

[Architecture](architecture.md) · [Implementation](implementation.md) · [UI and UX](ui-ux.md)

Use this file for navigation, controls and interruption handling. A route describes what the user sees. The session state describes what can run. Changing screens must never create a second controller or silently change a live session into a demo.

## Navigation map

```mermaid
flowchart TD
    Launch --> Exists{Controller active?}
    Exists -->|Yes| Rejoin[Return to current screen]
    Exists -->|No| First{First launch?}
    First -->|Yes| W[S01 Welcome]
    First -->|No| H[S02 Home]
    W --> H
    H --> R[S03 Run setup]
    R --> Check{Ready?}
    Check -->|Yes| Live[S04 Run or Walk]
    Check -->|No| Err[S12 Attention]
    Err -->|Resolve or cancel| R
    H --> G[S05 Gym setup and timer]
    H --> B[S06 Recovery setup and timer]
    H --> D[S13 Demo]
    D -->|Exit and discard| H
    H --> Pref[S11 Settings]
    H --> Hist[S09 History]
    Hist -->|Open| Sum[S08 Summary]
    Live -->|Pause| P[S07 Paused]
    G -->|Pause| P
    B -->|Pause| P
    P -->|Resume original mode| Rejoin
    P -->|Discard confirmed| H
    P -->|Finish| Save[Save once]
    Live -->|Finish| Save
    G -->|Finish or complete| Save
    B -->|Finish or complete| Save
    Save -->|Committed| Sum
    Save -->|Failed| Retry[S12 Retry save]
    Retry -->|Retry same ID| Save
    Retry -->|Discard confirmed| H
    Sum --> Share[S10 Share preview]
    Share --> Sum
    Sum -->|Optional new session| B
    Sum -->|Done| H
```

### Route contracts

| ID | Destination and arguments | Back behaviour |
|---|---|---|
| S01 | `welcome` on first launch | Leave without marking complete. Continue sets the flag. |
| S02 | `home` | Leave app. No live start from a background intent. |
| S03 | `setup/run` with editable draft | Stop preview, discard draft and return Home. |
| S04 | `run/{id}` with live owner | Pause immediately and show S07. Device lock alone keeps live tracking active. |
| S05 | `gym/setup` then `gym/{id}` | Setup returns Home. Active timer pauses. |
| S06 | `recovery/setup` then `recovery/{id}` | Setup returns to its origin. Active timer pauses. |
| S07 | `paused/{id}` | Remain paused. Offer Resume, Finish and confirmed Discard. |
| S08 | `summary/{id}` loaded from Room | Return to History when opened there, otherwise Home. Never return to a finished workout. |
| S09 | `history` | Return Home. Missing or deleted records return to refreshed History. |
| S10 | `share/{id}` for saved, finished sessions | Close preview and return to summary. Remove unused preview files. |
| S11 | `settings` | Persist confirmed preferences and return Home. |
| S12 | `attention(reason, origin)` sheet or panel | Return to the initiating screen with input intact. A pending save stays visible until resolved. |
| S13 | `demo` with isolated in-memory state | Stop all outputs, discard demo and return Home. |

Pass IDs through navigation. Look up the owner or persisted session before rendering. Reject stale notification actions. If an owner is missing, route to History or Home with an explanation. Never reconstruct a live session from URL arguments.

## Session reducer

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Preparing: Start
    Preparing --> Idle: Cancel or validation failure
    Preparing --> Finding: Live or demo ready
    Preparing --> Timing: Timer ready
    Finding --> Guiding: Six reliable intervals
    Guiding --> Finding: Confidence lost
    Guiding --> Paused: Pause or route loss
    Finding --> Paused: Pause or interruption
    Timing --> Paused: Pause or app hidden
    Paused --> Finding: Resume step mode
    Paused --> Timing: Resume timer
    Guiding --> Ending: Finish
    Finding --> Ending: Finish
    Timing --> Ending: Complete or finish
    Paused --> Ending: Finish
    Paused --> Idle: Confirm discard
    Ending --> Idle: Demo exit
    Ending --> Saving: Real session
    Saving --> Saved: Commit
    Saving --> SaveFailed: Write failure
    SaveFailed --> Saving: Retry
    SaveFailed --> Idle: Confirm discard
    Saved --> Idle: Summary opened
```

The reducer accepts only transitions valid for the current ID and state. Stop and pause cancel output before any navigation, database operation or confirmation. Commands arriving after Ending are ignored except a matching save result. The UI disables repeated Start and Finish taps. An explicit demo exit is allowed from every demo state and bypasses saving.

## Run/Walk journey

1. **Choose.** Home → Run/Walk → S03. Choose 3:4, 2:3, 3:2 or 2:2. Choose Audio, Haptic or Both. Preview, then stop the sample. The preview creates no session.
2. **Prepare.** Start freezes the draft. Check accelerometer and selected outputs. Request only required permissions. For a live health service on Android 14+ obtain activity recognition first. Explain notification access independently. If permission is refused, show S12 and keep setup intact.
3. **Acquire.** Start the foreground service from the visible screen. Initialise channels and live record, then enter Finding. Time counts from this point. The phone waits for six reliable step intervals. If still searching after 10 seconds show placement guidance. The user may finish even without a lock.
4. **Guide.** At the next predicted step issue the first inhale and enter the selected cycle. Update the ratio at the next inhale when changed. The Ghost Cue schedule and thresholds are defined in [Architecture](architecture.md). Full cues resets fading. Show a pending change if the selected boundary has yet to occur.
5. **Recover.** On unreliable motion return to Finding and clear pending cues. Count this time in coverage. Use fresh intervals before a new inhale. A deliberate Pause instead freezes active time, ends the window segment and releases the live service resources.
6. **End.** Finish stops playback immediately, closes the current segment and saves complete windows once. Replace the workout routes with S08. Offer Recovery as a fresh session. Back never replays a cue.
7. **Return.** Reopening the app while the service runs reattaches to S04. Notification actions are Pause, Full cues and Finish. Tapping the notification opens the current workout. A notification Finish saves silently and opens the saved result on the next foreground visit. After Pause reopen the app for S07 and explicit resume.

## Other journeys

**Gym** — S02 → S05 setup → exercise, durations, interval count and effort → optional preview → Start. Heavy and Unsure disable the breathing toggle. Moderate permits opt-in. Each interval begins with Lower and ends after Lift. Count completed intervals only. Tempo only is immediate and irreversible for this session. Finish or the final deadline opens the saved timer summary. Start Recovery creates an independent ID.

**Recovery** — From Home or a finished Run/Walk or Gym summary, open S06 setup. Start a 60-second timer. Inhale for 4 s, exhale for 6 s and repeat six times. Pause freezes the exact remaining duration. Resume restores the phase without duplicating its cue. Finish early saves elapsed time and completed cycles. Hide the Recovery shortcut on a Recovery summary.

**Demo** — S02 → Try the demo → S13 → Play. Use a fixed 3:2 script with Ghost Cue on. Emit steps at 120 spm for 30 s, 150 spm for 20 s, no steps for 5 s, then 120 spm for 15 s. Model a healthy input heartbeat while steps are present. At 70 s stop and offer Restart or Exit. Keep the demo label visible on pause, background return and finish. Restart invalidates the old generation. Never request motion permission, save, share or fall back from failed live sensing into demo.

**History and sharing** — S09 → select a finished item → S08 → Preview share card → S10 → Share → Android chooser → S08. Cancel has no external effect. Delete requires confirmation and removes the item, windows and local preview. Interrupted items allow inspecting duration and deleting only. Settings → Clear history requires confirmation and is unavailable during active or pending-save states.

## Interruptions and recovery

| Event | Immediate response | Way forward |
|---|---|---|
| No accelerometer, denied activity access or failed service start | S12 explains which prerequisite failed. Release partial resources. | Retry, open system settings after permanent denial, or return Home for a timer. |
| Notification access denied | Explain that drawer actions may be hidden. | Continue with in-app controls or open settings. Still post the service notification. |
| Audio unavailable before Start | Disable that route and explain. | Choose a working alternative explicitly or cancel. |
| Headset loss, call, focus loss or missing output during a session | Silence both channels, freeze active time and enter S07. | Confirm the current route and Resume. No automatic speaker fallback. |
| Screen locks or app is hidden | Keep live Run/Walk active. Pause Gym, Recovery and demo. | Rejoin the existing owner. Timer and demo require Resume. |
| Rotation or Activity recreation | Retain one owner and current generation. | Recollect state without repeating a prompt. |
| Process killed | On next launch mark orphaned active records interrupted. | Show saved checkpoint and Delete. A new Start always gets a fresh ID. |
| Final write fails | Show “Session hasn’t been saved” with volatile counts. | Retry the same transaction or confirm discard. Explain that closing may lose the data. |
| Share renderer or chooser fails | Retain the saved summary and remove temporary output when safe. | Retry or cancel. No duplicate records. |

## Handoff walkthrough

Walk through these paths with a teammate before calling the prototype ready. Record the matching [test IDs](implementation.md) and build revision.

- **Normal** — Start offline, walk for at least a minute, change pace, restore cues, lock the screen, finish and reopen the result.
- **Weak signal** — Stop moving, verify silence, resume movement, then finish with low coverage. Check that no unsupported score appears.
- **Control** — Pause during a quiet cycle, resume and check the first inhale. Disconnect the audio route and verify explicit recovery.
- **Privacy** — Finish the demo and compare History before and after. Cancel a share and delete a real test session.
- **Timers** — Switch a moderate set to tempo only, verify the queued breath cue is gone, then start a separate Recovery and pause it mid-phase.
