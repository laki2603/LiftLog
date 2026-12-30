# LLD — shared Java core and adapters

## Core types and relationships
Workout(id, title, startedAt, endedAt, updatedAt, notes, exercises[])
WorkoutExercise(id, muscle, name, restSeconds, notes, sets[])
WorkoutSet(id, number, targetReps?, weightKg?, actualReps?, completedAt?, source, type, rir?)
Canonical weight = kg. Payload timestamps = epoch milliseconds, UI in user's timezone.
Completed set requires weight (zero external load allowed), actual reps and completion time. Plans can omit weight; only completed sets contribute to volume. Workouts are immutable; WorkoutEditor constructs replacements. Removing a set renumbers contiguous sets.

```mermaid
erDiagram
 WORKOUTS ||--o{ EXERCISES : contains
 EXERCISES ||--o{ SETS : contains
 WORKOUTS { string id PK
 string title
 long startedAt
 long endedAt
 long updatedAt
 long serverVersion
 boolean dirty
 boolean deleted }
 EXERCISES { string id PK
 string workoutId FK
 int position
 string muscle
 string name
 int restSeconds }
 SETS { string id PK
 string exerciseId FK
 int number
 int targetReps
 double weightKg
 int actualReps
 long completedAt
 string source
 string type
 int rir }
```
Room also has reports, custom exercises, measurements, templates. Keep Room schema history and non-destructive migrations for v2+. Server stores an aggregate snapshot in PostgreSQL JSONB with owner_id/workout_id composite key, server version, last operation ID, date and deleted flag. This preserves set fields and enables atomic aggregate updates. For future analytical cross-user queries use a normalized projection/event pipeline, not premature distributed services.

## Interfaces
- WorkoutRepository: list/find/save/delete
- TimeProvider: epochMillis
- ExerciseCatalog: entries/search
- VoiceCommandParser: parse transcript -> immutable VoiceCommand
- AnalyticsEngine: summarize(workouts, from, to)
- AiProvider: name, generateReport(WorkoutSummary)
- ReportHandoff: label/destination/prompt (manual handoff distinct from inference)
- MobileStore: ancillary mobile persistence (templates/reports/measurement)
- SyncLocalStore: pendingSnapshots/acknowledge/acceptRemote
- CloudGateway: push/list/report
- TimerAlert: schedule/cancel
- WorkoutSyncPort: server aggregate list/apply
- UsagePolicy: configurable future feature entitlement extension (not active billing)

## Design patterns
Dependency inversion/ports and adapters, constructor dependency injection, immutable records, Strategy for AI/analytics/speech, Repository, parsed command value + executor (Command-style), adapter, config-driven provider selection, state-based immutable timer, domain validation. Avoid unnecessary interfaces on plain values; no speculative microservices.

## Flows
Manual Log: Compose row draft -> Save/Complete -> VM validates via WorkoutEditor -> Room transaction -> state -> optional rest timer. Voice: speech or text -> parser -> SetCommandExecutor.prepare resolves exact workout/exercise/set without mutation -> editable preview -> confirmation + snapshot/selection check -> executor/clock navigation -> shared editor. Explicitly named exercises never fall back to the selected exercise. Implicit records use only empty sets, completed sets are protected, and unknown names are rejected unless explicitly added as custom exercises. Speech errors 12/13 retry US English once, error 8 retries once; consented system voice preference and typed commands provide fallbacks. History reuses editor, templates copy planned sets not completion. Timer deadline persisted and notification scheduled independently of DB. 
Analytics: LocalAnalytics scans completed sets in range, groups by primary muscle, daily training volume, returns max load & reps, approximate Epley for non-warmup eligible reps. Reports use the verified summary. Prompts exclude raw notes, photos, user identifiers and credentials, but exercise names and timestamps are still personal data. 
Sync: explicit settings action, encrypted JWT token; aggregate mutation with CAS; preserve on conflict. Report API uses configured provider only (offline default). Remote request quota reserved atomically before each external call.

## Security
HTTPS required for phone cloud adapter, no redirects, private owner login, HS256 signature/issuer/expiry, max auth attempts per process, database scoped to principal, parameterized SQL, startup secret checks, no secret logging, Android Keystore encryption. Design is personal-use, not ready for public multi-user exposure; require HTTPS ingress, rate limiting, per-user accounts, secret rotation, security review and consent before scaling.
