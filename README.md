# LiftLog — offline-first workout tracker

LiftLog is an Android personal workout tracker with a shared Java domain, Kotlin/Jetpack Compose UI and optional Java 25/Spring Boot cloud backend. The source builds a debug APK and a runnable backend JAR using GitHub Actions. Version 2.1.1 fixes voice targeting, protects saved sets, supports named and custom exercise additions, and improves speech-language recovery. Version 2.1.0 adds portable backups and permanent personal release signing. Real-phone acceptance remains to be completed.

## Quick start

1. Clone the project from [GitHub](https://github.com/laki2603/LiftLog) or download its source as a ZIP.
2. Run **Actions → Android APK**. The workflow installs the SDK and Gradle, runs Java tests, compiles and uploads the debug APK, compiles the instrumentation-test APK, then runs lint.
3. Download **LiftLog-debug-APK** from the successful build's Artifacts. Extract its ZIP, transfer `LiftLog.apk` to an Android 8+ phone, and install from Files. Android may request permission for that specific installation source.
4. Start using the app offline. You do not need a server, AI key, Google Play developer account or extra subscription.
5. For daily use, configure the permanent personal signing key once and download only the **LiftLog-signed-personal-APK** artifact (contains LiftLog.apk). Debug builds are for testing, not seamless updates. See [installation and release guide](docs/INSTALL.md).

**Build status:** 119 local Java domain assertions passed for 2.1.1. [Android CI](https://github.com/laki2603/LiftLog/actions/workflows/android-ci.yml) builds and tests the APK and [backend CI](https://github.com/laki2603/LiftLog/actions/workflows/backend-ci.yml) tests the server. Check the latest run before installing. Real-device acceptance and live AI sign-in/inference have not been verified.

## Features in the source

| Area | Implementation |
|---|---|
| Logging | Per-session exercises, independent weight/reps per set, planned vs completed, auto date/time, edit history, set types, RIR, notes, safe Back / leave-draft / discard-empty flow |
| Assisted input | Preset routines, custom exercises, previous set defaults, repeat workout, save routine |
| Voice | Android speech recognition, conservative English parser, named/custom exercise additions, resolved workout/exercise/set preview, protected sets, editable transcript, bounded busy/language retries, explicit system-voice fallback with remembered preference |
| Timers | Workout elapsed clock; customizable rest timer, pause/resume/reset/extend, restore state, auto rest, notification alarm |
| History | Search sessions by workout or exercise, edit, repeat, delete |
| Progress | Per-exercise top load, estimated 1RM (limited cases), muscle sets, volume, duration, session trends, equal-length period comparisons, calendar-week volume, non-warm-up muscle distribution, recorded RIR, matched-rep trends and cautious flat-load observations, body weight/waist |
| AI | Local Java reports, opt-in ChatGPT plan account connection, summary prompt export to ChatGPT/Gemini, paste/save external response, optional Spring AI Gemini adapter |
| Exports | Full versioned JSON backup/restore, auto backups and first-open detection, manual file/folder browsing, CSV, report PDF, volume graph PNG |
| Optional backend | Authenticated personal sync over HTTPS, optimistic aggregate version, retry operation IDs, conflict protects local records, Spring Security JWT, Flyway/PostgreSQL, configurable report provider |
| Quality setup | Java smoke checks and JUnit, Room instrumentation test, backend PostgreSQL test, CI APK/server workflows, stable signing workflow |

## Use in the gym

1. Start a workout, set a name or use a preset.
2. Add an exercise and target sets/reps. Previous weights can be reused, but sets are **not** marked performed automatically.
3. Enter weight and actual repetitions for each set. Use 0 kg for an exercise with no external load. Tap check to complete the set (or Save for a draft). The timer starts after a new completed set if auto-rest is enabled.
4. Tap the top microphone (or Command) to input a supported natural-language command. Verify interpreted data before Apply.
5. Finish session to save its end time. Tap the back arrow, phone Back or Leave session to keep a draft or discard a session with zero completed sets. Resume from Workout or History. Starting a second draft is blocked. Drafts survive reopening. Edit date/time or notes as needed.
6. See Progress, export a chart, produce an offline report or open the AI of your choice.

Example: `chest day bench press 15 reps 3 set 1set 20kg` creates a three-set plan, target 15 reps, first weight 20 kg, no completed sets unless you explicitly mark complete. Then `first set complete 20 kg 15 reps`, `second set 25 kg 12 reps completed`, `start two-minute break`, `add 30 seconds`, `finish workout`.

**Voice safety and recovery (2.1.1):**
- `add a workout called dumbbell press` (including common “had” transcription) or `add exercise dumbbell press` adds a separate exercise to the active workout. `start workout called chest day` starts a new session only when no unfinished session exists.
- `dumbbell press 20 kg` creates the named exercise if absent; another `dumbbell press 25 kg` selects its next empty set. It never falls back to the currently selected Bench Press. An unknown exercise name requires an explicit add command or editing the transcript. Known aliases include “dumble press”, “db press” and distinct incline/shoulder presses.
- An implicit set command skips completed and populated draft sets. If no empty set remains, say `add set` or specify a numbered **draft** set to edit. Completed sets can only be corrected manually. Preview displays the actual workout, exercise, set, and existing draft values before Apply; stale previews are rejected.
- On-device recognition tries Indian English first; errors 12/13 (language unsupported/unavailable) trigger one delayed US English retry. Error 8 gets one busy retry. If unavailable, tap **Try system voice**; the explicit consent dialog offers to remember this preference so subsequent taps use system voice directly. Change it in **Settings → Voice input → Use system voice**. System voice may transmit audio over the internet; typed commands remain available offline. Speech accuracy and fallback on a physical phone still need testing.

## AI without additional billing

- **Default:** unlimited local deterministic analytics. The app counts completed sets and does not estimate unrecorded data.
- **ChatGPT browser:** tap *Copy summary & open ChatGPT*, paste the generated prompt in your existing account, and paste the response back. This manual flow does not use the separately billed API. Consumer chat limits apply.
- **Gemini:** use your Google account in the official consumer chat via the manual handoff; consumer email sign-in cannot authorize embedded developer API inference. An optional developer API adapter in the backend is available. Keep an eligible free-only API project without paid billing. Free quotas and eligibility may change.
- **ChatGPT plan (experimental):** select ChatGPT plan and Continue with ChatGPT. For an eligible personal locally run project, the official OAuth authorization-code/PKCE flow opens the system browser, verifies signed identity and stores tokens encrypted via Android Keystore. Load eligible models and confirm each report. Usage is counted against your existing ChatGPT plan or available credits; review Manage usage. No API-key fallback or credit purchasing. Actual account eligibility, native Android loopback/browser sign-in and inference still need hands-on verification. If the connection fails, use browser mode. Do not collect passwords, cookies or consumer session tokens. Commercial or hosted deployment requires separate review of provider approval/terms.
- The application never activates a paid fallback. External server inference is off by default and requires explicit server configuration, a per-call user action and a bounded daily request counter. A configured API key from a billing-enabled project could incur provider charges; the server cannot verify a provider's billing plan.
- Native, deterministic charts do not require an AI image quota.

## Architecture

```mermaid
flowchart LR
  M[Manual / template / voice] --> VM[Compose ViewModel]
  VM --> E[Java WorkoutEditor / command use cases]
  E --> D[Immutable domain records]
  VM --> RP[WorkoutRepository / MobileStore]
  RP --> R[(Room)]
  VM --> A[AnalyticsEngine]
  A --> S[WorkoutSummary]
  S --> AP[AiProvider]
  AP --> L[Offline report]
  AP --> P[ChatGPT plan adapter]
  AP --> G[Optional backend adapter]
  S --> H[ReportHandoff]
  H --> C[ChatGPT / Gemini UI]
  VM --> SY[SyncLocalStore / CloudGateway]
  SY --> API[Spring Boot + JWT]
  API --> DB[(PostgreSQL)]
```

| Module | Technology |
|---|---|
| core-domain | Dependency-free Java 17 target, shared with mobile and Java 25 server |
| android-app | Kotlin 2.1.20, Compose Material 3, Android Gradle Plugin 8.9.2, Gradle 8.11.1, Room 2.7.1, target/compile API 35, minimum API 26 |
| backend | Java 25, Spring Boot 4.2.1, Spring AI 2.1.1, Spring Security, JDBC, Flyway, PostgreSQL |
| CI | GitHub Actions standard hosted runners |

Version pins are explicit and intended for compatibility rather than chasing every latest Android library. The Android and backend dependencies resolved in GitHub CI.

**Architecture choices:** hand-written constructor DI at composition roots instead of Hilt; thin HTTPS gateway instead of Retrofit/OkHttp; JDBC aggregate snapshots instead of JPA/Hibernate for cloud sync. Room is relational on device. These simplify failure handling and dependencies while keeping changeable interfaces. No microservices are needed for a personal app.

## Build and test

### Android (local)

Install Android Studio (or Android SDK + JDK 21 + Gradle 8.11.1). Set Android SDK path in `local.properties` (ignored). Install SDK platform 35 and build tools 35.0.0. From project root with Gradle on PATH:

```sh
gradle :core-domain:test :android-app:testDebugUnitTest :android-app:assembleDebug
gradle :android-app:lintDebug
gradle :android-app:connectedDebugAndroidTest  # requires an emulator or phone via adb
```

This archive includes Gradle build files but no wrapper binary or Gradle distribution. Generate an official wrapper with `gradle wrapper --gradle-version 8.11.1` once Gradle is installed; then commit the generated wrapper files. GitHub CI provisions Gradle directly without needing a wrapper.

### Domain-only

```sh
bash scripts/test-core.sh
```

Requires Java 17+ compiler; in a trimmed JRE with the compiler module the script uses the module entry point. Tests can also run via Gradle or Maven.

### Optional backend

Install Java 25, Maven and PostgreSQL, or use Docker Engine with Compose.

```sh
cp .env.example .env
# Edit .env to provide DB_PASSWORD, LIFTLOG_PASSWORD (16+ characters),
# and LIFTLOG_JWT_KEY (random, >=32 bytes). Never commit secrets.
docker compose up --build
```

The Docker Compose server binds to localhost on port 8080. API health check: `http://localhost:8080/actuator/health`. For the phone, use an owner-operated HTTPS reverse proxy/host, then configure URL and sign in from Settings. The Android client blocks cleartext HTTP and cross-host redirects. Login issues a 12-hour JWT; sign in again when it expires. Single-owner personal deployment only; no public signup.

```sh
mvn -B -pl backend -am -DskipTests package
```

Use environment variables from `.env.example` when launching outside Compose. Run database integration tests only with an isolated test database and `LIFTLOG_RUN_DATABASE_TESTS=true`. Workflow provisions disposable PostgreSQL.

### Optional Gemini server inference

Only if you deliberately set up an eligible zero-billing Gemini developer project:

```dotenv
LIFTLOG_AI_PROVIDER=gemini
LIFTLOG_EXTERNAL_AI_ENABLED=true
SPRING_AI_MODEL_CHAT=google-genai
GEMINI_API_KEY=<your own secret>
GEMINI_MODEL=<free-tier eligible model>
LIFTLOG_AI_DAILY_LIMIT=5
```

Check provider eligibility, pricing and quota yourself. The request counter reserves a slot before inference and counts failures. No automatic paid fallback. Disconnect from the backend or return to offline mode anytime.

## Backup & restore (2.1.0)

- Normal same-certificate upgrades preserve the Room database and settings; no backup restore is necessary. Keep the same app ID and use increasingly numbered permanently signed APKs. The personal release workflow runs on main pushes after one-time setup of the five signing secrets, verifies the pinned signing certificate and refuses mismatches. Debug artifacts are not update-safe.
- On first open, existing local data is retained. On an empty installation, scan the latest accessible valid backup from Downloads/LiftLog or a user-selected folder; if found, restore automatically and report counts. If none can be accessed, offer Browse for backup file, Find backup in folder, or Continue. Manual restore previews the backup and merges only new IDs.
- Enable automatic backup at onboarding or in Settings. After successful changes, the app saves verified JSON outside app-private storage. The default on Android 10+ is Internal storage / Download / LiftLog; Android 8–9 requires selecting a folder. Latest three automatic copies made by this installation are retained; manually saved copies are not rotated. Settings shows location, timestamp, and errors. Back up now and Save backup as are available.
- Full backups contain workouts/sets, reports, measurements, routines, custom exercises and safe workout preferences. They omit credentials, AI tokens, signing keys, sync metadata and active timer state. They are readable local JSON, not encrypted backup archives, so store them in a private location. SHA-256 detects accidental corruption; Room import is transactional and matching IDs/tombstones are preserved. V1 workout-only JSON is compatible.
- After uninstall, Android may revoke permission/ownership of shared files even though files remain. No unrestricted filesystem scan is used. Select the old file or grant its folder once using Android Files if automatic discovery fails. Cloud-based Android system backup is not enabled. No guarantee of recovery after hardware loss unless you separately copy the backup to a trusted location.

## Changes in v2

- 2.1.1: no silent exercise/set overwrites; resolved command preview with editable transcript, explicit named additions, dumbbell aliases, voice language fallback and remembered system option. No database schema or signing-key change.

- 2.0.0: advanced analytics and optional ChatGPT plan account connection, provider selection, named `LiftLog.apk`.
- 2.1.0: full portable backups, local automatic generations, first-launch detection and restore, explicit file and folder browsing, permanent release signing gate. No database schema change.
- 2.0.1: Back / Leave session with safe discard for empty drafts and resume without data loss; recognizer lifecycle correction and system voice fallback for busy errors. No database migration needed.

## Current limitations and next milestones

- The debug APK and server JAR have been built in CI; real-device acceptance, signed-update checks and external AI inference remain unverified.
- Voice is a conservative, English-first grammar: unknown instructions require typed/manual input. No always-listening wake word, sensor-based rep counting, or smartwatch integration.
- Timer state restores on reopen; notifications need permission and Android may delay approximate alarms in Doze. Force-stop or reboot can prevent an alert until the app is reopened; no background exact-alarm guarantee.
- Backups from releases before 2.1 are workout-only. Full 2.1 backups include other saved data, but omit credentials, tokens, signing secrets and active timer state. Current device/workflow tests do not verify uninstall/reinstall permission restoration or actual storage providers.
- Cloud sync is explicit, single-owner, snapshot-based; conflicts preserve local edits and report a count, but no automatic conflict resolution UI, incremental paging or multi-account migration yet. Use one backend/account for a database; backup before changing it.
- Exercise library is a curated list with custom entries; no videos, progress photos, exercise instructions, wearable integration, push reminders or automatic payment processing.
- Subscription policy and provider ports are planned extension points; no billing or purchase API. No guaranteed commercial hosting or inference at zero cost.
- Estimated 1RM is a proxy, not a measurement or recommendation. Compare like-for-like exercise technique, units and repetitions. Not medical or training prescription.
- Android accessibility, real-device performance and speech recognition need acceptance tests.

See [HLD](docs/HLD.md), [LLD](docs/LLD.md), [feature and acceptance matrix](docs/TESTING.md), [API](docs/openapi.yml), and [provider switching](docs/EXTENDING.md).

## Portfolio

Use accurate resume claims only after builds/tests pass. Screenshots can be captured from your installed version. Example after validation:

- Built an offline-first Android workout tracker with shared Java domain services, Kotlin/Jetpack Compose screens and Room.
- Applied SOLID and Ports/Adapters to isolate AI, voice, time and persistence.
- Developed optional Spring Boot/PostgreSQL sync with JWT authentication, version checks and configurable AI adapters.
- Automated Android builds and Java tests with GitHub Actions.

No open-source license has been selected. A public repository does not itself grant permission to reuse the code.
