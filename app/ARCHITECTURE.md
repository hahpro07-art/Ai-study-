# AI Study Companion — Architecture & Navigation Map

This document maps the actual structure of the Android project (`namespace = "com.example"`,
`applicationId = "com.aistudio.studycompanion.kxmvrt"`, Room schema v15, Jetpack Compose + Material 3).
It exists to make navigation, debugging, and incremental refactoring fast for both engineers and AI agents.

## 1. High-Level Layers

| Layer | Package Root | Responsibilities |
|---|---|---|
| **Core** | `com.example.core` | Language/strings (`AppStrings`), DataStore preferences (`PreferencesRepository`), network monitor, App Check config, local key cipher, release-safe logging (`AppLogger`), WIP isolation toggles (`FeatureFlags`), shared formatting utilities. |
| **Data** | `com.example.data` | Room DB v15 (`data/local`), Firestore/Auth (`data/remote`), hybrid sync (`HybridStudyRepository`), backup/restore (`data/backup`), fail-closed release app updates (`data/update`), AI clients, pipeline helpers & payloads (`data/ai`). |
| **Domain** | `com.example.domain` | Business rules and Android-dependent engines: AI helpers (`ai`), assistant orchestration (`assistant`), WorkManager background pipeline (`background`), canonical models (`core`), Phase 8 Android ecosystem (`ecosystem`, `ecosystem/widgets`), exam engine (`exam`), document intelligence (`intelligence`), language/speech (`language`), hardened DOCX/PPTX/XLSX parsers (`office`), PDF rendering/ink/selection/ingestion (`pdf`), RAG search (`rag`), SM-2 scheduler (`study`), formatting (`text`), autonomous tutor logic (`tutor`), TTS/audio/MediaSession (`voice`). |
| **Presentation** | `com.example.ui` | Screens (`ui/screens`, `ui/screens/workspace`), modular Compose components (`ui/components/{home,materials,office,pdf,settings,solver,study,tutor}`), first-run onboarding (`KnowraOnboardingDialog`), Phase 8 import/temp reader UI (`ui/ecosystem`), theme (`ui/theme`), ViewModels/state/domain coordinators (`ui/viewmodel`). |
| **Entry Point** | `com.example.MainActivity` | Edge-to-edge host, `FeatureFlags.init`, App Check init, Google Sign-In, deep link & inbound intent routing, permission launchers, and top-level Compose shell. |

## 2. Key Architectural Hubs

- **State & Orchestration**: `ui/viewmodel/StudyAppViewModel.kt` exposes immutable `StateFlow` snapshots defined in `ui/viewmodel/StudyAppUiState.kt` (alongside `DocumentIntelligenceUiState.kt`). `KnowraDomainCoordinators.kt` currently scopes library files and resolves unfiled PDFs. Most feature orchestration remains in the ViewModel.
- **AI requests**: `data/ai/StudyAiService.kt` uses Gemini REST with a user key or Firebase AI Logic. The legacy gateway client lives only under `src/test`. The Worker supports other providers for clients that opt in. Android selects Gemini only.
- **Course material** — `domain/intelligence/SubjectKnowledge.kt` reads active chunks, extracted blocks and OCR text with document and page anchors. `ui/viewmodel/DocumentIntelligenceFlows.kt` combines Room observations, language preferences, and teaching progress.
- **Quizzes** — `data/ai/QuizBatchCollector.kt` requests up to ten questions at a time, excludes prior stems and limits retries. Fresh and cached JSON use `data/ai/QuizModels.kt`. Practice and timed exams share `domain/study/StudyQuizGrader.kt`. Foreground and background batches share `domain/exam/ExamQuestionMapper.kt` and `BatchedInteractiveExamEngine.kt`.
- **Rendering**: `domain/text/MathExpressionParser.kt` produces math nodes consumed by Compose and text formatting. `domain/pdf/PdfNoteRenderer.kt` draws notes for both the viewer and PDF export. Avoid importing UI implementation classes into core, data or domain.
- **WIP Isolation**: Experimental **3D Explanation Mode** (`StudyMode.EXPLAIN_3D`) and **Autonomous Classroom** (`StudyMode.WHITEBOARD`) remain intact on disk but are gated behind `com.example.core.FeatureFlags` (default `false`; toggleable only in `BuildConfig.DEBUG` builds via Settings).
- **Document Viewers & Engines**:
  - PDF: `domain/pdf/` (rendering, caching, extraction, ink, shapes, stylus, selection, outline/print) + `ui/components/PdfViewerPane.kt` (density-scaled RTL/LTR-safe pen dock drag & top grip) & `ui/components/pdf/`.
  - Office: `domain/office/` (`DocxVisualParser`, `PptxVisualParser`, `XlsxVisualParser`, `OfficeDocumentModels`) with zip-bomb byte caps and case-insensitive entry lookup + `ui/components/office/` (`OfficeDocumentViewer`, `OfficeWpsWebView`, `DocxStyledDocumentViewer`, `PptxSlideDeckViewer`, `XlsxSpreadsheetViewer`).
- **Android Ecosystem (Phase 8)**:
  - Deep links & preferences: `domain/ecosystem/StudyDeepLinkContract.kt`, `Phase8PreferencesModels.kt`.
  - Inbound intents (`ACTION_VIEW` PDF, `ACTION_SEND`/`ACTION_SEND_MULTIPLE`): `domain/ecosystem/IncomingDocumentIntentHandler.kt` -> `ui/ecosystem/IncomingImportPreviewSheet.kt` / `TemporaryPdfReaderScreen.kt`.
  - Home Screen Widgets (5 `AppWidgetProvider`s): `domain/ecosystem/WidgetDataProvider.kt`, `StudyWidgetUpdater.kt`, `domain/ecosystem/widgets/*`, `res/layout/widget_*.xml`.
  - Notifications & WorkManager: `StudyNotificationManager.kt`, `StudyReminderWorker.kt`, `StudyNotificationActionReceiver.kt`.
  - Shortcuts & Quick Settings Tiles: `res/xml/shortcuts.xml`, `DynamicShortcutsManager.kt`, `StudySessionTileService.kt`, `QuickSolverTileService.kt`.
  - Background Professor Playback: `domain/voice/ProfessorPlaybackStateBus.kt`, `ProfessorMediaPlaybackService.kt`.

## 3. Data & Security Boundaries

- **Persistence**: Room DB remains at **v15** (`schemas/.../15.json`, non-destructive `MIGRATION_14_15`). `firestore.rules` stays aligned with `StudyCloudRepository` (including `AUTONOMOUS_SYLLABUS` and `EXAM` activity types). Phase 8 preferences live in DataStore (`PreferencesRepository`).
- **Secrets & Logging**: No API keys are hardcoded in `src/main`. `AppLogger` suppresses verbose logs in release and redacts API keys, bearer/OAuth tokens, and email addresses. See [configuration](../docs/SECRETS_SETUP.md) for local, CI, and Worker secret management.
- **Cloudflare Worker Gateway (`gateway/cloudflare-worker/`)**: Enforces fail-closed auth (`UPDATE_CLIENT_TOKEN` / `GATEWAY_CLIENT_TOKEN` or Firebase RS256 JWT verification via Google JWKS), constant-time token comparison, Drive `fileId` IDOR allowlisting, sliding-window rate limits, 256 KB body caps, real upstream SSE streaming, and HTTP Range `206` forwarding. Tested via `node --test gateway/cloudflare-worker/worker.test.mjs`.
- **WebView Security**: `OfficeWpsWebView` disables window-open & file/universal access, restricts URL schemes to `http`/`https`/`mailto`, enables Safe Browsing, and guards `onRenderProcessGone`. `WebGL3DViewport` serves its bundled HTML over virtual HTTPS (`https://appassets.androidplatform.net/...`) via `shouldInterceptRequest`, blocks external traffic, and guards renderer crashes.
- **Release Auto-Updates**: Android uses HTTPS or Drive directly. `ApkSecurityVerifier` + `AppUpdateManager` fail closed in Release builds (`!BuildConfig.DEBUG`) when `UPDATE_SIGNING_PUBLIC_KEY_BASE64` is missing or the installed signing certificate cannot be read.
- **External URIs**: Always read via `ContentResolver`, validated by magic bytes, and staged strictly inside `cacheDir/incoming_docs` exposed via `FileProvider`.
- **Build & CI**: Preserve `applicationId`, `namespace`, `signingConfigs`, `debug.keystore`, local `app/google-services.json`, and `.github/workflows/`.

## 4. Recommended Future Refactoring Targets (Incremental)

1. `ui/viewmodel/StudyAppViewModel.kt` — continue migrating feature workflows (Batched Exam, Autonomous Tutor, Knowledge Base, Study Modes, Annotations) into feature-specific coordinators with dedicated state and lifecycle tests.
2. `data/ai/StudyAiService.kt` — route additional prompt-building, response-parsing, and transport decisions through `AiPipelineHelpers.kt`.
3. `ui/components/` — gradually move flat feature-specific composables into their existing `home/`, `materials/`, `pdf/`, `tutor/`, `study/`, and `settings/` subpackages.
4. `ui/components/DocumentIntelligenceUi.kt` — split `InteractiveKnowledgeMapSection`, `DocumentCoverageDashboardSection`, and `DeepTopicExplanationReaderView` into sibling files sharing `internal` JSON decoding helpers.
5. `MainActivity.kt` — extract remaining top-level Compose shell hosts (`StudyAppShell`, `ActiveSubjectWorkspaceHost`) into `ui/app/`.
6. Evaluate `android:largeHeap="true"` in `AndroidManifest.xml` using real-device memory profiling on large PDFs/PPTX before considering removal.
