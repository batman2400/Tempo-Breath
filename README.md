# TempoBreath

An offline Android prototype for practising breathing rhythms while walking or running. The phone estimates when your next step will land and schedules a sound or vibration. Ghost Cue leaves more cycles quiet as your pace settles. The summary describes step cadence and signal coverage. The app cannot sense breathing.

**Project status — Phase 0 scaffold in progress.** The `android/` Gradle project (`:app` and `:engine`) is scaffolded and `:engine:test` passes. Android SDK build/lint, APK install, second-checkout verification, and measured device results are still pending. The first milestone is a real walk with a front-pocket phone, a pace change and a reliable stop.

## Build and tool versions

The Android project lives under `android/` (no nested Git repository). Exact pinned versions are maintained in [libs.versions.toml](android/gradle/libs.versions.toml) and [gradle-wrapper.properties](android/gradle/wrapper/gradle-wrapper.properties):

| Tool / dependency | Pinned version |
|---|---|
| Gradle wrapper | `8.13` (`bin`) |
| Android Gradle Plugin (AGP) | `8.10.1` |
| Kotlin & Compose compiler plugin | `2.1.21` |
| KSP | `2.1.21-2.0.1` |
| Android SDK | `minSdk 29`, `compileSdk 36`, `targetSdk 36` |
| JDK | JDK 17+ (verified locally with JBR `17.0.11`; Android Studio bundled JDK supported) |
| Jetpack Compose BOM | `2025.05.01` |
| AndroidX Core KTX / Activity Compose | `1.16.0` / `1.10.1` |
| Lifecycle / Navigation Compose | `2.9.0` / `2.9.0` |
| Kotlinx Coroutines | `1.10.2` |
| Room (runtime, ktx, compiler, testing) | `2.7.1` |
| Preferences DataStore | `1.1.7` |
| JUnit / AndroidX JUnit / Espresso | `4.13.2` / `1.2.1` / `3.6.1` |

### Local build commands (PowerShell)

Install Android Studio with **SDK Platform 36**, **Build Tools**, and **Platform Tools**, ensure `JAVA_HOME` points to a compatible JDK 17+ (such as Android Studio's bundled JDK), and ensure `ANDROID_HOME` (or git-ignored `android/local.properties`) points to the Android SDK. From the repository root:

```powershell
Set-Location android
.\gradlew.bat --version
.\gradlew.bat projects
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:installDebug
```

The debug APK is written to `android/app/build/outputs/apk/debug/app-debug.apk` (git-ignored).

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
