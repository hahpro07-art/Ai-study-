# KNOWRA — Android Architecture & Navigation Map

This document maps the actual structure of the Android project (`namespace = "com.example"`,
`applicationId = "com.aistudio.studycompanion.kxmvrt"`, Room schema v15, Jetpack Compose + Material 3).
It exists to make navigation, debugging, and incremental refactoring fast for engineers and AI agents. See the [repository-wide runtime map](../docs/PROJECT_MAP.md) and [shared agent rules](../AGENTS.md).

## 1. High-Level Layers

| Layer | Package Root | Responsibilities |
|---|---|---|
| **Core** | `com.example.core` | Language/strings (`AppStrings`), DataStore preferences (`PreferencesRepository`), network monitor, App Check config, local key cipher, release-safe logging (`AppLogger`), WIP isolation toggles (`FeatureFlags`), shared formatting utilities. |
| **Data** | `com.example.data` | Room DB v15 (`data/local`), Firestore/Auth (`data/remote`), hybrid sync (`HybridStudyRepository`), backup/restore (`data/backup`), fail-closed release app updates (`data/update`), AI clients, pipeline helpers & payloads (`data/ai`). |
| **Domain** | `com.example.domain` | Business rules and Android-dependent engines: AI helpers (`ai`), assistant orchestration (`assistant`), WorkManager background pipeline (`background`), canonical models (`core`), Phase 8 Android ecosystem (`ecosystem`, `ecosystem/widgets`), exam engine (`exam`), document intelligence (`intelligence`), language/speech (`language`), hardened DOCX/PPTX/XLSX parsers (`office`), PDF rendering/ink/selection/ingestion (`pdf`), RAG search (`rag`), SM-2 scheduler (`study`), formatting (`text`), autonomous tutor logic (`tutor`), TTS/audio/MediaSession (`voice`). |
| **Presentation** | `com.example.ui` | Screens (`ui/screens`, `ui/screens/workspace`), modular Compose components (`ui/components/{home,materials,office,pdf,settings,solver,study,tutor}`), first-run onboarding (`KnowraOnboardingDialog`), Phase 8 import/temp reader UI (`ui/ecosystem`), theme (`ui/theme`), ViewModels/state/domain coordinators (`ui/viewmodel`). |
| **Entry Point** | `com.example.MainActivity` | Edge-to-edge host, App Check initialization, Google Sign-In, deep link and inbound intent routing, permission launchers, OEM stylus input, and top-level Compose shell. |

> **Boundary note:** These are package-level responsibility boundaries inside one Gradle module, not independently enforced Gradle modules. Existing cross-layer imports among `core`, `data`, and `domain` remain; see [docs/PROJECT_MAP.md](../docs/PROJECT_MAP.md) before moving a type or introducing a new dependency.

## 2. Key Architectural Hubs

- **State & Orchestration**: `ui/viewmodel/StudyAppViewModel.kt` exposes immutable `StateFlow` snapshots defined in `ui/viewmodel/StudyAppUiState.kt` (alongside `DocumentIntelligenceUiState.kt`). `KnowraDomainCoordinators.kt` currently scopes library files and resolves unfiled PDFs. The ViewModel owns one internal StudySession and delegates commands to feature functions in ui/viewmodel. The session owns the jobs and shared state. ReaderActions, DocumentImport, InteractiveExams, TutorConversations and KnowledgeTeaching implement their respective workflows.
- **AI requests**: `data/ai/StudyAiService.kt` uses Gemini REST with a user key or Firebase AI Logic. StudyMaterialRequests, DocumentTeachingRequests and PageVisionRequests share the service transport and StudyResponseSchemas. The gateway client lives only under `src/test`; the separately deployed Worker is not wired into the Android production request path. Android's production provider catalog is Gemini-only.
- **Course material** — `domain/intelligence/SubjectKnowledge.kt` reads active chunks, extracted blocks and OCR text with document and page anchors. `ui/viewmodel/DocumentIntelligenceFlows.kt` combines Room observations, language preferences, and teaching progress.
- **Quizzes** — `data/ai/QuizBatchCollector.kt` requests up to ten questions at a time, excludes prior stems and limits retries. Fresh and cached JSON use `data/ai/QuizModels.kt`. Practice and timed exams share `domain/study/StudyQuizGrader.kt`. Foreground and background batches share `domain/exam/ExamQuestionMapper.kt` and `BatchedInteractiveExamEngine.kt`.
- **Rendering**: `domain/text/MathExpressionParser.kt` produces math nodes consumed by Compose and text formatting. `domain/pdf/PdfNoteRenderer.kt` draws notes for both the viewer and PDF export. Avoid importing UI implementation classes into core, data or domain.
- **WIP Isolation**: Experimental **3D Explanation Mode** (`StudyMode.EXPLAIN_3D`) and **Autonomous Classroom** (`StudyMode.WHITEBOARD`) remain in the source tree but are hard-disabled by default. `FeatureFlags` currently exposes only an internal test reset; there is no production Settings toggle. Do not describe these experiments as user-enabled.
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

## 4. Where to make changes

For repository-wide wiring, ownership, actual runtime paths, known hotspots and the staged refactoring sequence, use [docs/PROJECT_MAP.md](../docs/PROJECT_MAP.md).

- Interface and academic language types belong in core/AcademicLanguagePreferences.kt. Save the three academic options together through PreferencesRepository.setAcademicLanguageConfig.
- The knowledge map, coverage dashboard and explanation reader are sibling components. StudyWorkspaceHosts in ui/app connects global dialogs and the active workspace to the ViewModel.
- Gateway routing, authentication and updates live in `gateway/cloudflare-worker/`. This is a separate deployment; it is not currently the Android production AI or update transport.
- Keep shared state in StudySession private when possible. Add feature logic alongside related commands and expose only actions and read-only state needed by screens through StudyAppViewModel.

### PDF selection and topic explanations

The selection layer uses physical top-left page coordinates for highlights, handle positions and pointer hits. Word direction determines the selected edge. Verify dragging across lines at different zoom levels with both Arabic and English tablet interfaces, including a second finger and stylus input.

DocumentTeachingRequests shares topicTeachingStyle between the initial topic lesson and missing-page recovery. Existing explanations remain stored until the student requests a new version.

Topic sections may include a short cited recap in their Markdown. TopicPractice separates the optional final question from the prose before page recovery. Only a valid question referencing a completed page is retained in the optional practiceLine field of sectionsJson. The reader reuses InteractivePracticeMcqCard after the last block of the section. Legacy lessons without the field render unchanged. Verify the collapsed question, submission and retry in both tablet layout directions.

### Page questions and topic comparisons

SmartTeacherEngine supplies the short page label used by both page actions. TutorConversations keeps page evidence scoped to the active file and page, separate from the saved request. Explicit text-selection questions retain their quoted snippets. AcademicResponseFormatter filters stock opening phrases in teaching replies.

The topic reader omits the three detail and progress items when computing list positions. Inline citations and manual reading anchors remain available. Standalone comparison tables in topic lessons use FormattedAcademicBody. Other text keeps the bilingual renderer. On a tablet, verify both language directions, a saved reading position, an in-text source jump and horizontal scrolling on a narrow split screen.

### Pen dock and topic management

The resize dot stays on the physical right of the pen toolbar. Resize starts from the measured width and respects the viewport and minimum width in the current density. A tap minimizes. The minimized dock permits page navigation controls during page changes. Verify dragging, minimizing, scrolling, fullscreen and page selection on a tablet in RTL and LTR.

The document summary is available beside file selection. New lessons omit the related-topics appendix. The reader also skips the generated closing section in older versions. TopicRemoval distinguishes deleting a saved explanation from deleting an index entry and its explanations. The latter promotes child nodes. Both preserve the source file and its summary. A signed-in deletion checks the remote record before applying the local Room transaction. A future explicit index rebuild can extract a removed topic from the document again.

### Reader navigation and topic groups

The PDF overlay keeps page controls opposite the expanded pen dock. A cached next lesson can be opened independently of the active batch job. The bilingual reader renders topic tables through AcademicResponseFormatter and keeps raw page links interactive.

TopicGrouping creates one main topic in the current file map. Existing IDs and evidence remain on descendants so subtree retrieval can produce one lesson and PDF export while individual lessons remain available. Grouping edits the current index only. A full index rebuild can replace manual groups. No schema change is required.
