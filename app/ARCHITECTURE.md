# AI Study Companion — Architecture & Navigation Map

This document maps the actual structure of the Android project (`namespace = "com.example"`,
`applicationId = "com.aistudio.studycompanion.kxmvrt"`, Room schema v15, Jetpack Compose + Material 3).
It exists to make navigation, debugging, and incremental refactoring fast for both engineers and AI agents.

## 1. High-Level Layers

| Layer | Package Root | Responsibilities |
|---|---|---|
| **Core** | `com.example.core` | Language/strings (`AppStrings`), DataStore preferences (`PreferencesRepository`), network monitor, App Check config, local key cipher, shared formatting utilities. |
| **Data** | `com.example.data` | Room DB v15 (`data/local`), Firestore/Auth (`data/remote`), hybrid sync (`HybridStudyRepository`), backup/restore (`data/backup`), app updates (`data/update`), AI clients & payloads (`data/ai`, `data/ai/gateway`). |
| **Domain** | `com.example.domain` | Pure business rules & engines: AI helpers (`ai`), assistant orchestration (`assistant`), WorkManager background pipeline (`background`), canonical models (`core`), Phase 8 Android ecosystem (`ecosystem`, `ecosystem/widgets`), exam engine (`exam`), document intelligence (`intelligence`), language/speech (`language`), DOCX/PPTX/XLSX parsers (`office`), PDF rendering/ink/selection/ingestion (`pdf`), RAG search (`rag`), SM-2 scheduler (`study`), formatting (`text`), autonomous tutor logic (`tutor`), TTS/audio/MediaSession (`voice`). |
| **Presentation** | `com.example.ui` | Screens (`ui/screens`, `ui/screens/workspace`), modular Compose components (`ui/components/{home,materials,office,pdf,settings,solver,study,tutor}`), Phase 8 import/temp reader UI (`ui/ecosystem`), theme (`ui/theme`), and ViewModels/state (`ui/viewmodel`). |
| **Entry Point** | `com.example.MainActivity` | Edge-to-edge host, Google Sign-In, deep link & inbound intent routing, permission launchers, and top-level Compose shell. |

## 2. Key Architectural Hubs

- **State & Orchestration**: `ui/viewmodel/StudyAppViewModel.kt` exposes immutable `StateFlow` snapshots defined in `ui/viewmodel/StudyAppUiState.kt` (alongside `DocumentIntelligenceUiState.kt`).
- **AI Gateway & Validation**: `data/ai/StudyAiService.kt` routes requests across Firebase AI Logic, direct REST fallback (`GeminiDirectRestClient.kt`), and optional external providers (`ExternalAiProvidersClient.kt`). Shared exceptions, truncation/completeness validation (`AiCompletenessValidator`), and inline PDF payload models live in `data/ai/StudyAiServiceTypes.kt`.
- **Document Viewers & Engines**:
  - PDF: `domain/pdf/` (rendering, caching, extraction, ink, shapes, stylus, selection, outline/print) + `ui/components/PdfViewerPane.kt` & `ui/components/pdf/`.
  - Office: `domain/office/` (`DocxVisualParser`, `PptxVisualParser`, `OfficeDocumentModels`) + `ui/components/office/` (`DocxStyledDocumentViewer`, `PptxSlideDeckViewer`, `XlsxSpreadsheetViewer`).
- **Android Ecosystem (Phase 8)**:
  - Deep links & preferences: `domain/ecosystem/StudyDeepLinkContract.kt`, `Phase8PreferencesModels.kt`.
  - Inbound intents (`ACTION_VIEW` PDF, `ACTION_SEND`/`ACTION_SEND_MULTIPLE`): `domain/ecosystem/IncomingDocumentIntentHandler.kt` -> `ui/ecosystem/IncomingImportPreviewSheet.kt` / `TemporaryPdfReaderScreen.kt`.
  - Home Screen Widgets (5 `AppWidgetProvider`s): `domain/ecosystem/WidgetDataProvider.kt`, `StudyWidgetUpdater.kt`, `domain/ecosystem/widgets/*`, `res/layout/widget_*.xml`.
  - Notifications & WorkManager: `StudyNotificationManager.kt`, `StudyReminderWorker.kt`, `StudyNotificationActionReceiver.kt`.
  - Shortcuts & Quick Settings Tiles: `res/xml/shortcuts.xml`, `DynamicShortcutsManager.kt`, `StudySessionTileService.kt`, `QuickSolverTileService.kt`.
  - Background Professor Playback: `domain/voice/ProfessorPlaybackStateBus.kt`, `ProfessorMediaPlaybackService.kt`.

## 3. Data & Security Boundaries

- **Persistence**: Room DB remains at **v15** with no destructive migrations. Phase 8 notification/reader preferences live in DataStore (`PreferencesRepository`).
- **Secrets**: No API keys are hardcoded in `src/main`. Keys come from `BuildConfig` / Secrets panel or encrypted user-entered storage (`SecureLocalKeyCipher`).
- **External URIs**: Always read via `ContentResolver`, validated by magic bytes, and staged strictly inside `cacheDir/incoming_docs` exposed via `FileProvider`.
- **Build & CI**: Preserve `applicationId`, `namespace`, `signingConfigs`, `debug.keystore`, `google-services.json`, and `.github/workflows/`.

## 4. Recommended Future Refactoring Targets (Incremental)

These oversized files remain intentionally intact until compiler verification is available in a non-throttled build environment:
1. `ui/viewmodel/StudyAppViewModel.kt` — split feature workflows (Batched Exam, Autonomous Tutor, Knowledge Base, Study Modes, Annotations) into cohesive coordinator classes or `internal` extension files in `com.example.ui.viewmodel`.
2. `data/ai/StudyAiService.kt` — separate prompt builders, streaming transport adapters, and structured JSON parsers.
3. `ui/components/` (46 top-level files) — gradually move flat feature-specific composables into their existing `home/`, `materials/`, `pdf/`, `tutor/`, `study/`, and `settings/` subpackages.
4. `ui/components/DocumentIntelligenceUi.kt` — split `InteractiveKnowledgeMapSection`, `DocumentCoverageDashboardSection`, and `DeepTopicExplanationReaderView` into sibling files sharing `internal` JSON decoding helpers.
5. `MainActivity.kt` — extract top-level Compose shell hosts (`StudyAppShell`, `StudyAppGlobalDialogsHost`, `ActiveSubjectWorkspaceHost`) into `ui/app/`.
