# TempoBreath

An offline Android prototype for practising breathing rhythms while walking or running. The phone estimates when your next step will land and schedules a sound or vibration. Ghost Cue leaves more cycles quiet as your pace settles. The summary describes step cadence and signal coverage. The app cannot sense breathing.

**Project status — design and build guide.** The Android project, APK and measured device results are still outstanding. The first milestone is a real walk with a front-pocket phone, a pace change and a reliable stop.

## Start here

1. Open the [phased implementation guide](implementation.md). Begin with Phase 0 and keep the acceptance checklist beside the code.
2. Agree on the [engine contracts](architecture.md) before splitting the work. The first live trial is in Phase 3. Test it before investing in secondary screens.
3. Use the [screen designs](ui-ux.md) with the [navigation and interruption rules](app-flow.md). The same IDs, S01 through S13, appear in both.
4. Copy the [verification record](verification.md) for each candidate build. Keep untested combinations marked as such.

## Build sequence

| Phase | Deliverable | How the team knows it works |
|---|---|---|
| [0](implementation.md#phase-0) | Reproducible Android project | A second checkout builds and installs. |
| [1](implementation.md#phase-1) | Session controller and first screens | One fake walk can start, pause, resume and finish exactly once. |
| [2](implementation.md#phase-2) | Step detection and sensor diagnostics | Recorded and real steps can be compared against independent counts. |
| [3](implementation.md#phase-3) | Live prompts and screen-off tracking | A real phone follows a pace change and stops without a backlog. |
| [4](implementation.md#phase-4) | Ghost Cue and cadence summaries | Controlled traces give the expected cycle selection, coverage and stability. |
| [5](implementation.md#phase-5) | History, settings and isolated simulator | Saved sessions survive restart. A demo leaves no persistent trace. |
| [6](implementation.md#phase-6) | Gym and Recovery | Timers stop correctly and restricted sets have no breathing prompts. |
| [7](implementation.md#phase-7) | Sharing, accessibility and privacy | The user can complete the flow and control what is shared. |
| [8](implementation.md#phase-8) | Tested prototype and handoff | Another teammate can reproduce the build and the live demo. |

## Scope decisions

- Prioritise one verified front-pocket phone and output route. Expand support only with device results.
- Keep live sensing and the stage simulator separate. Show the simulator label at all times.
- The offline build needs no account, subscription, club dashboard, wearable, camera or microphone.
- Keep participant data, signing keys and raw recordings outside the repository. Publish only anonymised pilot results.

## Proposals

The [original SpiritX submission](FADE_TempoBreath_SpiritX_2.0_Proposal_FINAL.docx) is preserved for reference. Use the [revised proposal](TempoBreath_Proposal_Revised.docx) and the current implementation guide for prototype decisions. Both Word documents contain the team's contact information.
