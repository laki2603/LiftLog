# Verification and acceptance

## Local execution result
- PASS: 44 dependency-free Java domain assertions via scripts/test-core.sh, on Java 21 compiler module using Java 17 source/target.
- PASS: 34 Java sources parsed for syntax (backend symbols not resolved), 6 XML and 6 YAML config files parsed before documentation files were added.
- GitHub CI: Android Gradle compilation, Java unit tests, Room annotation processing, APK creation and instrumentation-test APK compilation succeeded in [build #3](https://github.com/laki2603/LiftLog/actions/runs/52548955691). Lint identified an API-27 theme attribute; the next revision removes it. Inspect the latest CI run for verification.
- Maven CI: dependency resolution, build, Spring startup and PostgreSQL integration tests succeeded.
- Not executed: emulator/physical-device instrumentation, handset installation, external AI calls and signed-update acceptance. CI includes a manual emulator instrumentation workflow.

## Device acceptance checklist
- [ ] Install generated APK on Android 8+; startup free/no credential request.
- [ ] Start Chest day; exercise Bench Press; planned 3×15. Verify auto timestamps and separate inputs.
- [ ] Save 20×15 as set 1 complete. Check volume 300 kg-reps and timer auto-starts. Set2 25×12 completed => 600 kg-reps; set3 empty remains incomplete.
- [ ] Open different tabs, force normal app close/reopen. Verify persisted data and current timer deadline/remaining. Force-stop/reboot may suppress alerts.
- [ ] Edit date/time & notes; confirm history and reports date range.
- [ ] Voice/typed example "chest day bench press 15 reps 3 set 1set 20kg"; check preview and no auto completion. Confirm first set, then speak "second set 25kg 12 reps completed." Test noise, denied permission, unknown commands.
- [ ] Pause, resume, reset, add 30s, custom rest, lock phone and test notification (Doze timing may be late).
- [ ] Repeat previous; ensure old weights are plans, not completed. Save and load routine; test custom exercise.
- [ ] Finish, history search, update, delete with confirmation.
- [ ] Progress range filter; only completed sets counted. Estimate not shown when eligible data missing; verify kg/lb conversion.
- [ ] Export JSON/CSV, import JSON twice (duplicates skipped), export PNG and PDF. Check no secrets in backups.
- [ ] Generate offline report; copy prompt and open ChatGPT, paste/return/save. Test without internet for local features.
- [ ] Optional HTTPS backend: sign in, sync; stale version conflict preserves local records. Disconnect and continue logging. Test expired JWT and backend off.
- [ ] Verify personal signed update over installed same-signature APK; migration retains DB. Increment versionCode for future releases.
- [ ] Accessibility and small screens, font scaling, keyboard, dark/light theme, long session and 100-set limits.

## Implemented vs deferred
Implemented source: manual, assisted, voice-preview logging, timestamps, per-set data, clock/rest timer, history, exercises/routines, offline report, chart/PNG/PDF export, CSV/JSON, measurements, optional backend JWT/sync, configurable Spring AI Gemini adapter, CI.

Deferred/not validated: automatic Plus inference (official eligibility), actual Android device installation, automatic physical rep recognition, photo/media assets, full calendar view and scheduling reminders, rich plateau algorithms, AI coaching, wearable sync, actual payment integration, multiple account migration and sync resolution UI, broad commercial security review. No claims of instant production readiness.


### Version 2 personal ChatGPT plan (manual, opt-in)

On an Android device, record two workouts with comparable repetitions and inspect the chosen range, then select ChatGPT plan. Verify system browser consent, cancellation, timeout, correct signed-in email, eligible model list, confirmation before any data leaves the device, completed report stored locally, switching account, revocation/sign-out and offline fallback. Do not enter passwords in LiftLog. Check Manage usage before inference; provider plan eligibility and quota apply. Native sign-in and live inference remain unverified until device acceptance; CI only exercises local identity verification, never calls an AI provider. Gemini browser mode uses copy/paste and the user's own signed-in account.


### Version 2.0.1 mobile acceptance

- Start a preset, tap the in-app back arrow and device Back; verify Continue, Keep draft and Discard choices. Discard the empty draft and confirm it no longer appears in History. Start another session.
- Complete one set, leave and keep the draft, resume from the Workout home or History, and confirm the set and weight are unchanged. Discard must be unavailable from Back for a completed set. No duplicate unfinished session.
- Tap microphone repeatedly, cancel and immediately restart; no stale preview or overlapping listener. If busy, the recognizer is released and retried once after a delay. If it still fails, use the system speech activity or typed command. Verify speech preview before saving, permission denial, cancellation, and leaving the app while listening. Test with the actual phone's installed speech service; unavailable or incompatible system recognizers may still fail.


### Version 2.1 backup/update acceptance

- First launch with existing Room data: no import, existing data preserved. Fresh empty launch without accessible files: no-backup prompt, browse file/folder, continue or enable auto backup.
- Export full backup after creating workouts, completed sets, reports, measurements, templates, custom exercises and preferences. Confirm displayed name, location, and date in Settings. Inspect JSON for absence of credentials, tokens, signing keys, and sync metadata.
- Change a workout; verify auto backup writes a new version and keeps only the three most recent auto copies produced by this installation. Manual copies remain. Revoke folder access and verify failure is visible while last good backup remains.
- On a disposable test installation, uninstall and reinstall; if backup is accessible it should restore automatically into empty database, otherwise browse manually using Android Files. Verify counts and safe preferences. Restore legacy V1 JSON, duplicate import, corrupted checksum, invalid records and a failed transaction without partial data loss.
- For stable update testing generate a private test signing key, install an older signed build, add data, build again with higher versionCode and the identical certificate, and update without uninstalling. Verify Room data and preferences. Test wrong certificate fails signing gate. Real handset/storage provider tests and actual permanent-key setup are not performed by usual CI.
