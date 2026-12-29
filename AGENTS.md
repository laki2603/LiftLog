# LiftLog contributor instructions
- Keep Java domain types independent of Android, Spring, JSON and SQL.
- Route manual, template and voice workout mutations through domain use cases.
- Integrate services via ports. Add a provider adapter and composition-root wiring rather than editing workout use cases.
- Do not put passwords, API keys, personal workout exports, tokens or signing keys into Git.
- Default to offline and explicit consent for external sharing. Never enable paid AI fallback automatically.
- Count only completed sets. Do not guess missing weights, repetitions or outcomes.
- Run scripts/test-core.sh and relevant Gradle/Maven tests. Do not claim an APK or backend works until CI or device tests validate it.
- Keep Room migrations non-destructive. Keep application ID and signing key stable for updates.
- Update README, docs and tests with behavioral changes.
