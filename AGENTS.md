# KNOWRA repository instructions for AI agents and contributors

These rules apply to every agent (ChatGPT, Gemini, Copilot, Codex, and human contributors) working in this repository. Read this file before editing code. The architecture map is in [docs/PROJECT_MAP.md](docs/PROJECT_MAP.md); the detailed Android layer notes are in [app/ARCHITECTURE.md](app/ARCHITECTURE.md).

## Product and repository shape

- KNOWRA is an Android-first, tablet-oriented study application. The Android application is the single Gradle module `:app`.
- The root Node project is a test harness for the Cloudflare Worker and Firestore rules; it is not a second application frontend.
- `gateway/cloudflare-worker` is a separately deployed service. Do not assume that code in the Worker is active in the Android runtime.
- The production Android AI path currently goes through `StudyAiService`, using Firebase AI Logic and direct Gemini REST. The gateway client under `app/src/test` is test-only. Android update transport currently uses HTTPS/Drive directly and does not attach the Worker bearer token. Never document provider fallback or Worker integration as active unless a production call path, auth contract, and tests have actually been added.
- Dependency wiring is currently manual: the foreground graph is assembled in `MainActivity.kt` / `StudyAppShell`; WorkManager has its own application-scoped graph in `ScholarAiBackgroundRuntime`. Do not introduce another service locator or DI framework as a one-off.

## Existing ownership boundaries

| Area | Current owner |
|---|---|
| App entry, activity lifecycle, top-level Compose shell, Android intents and OEM stylus events | `MainActivity.kt` |
| UI screens, Compose components, theme | `ui/screens`, `ui/components`, `ui/theme` |
| UI-facing state and feature commands | `ui/viewmodel`; `StudyAppViewModel` is the public facade and `StudySession` owns session state/jobs |
| Shared rules and processing engines | `domain` |
| Room, DataStore adapters, Firebase/Firestore, AI transport, backup and update I/O | `data` |
| Shared configuration, preferences, network, logging, security utilities | `core` |
| Persistent background work | `domain/background` and `ScholarAiBackgroundRuntime` |
| Worker runtime and deployment | `gateway/cloudflare-worker` |

Before adding a class or file:
1. Search for an existing implementation, model, repository, coordinator, composable, or worker that already owns the behavior.
2. Extend the existing owner or split it behind a compatible facade; do not create a parallel implementation just because a file is large.
3. Trace the full path from the UI/entry point to the owner, persistence/transport, and back to observable UI state.
4. If a new file is justified, wire it into its real caller, dependency graph, navigation/manifest/worker registration where applicable, and tests in the same change.
5. Search all call sites after editing. A new source file that is not referenced by production code or a test is not an integrated feature.

## Layering rules

- `core` must not depend on `ui`.
- `data` must not import Compose UI or screen/view-model implementation classes.
- `domain` must not depend on `ui`. Android framework dependencies currently exist in some domain engines; do not expand that coupling without a documented reason.
- **Existing debt:** `core`, `data`, and `domain` currently have cross-layer imports (for example, preferences in `core` use data/domain types; some domain engines use Room/data models; AI data services use domain policy types). The table above is an ownership guide, not a fully enforced Gradle dependency graph. Do not add new cross-layer imports casually; extract shared contracts gradually and preserve compatibility facades.
- UI renders state and sends actions; it must not duplicate grading, document-processing, persistence, retry, or sync rules.
- Reuse canonical models and mappers. Do not create a second DTO/entity for the same concept without a migration/contract reason.
- Keep network, disk, OCR, PDF parsing, compression, and hashing off the main thread.
- Do not use `GlobalScope` or production `runBlocking`. Preserve cancellation and coroutine structured concurrency.
- Do not swallow `CancellationException` in broad `runCatching` blocks.

## Critical compatibility invariants — do not rename or regenerate casually

These identifiers are persisted, externally configured, or required to update installed copies. A display-name change is not permission to change them.

- Android `applicationId = com.aistudio.studycompanion.kxmvrt`, namespace, signing configuration, key alias, and signing certificates.
- Firebase project/database identifiers, OAuth client IDs, App Check configuration, and Cloudflare/Drive secret names.
- Room database name, entity/table/column names, schema version, exported schemas, and migration history.
- DataStore/SharedPreferences file names and keys; Android backup/data-extraction rule paths; Keystore aliases.
- WorkManager unique work names/tags, notification channel IDs, media-session IDs, deep-link contracts, and widget/provider IDs.
- Backup root/folder IDs, manifest format, snapshot IDs, archive compatibility, and provider-specific remote identifiers. Legacy Google Drive/OneDrive folders must remain discoverable.
- Update manifest schema, monotonic `versionCode`, signing public/private key contract, partial-download cache state, and installer handoff.
- Firestore collection/document paths, rules, and serialized enum values.

If one of these must change, write an explicit migration, backward-compatibility test, and rollback/recovery note first. Never solve a branding task by renaming a technical identifier.

## Feature-specific rules

### AI and model transport
- `StudyAiService` is the Android AI orchestration facade; `GeminiDirectRestClient` owns direct REST transport, model discovery, retry/fallback, SSE parsing and response extraction.
- Keep prompt construction, request schemas, response validation, model catalog, transport, and UI rendering as separate responsibilities. Reuse existing request/response types.
- The app's current production provider catalog is Gemini-only. Do not expose Groq/OpenRouter/DeepSeek as selectable production providers until a real Android transport, secure key handling, provider-specific model catalog, streaming/error behavior, and tests exist.
- Never place API keys, OAuth tokens, or Worker shared secrets in source, APK resources, logs, or public build fields.
- Preserve partial stream text and distinguish successful finish from EOF, malformed frames, blocked responses, quota errors, and cancellation.

### Documents, PDF and OCR
- Preserve source file IDs, page numbers, page anchors, block IDs, and citations end-to-end.
- Extract native PDF text before invoking OCR. Do not OCR pages that already have adequate native text.
- Large document work belongs in the persistent background pipeline with Room checkpoints; do not move long-running work into Activity or composable scopes.
- Keep pen/gesture state, reading positions, annotation history, export, and Office-document behavior covered by regression tests before splitting viewer code.

### Persistence and synchronization
- Room is the local source of truth for offline study. Firestore is account-scoped synchronization, not a replacement for local persistence.
- Keep unauthenticated paths free of Firestore reads/listeners/writes.
- Preserve deterministic IDs and conflict handling between Room and Firestore. Review rules and tests whenever a serialized model or collection changes.
- Never add destructive Room fallback migrations. Add the exported schema and populated-database migration tests.

### Backup and restore
- Treat Google Drive and OneDrive as different provider implementations; test each independently.
- Discover legacy roots before creating new folders. Reuse existing remote IDs and contents; do not use replace/overwrite semantics on a live backup folder.
- Validate manifests, hashes, archive contents, and account ownership before restore. Keep the latest valid snapshot protected.
- Test old-only, new-only, both-present, missing-manifest, stale-cache-ID, interrupted-upload, and restore-failure cases.

### Updates and publishing
- PR checks do not publish production APKs. A push/merge to `main` triggers the publishing workflow; verify the intended artifact channel and update metadata before changing that workflow.
- Keep the installed app's signer stable. Never publish a release signed with a different key.
- Verify APK SHA-256 and signing certificate before installation; never weaken fail-closed release verification.

## Required validation for a code change

Run the smallest relevant tests while iterating, then the full applicable checks before merge:

```bash
./gradlew :app:testDebugUnitTest --no-daemon
./gradlew :app:assembleDebug --no-daemon
npm ci --ignore-scripts --no-audit --no-fund
npm test
```

For Room changes, also verify:
```bash
git diff --exit-code -- app/schemas
test -z "$(git ls-files --others --exclude-standard app/schemas)"
```

For UI/PDF/stylus changes, include tablet-sized RTL and LTR regression coverage and document any device-only verification that CI cannot perform.

## Refactoring protocol

- Refactor in small, reviewable slices. Preserve public APIs with facades while extracting internal responsibilities.
- Do not combine broad file moves, behavior changes, database changes, and branding changes in one PR.
- Before moving/deleting a file, search its symbols, resources, reflection names, manifest references, ProGuard rules, tests, and generated/build references.
- Update architecture docs and tests in the same PR. Record what is intentionally still legacy and why.
- Do not mark a task complete because a file was created. Confirm the production call path and test the behavior.
- Do not delete tracked assets, old schemas, backups, or historical compatibility code based only on a name or an agent's guess.
