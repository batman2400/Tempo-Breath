# TempoBreath UI and UX

[Architecture](architecture.md) · [Implementation](implementation.md) · [App flow](app-flow.md)

**Design goal** — A runner can set up a session with one hand, pocket the phone and follow prompts without looking down. At the end, the runner can tell which figures came from movement and where data is missing. These are proposed Compose screens for the first prototype.

## Visual system

Use a calm, high-contrast interface. A segmented arc represents the chosen pattern. Each segment is a step in Run/Walk or a second in Recovery. Never render a waveform that could be mistaken for measured breathing.

| Role | Light | Dark or active workout | Usage |
|---|---|---|---|
| Background | `#F5F8FA` | `#0B1924` | Full screen |
| Surface | `#FFFFFF` | `#142A38` | Sheets, summary groups |
| Primary text | `#112B38` | `#F3FAFC` | Headings and measurements |
| Secondary text | `#435D69` | `#B6CED8` | Units and help |
| Inhale and primary action | `#006B63` | `#61E6CF` | Up arrow and phase word |
| Exhale | `#2452A0` | `#91BCFF` | Down arrow and phase word |
| Attention | `#805000` | `#FFD380` | Signal loss, demo, tempo-only message |
| Destructive action | `#A51D32` | `#FFABB4` | Delete confirmation only |

Use white on dark primary buttons and dark ink on the bright mint button. Check actual contrast in both themes. Use system sans serif, tabular numerals and sentence case. Phase 40 sp bold, cadence 32 sp, title 24 sp, button and body 16 sp, supporting text 14 sp. Use a 4 dp grid, 20 dp horizontal gutters, 16 dp group spacing and 16 dp corner radius. Respect system bars. Primary actions are 56 dp high minimum with touch areas at least 48 × 48 dp.

Use Home, History and Settings as the only top-level destinations. Hide the bottom navigation during setup, workouts and save. Keep Pause and Finish pinned above the gesture area. Allow the rest to scroll on a small screen. Use text with icons. Never require a swipe, long press, countdown or colour recognition to stop cues.

## Core screens

The IDs match [App flow](app-flow.md). The mockups show content order for a typical 360 dp portrait phone. Values are examples.

```text
S02  Home                        S03  Run/Walk
┌──────────────────────────┐     ┌──────────────────────────┐
│ TempoBreath              │     │ ‹  Choose your rhythm    │
│                          │     │                          │
│ [ Start Run/Walk       ] │     │ Steps in / steps out     │
│ Timed to your steps      │     │  3:4   2:3  [3:2]  2:2   │
│                          │     │  3 steps in, 2 steps out │
│ Gym           Recovery   │     │                          │
│ Set a tempo   One minute │     │ Audio   Haptic   [Both]  │
│                          │     │ [ Preview cues ]         │
│ Try the demo             │     │ Ghost Cue           On   │
│                          │     │ Front pocket recommended │
│ Home   History   Settings│     │ [ Start Run/Walk       ] │
└──────────────────────────┘     └──────────────────────────┘

S04  Live                         S08  Saved summary
┌──────────────────────────┐     ┌──────────────────────────┐
│ Run/Walk           08:20 │     │ Run/Walk saved           │
│ 150 steps/min            │     │ 08:20 active             │
│                          │     │                          │
│       ↑ Inhale           │     │ Cadence stability    85% │
│       ● ● ○  · ·         │     │ 34 of 40 measured steady │
│       Step 2 of 3        │     │ Signal coverage      80% │
│                          │     │ 40 of 50 measured        │
│ 3:2     Ghost Cue  1 in 2│     │ How this is measured     │
│ [ Full cues ] [ Pattern ]│     │ [ Start Recovery ]       │
│                          │     │ [ Preview share card ]   │
│ [ Pause ]    [ Finish ]  │     │ [ Done ]                 │
└──────────────────────────┘     └──────────────────────────┘
```

### Entry and setup

- **S01 · Welcome.** “Follow prompts at your own pace. Your phone senses steps. It can’t tell how you breathe.” Explain local history and the ability to stop. One Continue button. No account or permissions at launch.
- **S02 · Home.** Make Run/Walk the largest action. Gym and Recovery each have a short timer description. Keep Try the demo visually separate. If a session exists replace Start with Return to session. Hide unfinished modes in partial builds.
- **S03 · Run/Walk setup.** Default to 3:2, Both when supported, and Ghost Cue on. Explain that Ghost Cue leaves whole cycles quiet as steps settle. Use the same phase order as the cue engine. Label 2:2 “Shortest cycle” and avoid prescribing ratios by intensity. Preview plays a single example at 120 steps/min, labelled “Sample pace”. Always offer Stop preview. Starting cancels preview.
- Show available channels and a human-readable reason beside disabled options. Ask for a working choice if neither channel is available. Never silently turn the speaker on. Show needed permission rationale only after Start.

### During a session

| Screen and state | Main content | Actions |
|---|---|---|
| S04 finding steps | “Finding your rhythm” and “Walk naturally with your phone in a front pocket.” Time runs. Cadence is a dash. | Pause, Finish |
| S04 guiding | Phase word, segmented arc, step within phase, cadence with units, time and ratio | Full cues, Pattern, Pause, Finish |
| S04 quiet cycle | “Quiet cycle” above the phase indicator. Show “1 in 2 cycles” or “1 in 4 cycles”. Keep visual counting. | Full cues restores at the next inhale. When fading is off, show Enable Ghost Cue. |
| S04 signal lost | “Steps unclear. Cues are off.” Offer “Check that your phone is secure.” Clear the last cadence and arc. | Reacquire automatically, Pause, Finish |
| S05 Gym | Exercise, Lower or Lift, seconds remaining, “Interval 3 of 8”. Add a permanent Tempo only label when active. | Tempo only when breathing is enabled, Pause, Finish |
| S06 Recovery | Inhale or Exhale, remaining seconds in phase, “Cycle 2 of 6”, elapsed time | Pause, Finish |
| S07 paused | Freeze duration. Name reason, such as “Headphones disconnected”. State the selected output route before resuming. | Resume, Finish, Discard with confirmation |
| S13 demo | Persistent amber “DEMO SIMULATOR ACTIVE” banner on every surface including pause. Synthetic cadence and stage label. | Play, Pause, Restart, Exit demo |

**S05 setup** offers Curl or Squat, lowering and lifting times from 1–5 seconds each, and 1–20 intervals. Default to 3 s lower, 2 s lift, 8 intervals. Ask Moderate, Heavy or Unsure, default Unsure. Enable the optional breathing switch only for Moderate. Explain “Tempo only. Follow the movement timer.” Never suggest detected effort or verified repetitions.

**S06 setup** shows “One minute · 4 seconds in, 6 seconds out” with Start Recovery and Back. Gym and Recovery include a cue selector, a preview and “Keep this screen open. Leaving pauses the timer.” Users can end early. A post-session Recovery starts its own record.

### Prompt vocabulary

| Event | Audible signal | Vibration | Visual |
|---|---|---|---|
| Inhale | Short spoken “In” | One 90 ms pulse | Up arrow and Inhale |
| Exhale | Short spoken “Out” | Two 55 ms pulses with 60 ms gap | Down arrow and Exhale |
| Tempo-only lift or lower | Neutral click, distinct pitch per phase | One short or one long pulse | Lift or Lower, no breath words |
| Quiet, lost, paused or stopped | Silence | None | Explicit state label |

Use locally bundled, original or licensed cues. In moderate Gym with breath cues enabled, pair Lower with In and Lift with Out for the two supported templates. Preview these mappings. Only one prompt plays per boundary. Tone and vibration length must be tested on target devices. No cue should depend on reading the display.

### Results and settings

- **S08 · Summary.** Use the [cadence rules](architecture.md) directly. “Steady” means average cadence within 5% of the recent reference across a ten-second window. Add “Changing speed can change this number. We measure steps only.” Include the actual fractions and coverage beside any percentage. Avoid grades, streak rewards and red failure indicators.
- When 9 of 10 measured windows are steady but only 10 of 30 are measured, show “Limited signal · 33% coverage” and both counts. Withhold stability. Use “Too short to measure” for zero complete windows or “Insufficient signal” for zero measured windows. Timer results show active duration and completed intervals or cycles only.
- **S09 · History.** Sort newest first. Row shows mode, local date, duration and interrupted marker where applicable. Empty copy “Your first saved session will appear here.” Tapping opens S08. Confirm deletion by mode and date. Explain that shared copies remain.
- **S10 · Share preview.** Display the exact image. Include mode, duration and eligible summary figures with their denominators. Omit names, timestamps, device details and identifiers. Cancel returns to S08. Share opens the system chooser. Never imply a recipient received it.
- **S11 · Settings.** Run defaults, cue preview, reduced motion, local storage explanation and clear history with confirmation. Make clear which changes apply to the next session.
- **S12 · Attention.** Use an inline message for recoverable setup problems, a sheet for required user choices and a persistent retry panel for failed saves. Preserve selections. Disable sharing until saving succeeds.

## Accessibility and acceptance

Support TalkBack reading order, descriptive button names, selection states, 200% fonts and landscape. Group the phase display into one semantic element. Announce changes of mode, loss, restoration and pause once. Avoid speaking every step over the cue sound. Respect system motion preferences and the app toggle. Reduced motion replaces sweeping arcs with discrete high-contrast segments.

Check each screen at 320 and 411 dp, light and dark. Test a complete session without looking at the display after Start, restore prompts through the live notification, and confirm an optional screen reader never hides Finish. If notification actions are unavailable explain how to reopen the active session.
