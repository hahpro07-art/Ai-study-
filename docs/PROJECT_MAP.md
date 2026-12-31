# KNOWRA — project and runtime map

This document describes the repository at the current `main` baseline and is intended as the shared map for maintainers and AI agents. It distinguishes code that is present from code that is actually wired into the Android production path.

## 1. Repository at a glance

| Path | What it contains | Runtime role |
|---|---|---|
| `app/` | Android app, resources, Room schemas and Android tests | Production Android application |
| `app/src/main/java/com/example/core` | Shared configuration, preferences, logging, network/security helpers | Used by app/data/domain |
| `app/src/main/java/com/example/data` | Room, DataStore adapters, Firebase, AI transport, backup and update I/O | Production data and integration layer |
| `app/src/main/java/com/example/domain` | Study rules, document/PDF/Office engines, RAG, tutor, exams and background processing | Production business/processing layer |
| `app/src/main/java/com/example/ui` | Compose screens/components, themes, view-model state and feature actions | Production presentation layer |
| `gateway/cloudflare-worker` | Independently deployed Worker, provider adapters, update proxy and tests | Separate cloud service; not automatically part of the Android runtime |
| `firestore.rules`, `firebase.json`, `firestore.test.js` | Firestore security rules and emulator tests | Cloud data security validation |
| `.github/workflows` | PR checks and Android APK publishing | CI/CD |
| `docs/`, `README.md`, `DESIGN.md` | Setup, product design, architecture and review notes | Engineering documentation |
| `package.json` | Node scripts for Worker and Firestore tests | Test harness only; not an Android/web frontend |

The repository currently has one Android Gradle module, `:app`. The main source tree contains approximately 302 Kotlin files; the test source tree contains approximately 62 Kotlin files. The repository has no separate Gradle `:data`, `:domain`, or `:ui` modules.

## 2. Layer ownership and dependency direction

```text
MainActivity / Compose UI
        |
        v
StudyAppViewModel (public UI facade)
        |
        v
StudySession + feature command files
        |
        +---------------------+
        |                     |
        v                     v
Domain engines           Data repositories/services
        |                     |
        v                     v
Processing rules         Room / DataStore / Firebase / HTTP
```

- **Core**: shared settings, language, network, logging, feature flags and local encryption helpers.
- **UI**: displays immutable state and dispatches actions. It should not own persistence or duplicate business rules.
- **ViewModel**: `StudyAppViewModel` exposes the UI-facing API; `StudySession` owns session state and jobs. Feature-specific view-model files hold command groups.
- **Domain**: document intelligence, RAG, exam grading, PDF/Office processing, tutor orchestration, speech and background task behavior.
- **Data**: Room and Firestore repositories, AI requests/transports, cloud backup providers and update download/security logic.

The diagram above is a responsibility map, not a dependency graph enforced by Gradle. There are existing compile-time dependencies across `core`, `data` and `domain`: for example, `PreferencesRepository` in `core` consumes AI data and PDF/domain types; several domain engines consume Room/data models or repositories; and some AI data helpers consume domain policy types. The current `domain` package is also pragmatic rather than pure Kotlin: some engines use Android APIs. Treat these as known architecture debt. Do not add new cross-layer dependencies casually; extract contracts and move packages in small compatibility-preserving steps.

## 3. Application startup and dependency wiring

1. Android launches `MainActivity`. It owns Activity lifecycle, system bars, intent routing, OEM stylus input and top-level Compose hosting.
2. `StudyCompanionRoot` loads root preferences, language/theme direction, auth state and startup readiness.
3. `StudyAppShell` obtains the session-scoped `StudyAppViewModel` through a manual `viewModelFactory`.
4. The factory builds the foreground object graph: `StudyLocalDatabase`, DAOs, `StudyCloudRepository`, `HybridStudyRepository`, `PdfStorageManager`, `PdfPageRenderer`, `PdfIngestionEngine`, `PdfAnnotationRepository`, `PreferencesRepository`, `NetworkMonitor` and `StudyAiService`.
5. The `StudyAppViewModel` creates `StudySession`; the UI observes its state through StateFlow and lifecycle-aware collection.
6. `ScholarAIBackupManager` is a separate app-scoped singleton coordinating backup UI, account ownership, Drive consent and backup lifecycle.

**Organization issue:** the foreground graph is manually assembled in `MainActivity.kt`, while background workers build a second graph in `ScholarAiBackgroundRuntime`. This is intentional separation from Activity lifecycles, but shared construction/configuration should eventually move behind a small application-level dependency provider so both paths cannot drift. Do this only with tests proving both graphs resolve the same database, preferences, Firebase database ID and AI configuration.

## 4. Main production feature flows

### AI requests

```text
UI / feature command
  -> StudyAppViewModel / StudySession
  -> StudyAiService
       -> Firebase AI Logic
       -> GeminiDirectRestClient (direct Gemini REST, streaming and recovery)
  -> request-specific helpers / validators
  -> UI state or persisted result
```

- `StudyAiService` is the Android AI orchestration facade. It owns task-level AI operations, request budgets, streaming recovery and usage reporting.
- `GeminiDirectRestClient` owns direct REST transport, model discovery, request/response JSON, retry and SSE handling.
- Request helpers such as `StudyMaterialRequests`, `DocumentTeachingRequests`, and `PageVisionRequests` group specific request contracts.
- `AutonomousTutorAiClient` handles autonomous tutor turns.
- The current Android provider catalog is Gemini-only. The Worker supports additional upstream providers, but that does not mean Android uses them.
- `ScholarAiGateway` under `app/src/test` is a test-only client; it is not a production Android gateway integration.

### PDF/document ingestion and knowledge

```text
Incoming URI / selected file
  -> import and storage
  -> PdfIngestionEngine
       -> NativePdfTextExtractor (native text first)
       -> PdfPageRenderer (page images when required)
       -> PageVisionRequests / StudyAiService (OCR and vision only when required)
  -> Room document/page/block/chunk records
  -> DocumentIntelligenceEngine / DocumentProcessingCoordinator
  -> knowledge map, summaries, topic explanations and progress
  -> RAG retrieval with document/page anchors
  -> tutor, study modes, comparisons and exams
```

Key owners:
- `domain/pdf`: ingestion, text extraction, rendering, cache, annotations, selection, handwriting and navigation math.
- `domain/intelligence`: document lifecycle, coverage, knowledge map, topic teaching, summaries and whole-document study.
- `domain/rag`: retrieval, embeddings, query understanding and source anchors.
- `data/local`: Room entities/DAOs and document persistence.
- `ui/viewmodel/DocumentIntelligenceFlows.kt`: UI-facing observation and teaching workflow composition.

Preserve source file IDs, page numbers, block IDs, citation anchors and coverage/checkpoint state across every stage. Native text extraction should precede OCR.

### Local-first persistence and cloud sync

- `StudyLocalDatabase` is the Room database and exports schemas under `app/schemas`.
- `HybridStudyRepository` coordinates local workspace data and cloud synchronization.
- `StudyCloudRepository` is the Firestore-facing repository.
- `PreferencesRepository` owns DataStore preferences.
- Unauthenticated/guest usage must remain functional locally and must not issue Firestore reads/listeners/writes.
- Room version at this baseline is 15. A schema change requires an explicit migration, updated exported schema, and populated-database regression tests.

### Background processing

```text
UI request
  -> persistent task record/checkpoint in Room
  -> WorkManager enqueue
  -> ScholarAiLongTaskWorker
  -> ScholarAiBackgroundRuntime
  -> domain engines + StudyAiService
  -> progress/checkpoints/results in Room
  -> UI observes task state
```

Background execution must not depend on Activity or composable lifecycles. Cancellation must preserve committed checkpoints and partial results where the task contract allows it.

### Backup and restore

```text
ScholarAIBackupManager
  -> BackupCollector / BackupSerializer / BackupCompressor / BackupVerifier
  -> BackupUploader + provider implementation
       -> GoogleDriveBackupProvider
       -> OneDriveBackupProvider
  -> BackupManifestManager / remote snapshot history
  -> BackupRestorer
```

Google Drive and OneDrive have different APIs and must have separate tests. Legacy folder names and IDs remain discoverable. Never replace a live folder or assume a new display name means the remote data should be recreated.

### In-app updates

- `AppUpdateManager` coordinates manifest checks, version comparison, resumable download state, SHA-256/signature verification and installer handoff.
- `UpdateNetworkTransport` handles HTTPS/Drive access.
- `ApkSecurityVerifier` validates integrity/signing identity.
- GitHub Actions builds the APK and writes update metadata to Drive. A push/merge to `main` triggers the publishing workflow.
- The current Android update transport does not attach the bearer token required by the Worker private update endpoints. Do not point the app at those endpoints until the auth contract is implemented and tested.

### Cloudflare Worker

The Worker is a separate deployment for AI proxying and private update endpoints. It has its own secrets, auth, rate limiting, upstream provider adapters, SSE and tests. The current Android production path does not route AI requests through it, and the update downloader does not use its bearer-token endpoints. Treat integration as a separate future project, not a cleanup task.

## 5. Current architectural hotspots

These files are large and have multiple responsibilities. Their size is a signal for staged extraction, not permission to split them mechanically.

| File | Approx. lines at baseline | Main concern |
|---|---:|---|
| `GeminiDirectRestClient.kt` | 2,879 | Model discovery, key rotation, unary/binary requests, streaming, SSE and error handling share one object |
| `PdfViewerPane.kt` | 2,813 | Viewer composition, Office handling, annotation actions, floating controls, navigation and effects |
| `StudyAiService.kt` | 2,245 | Task orchestration, provider resolution, budgets, transport selection, streaming recovery and many task methods |
| `MainActivity.kt` | 2,393 | Activity/OEM stylus handling and large root/shell composition coexist |
| `ScholarAiLongTaskWorker.kt` | 1,860 | Persistent task dispatch, progress, foreground behavior and multiple task handlers |
| `DocumentIntelligenceEngine.kt` | 1,618 | Document lifecycle and several analysis/indexing responsibilities |
| `StudyCloudRepository.kt` | 1,283 | Firestore mapping, validation and many persistence operations |
| `HybridStudyRepository.kt` | 1,311 | Local/cloud orchestration and conflict/sync rules |
| `PdfIngestionEngine.kt` | 1,290 | Ingestion pipeline and extraction/OCR coordination |
| `PreferencesRepository.kt` | 82 KB | Large preference surface; key ownership and migrations need careful mapping |
| `StudyLocalDatabase.kt` | 57 KB | Database definition and migration history are concentrated in one file |

## 6. Findings to track — not all are immediate defects

1. **Manual dependency graph duplication:** foreground and WorkManager construct similar services separately. Extract shared graph construction behind a small tested provider without coupling workers to Activity.
2. **AI usage telemetry mapping:** foreground and WorkManager previously duplicated the same `AiUsageEvent` → `AiUsageLogEntity` mapping. The organization branch centralizes it in `data/ai/AiUsageLogMapper.kt` and adds mapping/fallback-ID tests; preserve this single mapping path.
3. **Cross-layer model ownership:** `core/PreferencesRepository.kt` consumes `data.ai` and `domain.pdf` types; `domain/intelligence/SubjectKnowledge.kt` and `domain/rag/*` consume data entities/repositories; `domain/study/StudyQuizGrader.kt` consumes quiz DTOs from `data.ai`; `ui/viewmodel/StudyAppUiState.kt` exposes data-layer entities/DTOs. These are real compile-time links, not just package naming. Extract shared contracts before attempting separate Gradle modules.
4. **Large service/renderer files:** extract by responsibility behind existing public facades; preserve APIs and behavior first.
5. **Worker integration boundary:** the Worker exists but is not the Android production AI/update route. Decide explicitly whether to integrate it or keep it as an independent service; do not leave ambiguous claims.
6. **Documentation drift:** old ScholarAI references remain in technical class names, persisted identifiers and some internal comments. These are not all user-facing branding; preserve compatibility identifiers and update comments selectively.
7. **Tracked development asset:** a roughly 15.9 MB video remains in `public/assets/aistudio` although the directory is ignored and the secrets guide describes it as a development-artifact location. No code reference was found in the source search. Confirm ownership/use before deleting it or rewriting Git history.
8. **Configuration artifact:** `firebase-blueprint.json` is not referenced by Firebase CLI configuration (`firebase.json` points to `firestore.rules`). It may still be used as an AI Studio blueprint, so verify its external use before deleting or regenerating it.
9. **Single-module build:** one Android module is simple to build but does not enforce layer boundaries. Consider feature/module extraction only after dependency mapping and test coverage are improved.
10. **CI build coverage:** PR checks currently run Android unit tests, backend/Firestore tests and a Room schema guard, but do not run `:app:assembleDebug` or Android Lint. Add build/lint validation after measuring runner time and ensuring the no-production-secrets PR build remains supported.

## 7. Recommended organization sequence

1. Establish this map and shared agent rules; fix stale docs and prevent new unintegrated files.
2. Add/strengthen architecture and integration tests for startup wiring, AI path selection, backup/restore and update security.
3. Consolidate foreground/background dependency construction while retaining worker independence.
4. Split AI transport and orchestration internals behind `StudyAiService` and `GeminiDirectRestClient` facades.
5. Split PDF viewer state/effects/annotations/navigation/overlays into focused components without changing gestures.
6. Split background task dispatch into task handlers with a stable worker entry point.
7. Audit local/cloud mappings, Firestore rules, Room migrations and stable IDs.
8. Consider Gradle feature modules only when the dependency graph is acyclic and each module has a clear owner.
9. Remove genuinely unused files/assets only after reference and history review.

Every step should be its own small PR with tests. Do not combine large moves, behavior changes, schema migrations, and deployment changes into one PR.

### Reader and material dialogs

The reading bar remains the page navigator when the file drawer is available. The reader observes visible page changes during a fling and persists pixel offsets on settle or disposal. The tutor retains up to 32 formatted history rows per conversation, language and document list. Folder names in import and move dialogs describe the destination subject. File ownership still uses the subject ID.

On RTL and LTR tablets, verify lasso contrast on light and dark trays, close ink settings above and below the tray, fling a document and reopen it, and scroll back through tutor tables. Check duplicate subject names in different folders, import and move a file, then rename the parent. Inspect the notification silhouette and the update dialog in landscape.

### Android overlay and stationery rendering

KnowraMenu.kt owns shared alert, dialog, menu and sheet styling. Dialog callers retain their own dismissal policy. Sheets use Material motion and a common grip. The short entrance transform skips low-RAM devices. Split swaps reuse the same movable panels and animate placement without tweening PDF viewport dimensions. The notebook and board thumbnails share NotebookPdfGenerator drawing rules with PDF output, with minimum stroke widths for previews only.

Device checks include light and dark template contrast, RTL and LTR pane swaps with ink and chat state preserved, split dragging, stylus input and dismissing overlays with system animation disabled.

### Reader placement and navigation motion

`PdfViewerPane` shares the live page rectangles between the pen dispatcher and `PdfObjectPlacement`. The latter owns one document-scoped draft. A page tap anchors text or previews the chosen photo. A finger hold on a photo in continuous PDF mode enters the same editor before OCR. Dragging the photo or its corner changes only the draft. Confirm uses the existing annotation add/update commands, and cancel leaves the stored object intact. Images use exact two-point bounds without pen padding. Existing JPEG payloads and the database format are unchanged. Office placement uses the Office viewport. Paged PDF modes enter continuous view for placement.

`readerEntrance` animates the active content layer. Main tabs keep saveable state and the library limits thumbnail work to two background tasks. Dock preferences describe the pen row, excluding the temporary settings panel. Check phone and split tablet layouts with RTL and LTR, reduced motion, corner resizing, and opening the palette near either screen edge.

### Knowra reader controls and in-page editing

The page capsule has independent visibility in the standard PDF reader. The pen dock only influences which edge has space. Fullscreen retains its corner controls. Image drags can start at any corner and keep the opposite anchor fixed. An inline BasicTextField takes focus at the selected page coordinate and commits through the same annotation action on Done, confirm or tapping away. Cancel discards the draft. Text renders directly on the page, including previously saved text overlays. Sticky notes keep their existing renderer.

The split divider opens on a single tap. Equal split is available in the menu. Swapping moves the existing panels without rebuilding their contents. The updater keeps version comparison and notes behind See more. Test OEM launcher masks, IME resizing and transition frame times on physical devices.

### Google Drive legacy account migration

- Google Drive authorization requests `drive.file` plus `drive.readonly` (Google consent). The latter is necessary when the old package used a different OAuth project: the narrow per-app scope alone may not expose old files. No all-Drive write scope is requested. Configure the new OAuth client/package SHA-1, enable Drive API, and add the read-only restricted scope to the consent screen; Google may require restricted-scope verification before public distribution.
- Discovery checks all known root names and paginates results. Old manifests are read-only sources, not upload destinations. Drive's authenticated email, verified Firebase Google identity, manifest email and Drive's owned-by-me metadata for the archive/index/assets must agree. Unreadable or unsupported snapshots fail closed.
- A new account with no meaningful current backup can restore its owned legacy snapshot even when an empty current manifest exists. Existing nonempty backups and deletion intent take precedence. History also exposes legacy entries for explicit restore; legacy entries cannot be renamed or deleted in that UI.
- The restorer verifies archive and assets against original SHA-256 and lengths, verifies archive UID/schema, rebinds conversation/message ownership to the current UID, remaps portable paths, and refuses missing legacy document checksums before committing Room. Existing file rollback and Room transaction protect pre-commit failures. If preferences fail after a committed restore, data remains on device and upload is paused for retry (Room and DataStore are not a single atomic store).
- New backups use the current account's writable root (or a new root), never rotate/delete the old account's manifest or archives. Keep the old app and Drive files until a new backup and device restore are verified. OAuth/Firebase project migration requires a real signed-device consent and restore smoke test; JVM tests cannot grant real Drive access.
- Restore retries are driven by immutable archive identity (ID, size, SHA-256), not by the writable destination. Duplicate equivalent manifests work; conflicting copies fail closed. Legacy restore validates the source archive first, then verifies each required asset before it is downloaded, so an unused orphan does not prevent restoring referenced study files. The settings and initial-restore dialog report preflight/download/verification errors rather than silently returning, and previously displayed legacy backups can be reviewed directly from the retry button.

- Explicit Drive recovery accepts owned folder, manifest JSON, or indexed archive ZIP links/IDs and uses the authenticated Drive API directly, without discovery by root name. The linked archive must appear in its original manifest; links never substitute for Google account ownership or checksum verification. A folder/manifest chooses the preferred nonempty snapshot; a ZIP chooses the exact archive.
