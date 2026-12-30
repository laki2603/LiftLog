# Extending LiftLog

## Add an automated AI provider without changing business logic
Implement the pure-Java contract:

```java
public interface AiProvider {
    String name();
    AnalysisReport generateReport(WorkoutSummary summary);
}
```

Example new adapter in infrastructure/backend:
```java
final class FutureProvider implements AiProvider {
    private final FutureClient client;
    FutureProvider(FutureClient client) { this.client = client; }
    public String name() { return "Future provider"; }
    public AnalysisReport generateReport(WorkoutSummary summary) {
        return new AnalysisReport(name(), System.currentTimeMillis(),
            client.generate(ReportPrompt.compose(summary)));
    }
}
```

Register bean by key in the composition root (ReportConfiguration), set `LIFTLOG_AI_PROVIDER=future`, add provider-specific settings/secrets, and test contract. ReportService and workout business logic remain unchanged. Keep external use explicitly enabled with no paid fallback; review provider terms, costs, credentials and input/output privacy before use. 
The app already has local AiProvider and RemoteAiProvider (server configured adapter). User-mediated ChatGPT/Gemini handoff is a different port, ReportHandoff, so no fake automated API claims. Official ChatGPT plan integration is documented at https://developers.openai.com/siwc/quickstart and requires eligibility; implement after authorization/device testing. API billing is separate.

## Add voice commands
Implement VoiceCommandParser or extend grammar; add action to VoiceCommand, handle domain mutations in SetCommandExecutor and navigation/timer actions in VM; reuse WorkoutEditor. Add parser and use-case tests. Never silently infer completion, unspecified weight or reps. Resolve the destination in SetCommandExecutor.prepare before rendering the review dialog; reject stale/ambiguous commands and never redirect an unknown name to the currently selected exercise. Preserve existing populated and completed sets; require an explicit numbered draft edit or manual correction. Test catalog aliases and unknown names.

## Change data store or sync
Implement WorkoutRepository, MobileStore/SyncLocalStore interfaces and plug into MobileDependencies. Server implements WorkoutSyncPort; current adapter is PostgresSyncAdapter. Keep records immutable and treat transaction and version as adapter responsibilities. Add contract/serialization/repository tests; design migrations rather than destructive reset.

## Future subscription
UsagePolicy has no active billing. Current plan is personal free; optional external server cap configurable. Add separate EntitlementResolver and PaymentProvider contracts (don't couple domain to payment SDK), per-account plans, validated server payments/webhooks and quotas. Keep local logging and chart export independent from subscriptions. No payments are enabled now.

## Code and dependency versions
Backend Java 25, core Java 17 target (Android compatibility), Kotlin UI. Versions pinned in Gradle and Maven; update them in small verified steps and commit test results. Explicit DI preferred where manageable; optional Hilt later. Never introduce paid service or externally send data without permission.


## Personal ChatGPT plan adapter (2.0)

`PlanConnection` is an Android-side port. `ChatGptPlan` encapsulates official browser OAuth/PKCE, signed ID-token checks, encrypted profile storage, refresh/revocation, eligible model discovery and streaming responses. It returns an `AiProvider` for the selected model; the Java `ReportService` and `AnalyticsEngine` are unchanged by provider selection. No model identifiers are hard-coded; use the eligible catalog. Gemini browser handoff and configured server adapters are separate strategies. A future provider implements `AiProvider` (plus its own supported account connection if required), is composed at the application boundary and is tested with an injected fake; the workout domain never sees tokens or HTTP. No inference is triggered automatically or silently falls back to a paid API.

A future commercial tier requires a separate entitlement policy, provider approval where applicable, secure server-side metering and billing; it must not reuse a personal ChatGPT plan connection as a commercial API.


## Backup (2.1)

BackupFileStore is a storage port (Android MediaStore / SAF implementation); BackupRepository merges a validated BackupData snapshot atomically. BackupCodec is the versioned serialization/integrity adapter. Add future fields using a new compatible format version, with explicit migrations and tests; never export credential stores. Startup recovery is guarded by an empty local database, manual recovery merges rather than replaces, and automatic snapshots are deduplicated by payload fingerprint. Remote backup may be implemented as a separate opt-in storage adapter without changing the domain.
