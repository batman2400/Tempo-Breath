# TempoBreath Phase 7 Verification Record

- **Candidate:** Phase 7 (Sharing `S10`, Privacy, and Accessibility)
- **Device tested:** Samsung Galaxy F05 (`SM-E055F`, Android 16 / API 36)
- **Config version:** `EngineConfig v1.2`

## Automated & On-Device Checks

| Check | Command / Suite | Status | Notes |
|---|---|---|---|
| Engine JVM tests | `.\gradlew.bat :engine:test` | PASS | All 37 engine unit tests pass (`UP-TO-DATE`). |
| App JVM unit tests | `.\gradlew.bat :app:testDebugUnitTest` | PASS | All 9 tests pass, including 5 new `ShareCardPayloadTest` allowlist & redaction cases (`T15`). |
| Android Lint | `.\gradlew.bat :app:lintDebug` | PASS | 0 errors. |
| Merged Manifest Audit | `app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml` | PASS | Zero `INTERNET`, `CAMERA`, `RECORD_AUDIO`, `LOCATION`, or broad storage permissions. `allowBackup="false"`, `backup_rules`, `data_extraction_rules`, optional accelerometer (`required="false"`), non-exported `RunService` (`health`), non-exported `FileProvider` with `grantUriPermissions="true"` scoped strictly to `share_cards/`. |
| Installed Package Backup Flag | `adb shell dumpsys package lk.fade.tempobreath` | PASS | `flags=[ DEBUGGABLE HAS_CODE ALLOW_CLEAR_USER_DATA ]` — `ALLOW_BACKUP` is absent. |
| `T12` (Room + Cached Share Card) | `RoomPersistenceAndDemoIsolationTest` on `SM-E055F - 16` | PASS | Real PNG rendered to `cacheDir/share_cards/`, 2 full 70 s demos leave DB & share cache unchanged, individual delete removes Room row + child windows + cached PNG, bulk clear removes all. |
| `T15` (Share Card & FileProvider) | `ShareCardInstrumentationTest` on `SM-E055F - 16` | PASS | `1080x1350` PNG readable via `ContentResolver`, raw `sessionId` absent from URI, `FileProvider` rejects files outside `share_cards/`, `FLAG_GRANT_READ_URI_PERMISSION` set, render failure hook safe, expired previews pruned, `DEMO` and `INTERRUPTED` blocked. |
| `T15`/`T16` Compose UI Tests | `.\gradlew.bat :app:connectedDebugAndroidTest` (`Phase7SharingAndAccessibilityTest` + full 9-test suite on `SM-E055F - 16`) | PASS | **9/9 PASS** (`0` failed, `0` skipped): verified `200%` font scale with `reducedMotion=true` keeping `↑ Inhale`, `Pause`, and `Finish` visible; muted audio warning; route-loss `PausedScreen`; and `Interrupted` summary hiding `Preview share card`. Reinstalled `app-debug.apk` afterward. |
| Backup Restore Round-Trip | Disposable emulator / test profile restore test | UNTESTED-NEEDS-DEVICE | `allowBackup="false"`, legacy `backup_rules.xml`, and `data_extraction_rules.xml` are verified in merged manifest and `dumpsys package`; full cloud/device-transfer restore trial requires a disposable emulator or test profile. |
| Manual TalkBack / Landscape / 320 dp / Receiving App Test | Physical handset manual walkthrough (`S01`–`S13`) | UNTESTED-NEEDS-DEVICE | To be verified interactively by the user on the installed Galaxy F05 build. |
