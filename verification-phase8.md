# TempoBreath Phase 8 Verification Record (Handoff Candidate)

> Clean blank template preserved untouched in [verification.md](verification.md).

## 1. Candidate Build Metadata

- **Candidate version:** `1.0.0-prototype` (`versionCode = 1`)
- **Engine config version:** `EngineConfig v1.2`
- **Base Git commit prior to Phase 7–8 final commit:** `022f2fb` (`phases 5,6`) — commit candidate cleanly after review to lock the final release hash
- **Host toolchain:** Windows 11 (`amd64`), Gradle wrapper `8.13`, AGP `8.10.1`, Kotlin `2.1.21`, KSP `2.1.21-2.0.1`, JDK `17.0.11` (JBR), Android SDK `compileSdk/targetSdk 36` (`minSdk 29`)
- **Primary physical handset:** Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36)
- **Second handset:** **UNTESTED**

## 2. Reproducible Build & Release Hygiene

| Check | Command | Outcome | Evidence |
|---|---|---|---|
| Clean second-checkout build (no `local.properties`, no `.gradle/`, no `build/`) | `.\gradlew.bat --no-daemon projects` & `.\gradlew.bat --no-daemon :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease` | **PASS** | `104/104` tasks executed cleanly (`SECOND_CHECKOUT_EXIT=0`). Both `app-debug.apk` and `app-release-unsigned.apk` generated. |
| Fresh workspace engine tests | `.\gradlew.bat :engine:test --rerun-tasks` | **PASS** | `37/37` executed (`0` failures, `0` errors, `0` skipped). |
| Fresh workspace app JVM unit tests | `.\gradlew.bat :app:testDebugUnitTest --rerun-tasks` | **PASS** | `9/9` executed (`0` failures, `0` errors, `0` skipped). |
| Debug & Release Lint | `.\gradlew.bat :app:lintDebug :app:lintVitalRelease` | **PASS** | `0` lint errors. |
| Release build debug-strip & manifest audit | `app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml` | **PASS** | `BuildFlags.IS_DEBUG_BUILD = false` (no Sensor Diagnostics UI/route); `android:debuggable` absent; `PreviewActivity`/`ComponentActivity` test stubs absent; ZERO `INTERNET`, `CAMERA`, `RECORD_AUDIO`, `LOCATION`, or broad storage permissions; `allowBackup="false"`, `backup_rules.xml`, `data_extraction_rules.xml`, `FileProvider` `exported="false"`, `RunService` `exported="false"`. |
| On-device instrumentation suite | `.\gradlew.bat :app:connectedDebugAndroidTest` on `SM-E055F - 16` | **PASS** | `9/9` executed (`0` failed, `0` skipped). |
| Repo hygiene (`.gitignore`) | `git status --short --branch` | **PASS** | `local.properties`, `build/`, APKs, signing keys, and raw recordings remain untracked and ignored. |

## 3. Regression Suite Status (`T01`–`T16`)

Automated/virtual evidence is strictly separated from physical handset evidence.

| ID | Automated / Virtual Evidence | Physical Device Evidence (`SM-E055F`, Android 16) |
|---|---|---|
| **T01** | **PASS** (`Phase3SchedulerTest`: 150 spm, 3:2, Ghost off → indices 0,3,5,8,10 at 0, 1200, 2000, 3200, 4000 ms) | **UNTESTED** (independent timebase onset measurement not yet captured) |
| **T02** | **PASS** (`Phase3SchedulerTest`: all 4 presets at 150 spm → 42.9 / 60 / 60 / 75 prompts/min) | **UNTESTED** |
| **T03** | **PASS** (`Phase3SchedulerTest`: mid-cycle 3:2 → 2:3 applies once on next inhale, no duplicate) | **UNTESTED** |
| **T04** | **PASS** (`StepDetectorTest` + `Phase3SchedulerTest`: watchdog silences output, old generation dropped, 6 fresh intervals required) | **PARTIAL** (stationary lock rejection & wrist-turn filtering added in `v1.2`; fresh 60 s stationary physical trial **UNTESTED** on `v1.2`) |
| **T05** | **PASS** (`SessionReducerTest` + `SessionViewModelTest`: distinct permission, notification, and missing-sensor paths; no synthetic fallback) | **UNTESTED** (manual OS permission denial walkthrough on device) |
| **T06** | **PASS** (`SessionControllerTest` + `RoomPersistenceAndDemoIsolationTest` on `SM-E055F`: single owner, double-Finish idempotent, 1 record, zero stale cues) | **UNTESTED** (physical headset unplug + screen-lock walk combination) |
| **T07** | **PASS** (`Phase3SchedulerTest` + `Phase4GhostAndWindowsTest`: half-step 167 ms & full-step slip caught by ordinal matcher; stability unchanged) | **UNTESTED** |
| **T08** | **PASS** (`Phase4GhostAndWindowsTest`: cycles 1–4 play, 5 & 7 play, 6 & 8 skip, 9 & 13 play, drift & Full cues restore at next inhale) | **UNTESTED** |
| **T09** | **PASS** (`Phase4GhostAndWindowsTest`: target 100 vs 95 / 105 / 105.01 exact unrounded boundary, no future leak) | N/A (pure scoring math) |
| **T10** | **PASS** (`Phase4GhostAndWindowsTest`: C/M/S = 5/3/2, 30/10/9, 0/0/0, 5/3/0 display rules) | N/A (pure formatting rules) |
| **T11** | **PASS** (`Phase4GhostAndWindowsTest` + `RoomPersistenceAndDemoIsolationTest` on `SM-E055F`: 19 s + 21 s = 3 windows across 2 segments; orphaned process-kill marked `INTERRUPTED` with null score) | **PASS (Room on `SM-E055F`)** / manual process-kill check **UNTESTED** |
| **T12** | **PASS** (`RoomPersistenceAndDemoIsolationTest` on `SM-E055F`: 2 full demos leave Room & share cache untouched; write failure + double retry idempotent; delete cascades windows + cached share PNG) | **PASS (real SQLite + cacheDir on `SM-E055F`)** |
| **T13** | **PASS** (`Phase6TimersTest`: Moderate curl switch to Tempo only cancels queued breath prompt, keeps neutral tempo; Heavy/Unsure cannot enable breath) | **UNTESTED** (manual physical Gym audio/haptic observation) |
| **T14** | **PASS** (`Phase6TimersTest`: Recovery 0/4/10/60 s boundaries, paused seconds excluded, no extra inhale at 60 s, 1 ms boundary, sensorless) | **UNTESTED** (manual physical 60 s Recovery observation) |
| **T15** | **PASS** (`ShareCardPayloadTest` + `ShareCardInstrumentationTest` + `Phase7SharingAndAccessibilityTest` on `SM-E055F`: strict allowlist, `1080×1350` PNG, narrow `FileProvider`, expiration, failure recovery, Demo/Interrupted blocked) | **PARTIAL** (automated FileProvider/PNG on `SM-E055F` **PASS**; external receiving app & disposable backup-restore trial **UNTESTED**) |
| **T16** | **PASS** (`Phase7SharingAndAccessibilityTest` on `SM-E055F`: `200%` font scale + reduced motion keep `↑ Inhale`, `Pause`, `Finish` visible; muted audio warning; route-loss pause reason) | **PARTIAL** (automated Compose a11y on `SM-E055F` **PASS**; manual TalkBack, landscape & 320 dp interactive check **UNTESTED**) |

## 4. Physical Validation Log (`SM-E055F`, Android 16)

| Trial | Config | Conditions | Observed Result | Gate Status |
|---|---|---|---|---|
| 3 × 100-step walk (normal pace) | `v1` | Front pocket, Samsung Galaxy F05 | `101`, `97`, `96` steps (error +1%, -3%, -4%) | **PASS** (≤5%) |
| 100-step walk (slow pace) | `v1` | Front pocket, Samsung Galaxy F05 | `106` steps (+6%) | **FAIL** (tuned in `v1.1`–`v1.2`) |
| 100-step walk (fast pace) | `v1` | Front pocket, Samsung Galaxy F05 | `93` steps (-7%) | **FAIL** (tuned in `v1.1`–`v1.2`) |
| Stationary hand wave / wrist turn | `v1` / `v1.1` | Hand held, Samsung Galaxy F05 | False step triggers observed | **FAIL** (mitigated via 3-interval bout confirmation in `v1.2`; formal 60 s retest **UNTESTED**) |
| Live walk cue responsiveness | `v1.2` | Front pocket vs hand held, Samsung Galaxy F05 | User reported hand hold feels noticeably more responsive than front pocket | **OPEN** (front-pocket tuning & formal `v1.2` counts still needed) |
| Independent cue onset accuracy (median ≤60 ms, p95 ≤120 ms over ≥50 cues) | `v1.2` | Speaker / Headphones / Haptic | Not yet measured with dual-device timebase | **UNTESTED** |
| 20-minute screen-locked walk, airplane mode, incoming call interruption, battery delta | `v1.2` | Front pocket, screen locked | Not yet executed | **UNTESTED** |
| Disposable emulator / test-profile backup restore | `v1.2` | Cloud backup / device transfer | Manifest & `dumpsys package` confirm `allowBackup=false`; restore round-trip not yet executed | **UNTESTED** |

## 5. Known Limitations & Open Risks

1. **Front-pocket step detection (`v1.2`) vs hand hold:** Formal 3 × 100-step (normal/slow/fast) and 60-second stationary trials have not yet been re-recorded on `v1.2`, and user feedback noted front-pocket responsiveness still lags hand-held walking on the Galaxy F05.
2. **Unverified physical cue-onset latency:** Because no independent footfall-vs-cue recording has been analysed yet, TempoBreath must **not** claim verified sub-60 ms physical synchronisation on any route until measured.
3. **Single physical handset tested so far:** Only Samsung Galaxy F05 (`SM-E055F`, Android 16) has been exercised; no API 29 emulator or second handset trial has been logged yet.
4. **Release signing:** `:app:assembleRelease` produces an unsigned handoff APK (`app-release-unsigned.apk`). Never commit release keystores or passwords into the repository.
