# TempoBreath

An offline Android prototype for practising breathing rhythms while walking or running. The phone estimates when your next step will land and schedules a sound or vibration cue. Ghost Cue leaves more cycles quiet as your pace settles. The summary describes step cadence and signal coverage. **The app cannot sense breathing.**

**Project status — Prototype v1.0.0 (`EngineConfig v1.2`) feature-complete across Phases 0–8.** All screens (`S01`–`S13`), engine contracts, Room persistence, DataStore preferences, Gym & Recovery timers, isolated 70-second stage demo (`S13`), redacted PNG share card (`S10`), and custom adaptive launcher icon are implemented and verified by automated JVM + on-device instrumentation suites (`T01`–`T16`). Physical front-pocket calibration and independent cue-onset timing remain open hardware validation items (see [Supported combinations and limitations](#supported-combinations-and-limitations) and [verification-phase8.md](verification-phase8.md)).

## Build and tool versions

The Android project lives under `android/` (no nested Git repository). Exact pinned versions are maintained in [libs.versions.toml](android/gradle/libs.versions.toml) and [gradle-wrapper.properties](android/gradle/wrapper/gradle-wrapper.properties):

| Tool / dependency | Pinned version |
|---|---|
| App version / EngineConfig | `1.0.0-prototype` (`versionCode 1`) / `EngineConfig v1.2` |
| Gradle wrapper | `8.13` (`bin`) |
| Android Gradle Plugin (AGP) | `8.10.1` |
| Kotlin & Compose compiler plugin | `2.1.21` |
| KSP (`room.generateKotlin = true`) | `2.1.21-2.0.1` |
| Android SDK | `minSdk 29`, `compileSdk 36`, `targetSdk 36` |
| JDK | JDK 17 (verified locally with JBR `17.0.11`; Gradle 8.13 requires JDK 17–21 — note that Android Studio's newer JDK 25 runtime is incompatible with Gradle 8.13) |
| Jetpack Compose BOM | `2025.05.01` |
| AndroidX Core KTX / Activity Compose | `1.16.0` / `1.10.1` |
| Lifecycle / Navigation Compose | `2.9.0` / `2.9.0` |
| Kotlinx Coroutines | `1.10.2` |
| Room (runtime, ktx, compiler, testing) | `2.7.1` (exported schema committed under `android/app/schemas/`) |
| Preferences DataStore | `1.1.7` |
| JUnit / AndroidX JUnit / Espresso | `4.13.2` / `1.2.1` / `3.6.1` |

### Verified build, test, and install commands (PowerShell)

Install Android Studio with **SDK Platform 36**, **Build Tools**, and **Platform Tools**. Point `JAVA_HOME` to a compatible **JDK 17** and `ANDROID_HOME` (or git-ignored `android/local.properties`) to the Android SDK. No pre-installed Gradle is needed; use the committed wrapper. From the repository root:

```powershell
Set-Location android
.\gradlew.bat --version
.\gradlew.bat projects
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

To run the full on-device instrumentation suite (with an unlocked USB-debugging Android phone connected) and keep TempoBreath installed afterward (note: `connectedDebugAndroidTest` uninstalls the APK upon completion, so run `installDebug` as a separate step):

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:installDebug
```

- **Debug APK:** `android/app/build/outputs/apk/debug/app-debug.apk` (includes debug-only Sensor Diagnostics route)
- **Release handoff APK (unsigned):** `android/app/build/outputs/apk/release/app-release-unsigned.apk` (`BuildFlags.IS_DEBUG_BUILD = false`; removes debug diagnostics and test-only manifest components)

## Stage demo and walkthrough instructions

### Isolated 70-second stage simulator (`S13`)
1. Open **TempoBreath** and tap **Continue** on Welcome (`S01`) if first launch.
2. On **Home** (`S02`), tap **Open** on the amber-bordered **Try the demo** card.
3. Confirm the persistent amber **`DEMO SIMULATOR ACTIVE · Synthetic steps · Not saved or shared`** banner is visible on Ready, Playing, Paused, and Finished states.
4. Tap **Play** to run the deterministic 70-second `3:2` script with Ghost Cue active:
   - `0–30 s`: `120 steps/min` (locks, plays cycles 1–4, enters Ghost Cue quiet cycles)
   - `30–50 s`: `150 steps/min` (pace shift resets Ghost Cue back to full cues, then settles)
   - `50–55 s`: `5 s` signal loss (`Steps unclear. Cues are off.`)
   - `55–70 s`: `120 steps/min` relock (acquires 6 fresh intervals, resumes full cues)
5. Tap **Exit demo** and open **History** (`S09`) to confirm zero sessions were saved and no motion permissions were requested.

### Live prototype walkthrough
1. **Run/Walk (`S03` → `S04` → `S07` → `S08`):** Tap **Start Run/Walk**, choose a ratio (`3:4`, `2:3`, `3:2`, `2:2`) and output (`Audio`, `Haptic`, `Both`), optionally tap **Preview cues** (`120 spm` sample pace), then start walking. Test **Pause** / **Resume**, **Full cues**, mid-session **Pattern** change (applies on next inhale), and **Finish**.
2. **Gym (`S05`) & Recovery (`S06`):** Open **Gym** (defaults to `Curl`, `3s/2s`, `8` intervals, `Unsure`, `Tempo only` with zero breath cues; switching to `Moderate` allows optional breathing cues with an irreversible **Tempo only** safety override) or **Recovery** (6 cycles of `4s` inhale / `6s` exhale = `01:00`, also reachable from finished Run/Walk or Gym summaries as a separate record).
3. **History & Redacted Sharing (`S09` → `S08` → `S10`):** Tap any finished session in **History**, then tap **Preview share card** to inspect the exact redacted PNG (mode, duration, and eligible counts/denominators only — no name, date/time, device details, or internal IDs).

## Supported combinations and limitations

| Item | Status | Evidence / Notes |
|---|---|---|
| Offline operation & privacy | **Verified (automated + manifest audit)** | Zero `INTERNET`, `CAMERA`, `RECORD_AUDIO`, `LOCATION`, or broad storage permissions. `allowBackup="false"`, legacy `backup_rules.xml`, and Android 12+ `data_extraction_rules.xml`. |
| Pure Kotlin engine (`T01`–`T04`, `T07`–`T11`, `T13`–`T14`) | **Verified (37/37 JVM tests)** | Deterministic virtual-clock verification for step detection, phase tracking, cancellation, Ghost Cue fading, Cadence Stability v1, and foreground timers. |
| Room persistence, Demo isolation, FileProvider & Accessibility (`T06`, `T11`, `T12`, `T15`, `T16`) | **Verified (9/9 on-device tests on Samsung Galaxy F05, Android 16)** | Tested against real SQLite/Room, `CardRenderer` PNG output, narrowly scoped `FileProvider`, `200%` font scale, reduced motion, muted audio warning, and route-loss pause. |
| Front-pocket step counting (Samsung Galaxy F05, Android 16) | **Partially tested / experimental** | `EngineConfig v1` passed normal front-pocket 100-step trials (`101`, `97`, `96` — ≤5% error) but missed slow (`106`) and fast (`93`) gates. Tuned to `v1.2` (3-interval bout confirmation, 0.38 threshold, 4.2 Hz passband); user reported hand hold currently tracks more reliably than front pocket. Fresh `v1.2` 100-step trials and 60 s stationary trials remain open. |
| Independent physical cue-onset timing (speaker, wired/Bluetooth headphones, haptic) | **UNTESTED** | No independent dual-device footfall-vs-cue timebase measurement has been recorded yet; precise sub-60 ms physical sync is **not** claimed. |
| Second handset, 20-minute screen-off endurance walk, disposable backup-restore trial | **UNTESTED** | Left explicitly unverified in [verification-phase8.md](verification-phase8.md). |

- **Honest sensing boundary:** TempoBreath estimates step cadence from the phone's accelerometer only. It cannot sense breathing, left/right foot, exercise load, or completed gym repetitions.

## Design documents and verification records

1. [Phased implementation guide](implementation.md) — Phases 0–8 checklists, Android integration checklist, `T01`–`T16` regression suite, and physical validation protocol.
2. [Architecture](architecture.md) — Engine contracts, step detection, cue scheduling, Ghost Cue, Cadence Stability v1, and storage rules.
3. [UI and UX](ui-ux.md) & [App flow](app-flow.md) — Screen specifications (`S01`–`S13`), session reducer, navigation contracts, and interruption rules.
4. [Clean verification template](verification.md) — Kept untouched as a blank template; candidate evidence is recorded in `verification-phase0.md` through [verification-phase8.md](verification-phase8.md).

## Build sequence status

| Phase | Deliverable | Status |
|---|---|---|
| [0](implementation.md#phase-0) | Reproducible Android project | Complete (verified on clean second checkout) |
| [1](implementation.md#phase-1) | Session controller and first screens | Complete |
| [2](implementation.md#phase-2) | Step detection and sensor diagnostics | Complete (code/tests PASS; `v1.2` front-pocket physical retest open) |
| [3](implementation.md#phase-3) | Live prompts and screen-off tracking | Complete (code/tests PASS; independent physical onset timing UNTESTED) |
| [4](implementation.md#phase-4) | Ghost Cue and cadence summaries | Complete |
| [5](implementation.md#phase-5) | History, settings and isolated simulator | Complete |
| [6](implementation.md#phase-6) | Gym and Recovery | Complete |
| [7](implementation.md#phase-7) | Sharing, accessibility and privacy | Complete (code/tests PASS; manual TalkBack & disposable backup restore UNTESTED) |
| [8](implementation.md#phase-8) | Tested prototype and handoff | Complete (candidate frozen; physical validation gaps reported honestly) |

## Scope decisions

- Prioritise one verified front-pocket phone and output route. Expand support only with measured device results.
- Keep live sensing and the stage simulator strictly isolated, with the amber simulator label visible at all times.
- Offline-only: no accounts, subscriptions, cloud sync, club dashboards, wearables, camera, microphone, or location.
- Keep participant data, signing keys, APKs, and raw sensor recordings outside the repository.

## Proposals

The [original SpiritX submission](FADE_TempoBreath_SpiritX_2.0_Proposal_FINAL.docx) is preserved for reference. Use the [revised proposal](TempoBreath_Proposal_Revised.docx) and [implementation.md](implementation.md) for prototype decisions.
