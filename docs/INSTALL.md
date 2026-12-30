# Install LiftLog on your phone

The repository contains source code and GitHub Actions builds an installable debug APK. Open the [Android APK workflow](https://github.com/laki2603/LiftLog/actions/workflows/android-ci.yml) to download the latest successful artifact.

## Fast route: GitHub Actions

1. Open [LiftLog on GitHub](https://github.com/laki2603/LiftLog), where the source and build configuration are maintained.
2. To work on the code locally, clone it:

```sh
git clone https://github.com/laki2603/LiftLog.git
cd LiftLog
```

3. Do not include private exports, keys or .env when committing changes. Confirm the .github/workflows directory is tracked.

4. Open your repo in GitHub. Go to **Actions → Android APK**. A push to main should start it. If needed click **Run workflow**.
5. Expand the run and check the build logs. After the build step passes, download **LiftLog-debug-APK** in Artifacts.
6. Extract the downloaded artifact ZIP, which contains `LiftLog.apk`. Transfer that APK to your Android phone and open it with Files. Choose Install, authorizing the installation source if the OS asks. Only install binaries built from your own reviewed source. Re-disable unknown-source permission afterwards.
7. Open LiftLog. Start a workout accidentally and tap Back; choose Discard or Keep draft. Resume a draft with completed sets, and test voice, the system voice fallback and timer. No backend or AI subscription is required. In a Push day session, say or type dumbbell press 20 kg, confirm the new Dumbbell Press exercise, then dumbbell press 25 kg and verify set 2 is targeted; Bench Press and set 1 must be unchanged. Try add a workout called dumbbell press, an unknown name (must be blocked), and an explicit numbered draft edit. For speech error 13, try the system voice fallback and optionally remember it in Settings → Voice input.
8. If install or build fails, send the exact failed step / Gradle error / Android error and phone model. Do not uninstall the app without exporting a workout backup.

## Use a stable signed APK for daily use

Debug signing keys in fresh hosted runners are not stable. A new debug APK might not update an old one. Do not uninstall the old app before verifying a backup. For personal long-term use, generate and keep a private release key before logging meaningful data.

On a machine with Java keytool:

```sh
keytool -genkeypair -v -keystore liftlog-private.jks -alias liftlog -keyalg RSA -keysize 3072 -validity 10000
```

Choose a strong password and back up the keystore and passwords offline. Do not commit the keystore. Add these **GitHub repository Actions secrets** at https://github.com/laki2603/LiftLog/settings/secrets/actions (never paste any secret into a chat, issue or commit):

- LIFTLOG_KEYSTORE_B64 — base64 of the complete keystore bytes (Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path "liftlog-private.jks")))`).
- LIFTLOG_KEYSTORE_PASSWORD
- LIFTLOG_KEY_ALIAS — liftlog
- LIFTLOG_KEY_PASSWORD — key password (could be the store password depending on keystore type)
- LIFTLOG_CERT_SHA256 — certificate SHA-256 fingerprint from `keytool -list -v -keystore liftlog-private.jks -alias liftlog` (colon-separated or plain hex accepted). Keep this fingerprint fixed.

Run **Actions → Signed personal release → Run workflow**. The workflow signs and verifies `LiftLog.apk` and returns the artifact **LiftLog-signed-personal-APK**. It will also run on pushes to main after all five secrets are configured. It rejects a certificate mismatch and never uploads a debug APK as a signed release. Without signing secrets the push-triggered release job skips signing. Inspect your workflow before putting signing credentials in GitHub secrets; keep workflow write permissions restricted. Alternatively sign the APK locally in Android Studio and keep keys off GitHub completely.

If a debug-signed APK is already installed, export and verify a backup before uninstalling. Older APKs export workouts only; save reports as PDFs and separately preserve measurements/routines if needed. Install the permanently signed APK, then restore in onboarding or Settings. Version 2.1+ exports a full backup. The prior temporary debug key cannot be recovered from the APK itself. Future signed builds must retain the same application ID, same signing key, and increment versionCode. Update Room migrations when schemas change. No app store is required for personal installation; device verification/install restrictions may vary by location, OS and device management.

## Backup and recovery

1. In 2.1+, first launch checks for an accessible valid backup only if the database is empty. Existing Room data survives normal same-certificate updates; no restore is required.
2. If a valid file is detected, the empty installation restores it and reports counts. If not, choose Browse for backup file or Find backup in folder in the first-open prompt. Choose Continue & enable backup or Continue without backup. Android 10+ default is Internal storage / Download / LiftLog; Android 8–9 choose a folder.
3. Settings → Backup & restore provides a toggle, Back up now, Save backup as, Choose backup folder, Find existing backups, Browse backup folder, and Browse & restore backup file. The last verified filename/location and date are shown.
4. Files created in shared storage remain after uninstall, but access permission may not; browse the old file using Android Files. Full JSON includes workouts, sets, reports, measurements, routines, custom exercises and safe workout preferences. Credentials, tokens, sync metadata, signing keys and active timer state are excluded. Store readable JSON privately. Automatic copies are verified and the latest three automatic files made by this installation are retained, without deleting manual backup files.
5. For a new phone, copy the backup to a trusted location first. Manual imports merge new IDs and leave existing records/tombstones intact; settings are restored only into an empty installation. Check counts before deleting the old copy.

## Local build instead

Download Android Studio https://developer.android.com/studio and Gradle 8.11.1 https://gradle.org/releases/. Use JDK 21 and Android SDK 35. Set `sdk.dir` in a local.properties file (or ANDROID_HOME). Run:

```sh
gradle wrapper --gradle-version 8.11.1
gradle :android-app:assembleDebug
```

Generated wrapper files can be committed after you create them. The repository does not contain a wrapper JAR. Open the project in Android Studio after the wrapper is present. APK path: android-app/build/outputs/apk/debug/android-app-debug.apk.

For release signing in Android Studio, choose **Build → Generate Signed Bundle / APK → APK** and your private key. Back up the key and use it for every update.

## What is verified

- Locally compiled and ran 119 Java domain checks (including voice example, individual sets, analytics, timer and validation).
- Config XML/YAML parsed, and Java source syntax checked.
- The previous release passed Android and backend CI. Check the latest Android and backend build for 2.1.1; live plan authentication and inference are not yet verified.
- Android lint flagged an API-27 theme attribute in the first successful APK build; this attribute was removed from the base theme in the next revision. Check the latest workflow status.
- Emulator and handset acceptance have not been run; use the device acceptance checklist before daily use.

Official references:
- https://developer.android.com/build/building-cmdline
- https://developer.android.com/studio/publish/app-signing
- https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts
