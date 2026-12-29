# HLD — LiftLog

## 1. Problem and goals
Fast, accurate mobile workout recording even with poor gym connectivity. Per-set performance is the source of truth. Input can be manual, assisted or spoken. Reports and charts should not require a paid provider. Personal Android app first; future opt-in remote sync and subscriptions. A modular monolith is appropriate now.

## 2. Functional requirements
Actors: owner, optional future accounts. Start/edit/finish sessions, add exercises/sets, local auto timestamps + date override, routines, voice commands, timers, search, analytics, reports, measurement history, export, optional sync. API v1 is in openapi.yml.

## 3. Non-functional requirements
- Offline critical reads and writes; eventually consistent remote sync.
- Privacy: device-first, no mandatory login; manual approval for AI data sharing; no automatic paid API fallback. Credential loss should not prevent local access.
- Core domain isolated from adapters; deterministic testable clocks; stable API, schema evolution through migrations.
- Local write is transactional, remote CAS updates avoid last-writer-wins.
- Accessibility: minimum target size, clear status/labels; real-device verification still required.
- Security: single owner, HTTPS, JWT with expiry/issuer/signature, no public signup, secrets outside git, provider rate cap. Public multi-user deployment needs stronger auth/rate-limits/audit/privacy.
- Availability target: local app usable without cloud; no guaranteed cloud SLA on free hosting.

## 4. Scale estimate (illustrative assumptions)
Personal usage: 5 sessions/week × 6 exercises × 3 sets = 90 sets/week, approximately 4,680/year.
At 500 bytes per set record including indexes/serialization allowance, ~2.34 MB/year for sets, plus sessions/metadata, comfortably small for device storage. Photos are excluded.
If 10,000 active users eventually log at that rate, ~46.8M set records/year (~23.4 GB raw assumption, not a benchmark); 900k sets/week. Peak sync concentration and report calls would drive capacity rather than average ingest. Before scaling: measure actual DB rows/index/storage, migrate to multi-tenant accounts, page incremental sync, implement queues only where measured.

## 5. Design
```mermaid
flowchart TD
 UI[Compose manual / assisted / voice] --> VM[Application orchestration]
 VM --> R[WorkoutRepository port]
 R --> DB[(Room normalized workout graph)]
 VM --> E[Java immutable editor + command use case]
 VM --> AN[AnalyticsEngine]
 AN --> RP[AI provider / ReportHandoff]
 RP --> OFF[Offline analytics]
 RP --> HAND[User-approved consumer chat handoff]
 RP --> REM[Optional remote report gateway]
 VM --> TS[Rest timer/alert ports]
 VM --> SY[SyncLocalStore + CloudGateway]
 SY --> API[Spring Boot modular monolith]
 REM --> API
 API --> SEC[JWT authentication]
 API --> PG[(PostgreSQL snapshots + version and usage)]
 API --> PROV[Configurable provider adapter]
```
Mobile is local source of truth. Cloud sync pushes dirty aggregate with expected server version and operation ID. Server uses transaction + unique owner/workout key; if expected not current, return HTTP 409 and keep local dirty record. Successful acknowledgement updates server version only. Pull only replaces clean older local version or inserts new record. Deletion uses tombstone. Last operation replay is idempotent; older replay after another mutation is conflict. Single-owner, max list 10k, no automatic merge or paging.

## Evolution
Incremental cursor and operation log for multiple devices, server-side ACL per authenticated user, multi-tenant isolation, retry/backoff, conflict UI, provider circuit breakers, per-feature entitlements/billing webhooks, subscription state, restore, retention policy and metrics. Keep core AI port unchanged. Use official Sign in with ChatGPT plan integration only after verifying eligibility; do not scrape consumer UI. Paid billing remains separate and disabled by default.
