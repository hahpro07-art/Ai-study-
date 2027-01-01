# KNOWRA — Android Architecture & Navigation Map

This document maps the actual structure of the Android project (`namespace = "com.example"`,
`applicationId = "com.knowra.app"`, Room schema v15, Jetpack Compose + Material 3).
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

### Tutor evidence and generation policy

The reader restores a selected document before committing its ID and the tutor/topic scope together. Explicit all-files mode keeps the current reader. The tutor captures the scope at send time and filters history by conversation ID. Its chat requests use local evidence, a student photo, or compact page snapshots. Whole-document tasks have a separate attachment policy.

Study text and OCR use Gemini 3.1 Flash-Lite. Dense indexing, difficult OCR retries and deep teaching can use 3.5 Flash-Lite with a 3.1 fallback. Discovery cannot extend the allowed list. Old enum values remain readable for backups and telemetry. Speech and image generation have independent transports. PlanPreview is still observational.

Tablet checks in RTL and LTR should switch between two same-named documents on different pages in Tutor and Topics, verify the reader restores each position, then select all files and verify the reader stays open. Check scanned page 12 while page 1 is visible.

The checkout catalog offers knowra_plus and knowra_pro_ai only. The other two legacy Play IDs remain eligible for restoration. ProUsage is an account-scoped device estimate starting when PlanMeter sees an active Pro account with a Play expiration. It values successful Firebase study events using standard Gemini API rates in nano-USD, excluding direct REST keys and locally reused results. The base is USD 3.60 per monthly period, progressively released at USD 0.03 per six-hour slot, USD 0.12 per day and USD 0.84 per week, capped at the base. Any remaining scheduled base becomes available in the final six-hour slot. Up to 35% of unused base carries for one period when the previous cycle was observed from day one. The previous bonus is spent first. Expiry-based UTC boundaries are approximate around plan changes and grace periods. The meter does not enforce billing, reconcile multiple devices or capture events before tracking starts. A trusted generation endpoint must own reservations and settlement before using these estimates for enforcement.

### Optional hosted metering and local data

With KNOWRA_METERED_STUDY enabled, MeteredStudy sends project-funded generation to knowraStudy. The callable verifies Auth, App Check and server-owned planAccounts, reserves token budget in a transaction, and settles from usage metadata. studyMeters and its operation receipts are admin-only. The server releases unused six-hour, daily and weekly capacity within the same monthly period. A bonus from the preceding base balance expires after one period. See docs/PLAY_SUBSCRIPTIONS.md for rollout limitations.

Imports start with local extraction. The user starts topic generation explicitly. New tutor conversations and study outputs stay in Room instead of being mirrored to Firestore. Legacy reads, metadata, explicit Drive backup and AI requests are separate paths. The library credential prompt protects card actions only. It does not encrypt the file. Replacement history keeps three local PDF originals, independent of Drive snapshots. On-change backup batches edits for ten minutes from the first pending change, subject to WorkManager and network constraints. Legacy exit and periodic triggers are ignored in this mode. Pending revisions and queue slots survive restarts. Explicit daily, weekly and manual modes remain available.

Drive discovery on a fresh install offers a per-account review without applying rows. File names require an explicit preview of verified metadata. Leaving the review keeps uploads paused until a successful restore or verified absence of snapshots. Reopen it from backup settings. An initialized installation uses local data even if a binary is missing. Legacy snapshot discovery and on-demand file recovery remain for compatibility.

For manual regression testing, export a conversation longer than the visible page and check the first and last messages. Try an empty topic list, sort only, explain missing topics, reopen a cached lesson and export a single topic. Check popup settings and persisted toolbar visibility on phones and tablets. Replace a PDF four times, recover an older copy without overwriting the active document, then check card authentication, cover, delete and restore behavior.

### Library and tablet interactions

The library filters its current subject or semester by reading timestamps observed from Room. It never opens a document automatically. Undo appears after the moved document is observed in trash, and restores only that item. Permanent deletion has no undo. The command menu uses existing creation and navigation callbacks. Processing displays the current owner's background jobs and routes retries and cancellations to the existing coordinator.

Test in both layout directions on a tablet. Filter commands, open processing, retry a failed task, switch accounts and check job isolation. Move a document to trash, undo and verify its annotations. Switch files while zoomed and check that the preview and tile match the new page. Check soft keyboard visibility during language searches and verify page selection with the dock near both edges.

### Study experience refresh — phase one

The library button, compact navigation and reader dock now open the same settings dialog without replacing the current screen. Preferences, authentication and backup handlers remain unchanged. The study UI does not display stored provider/model metadata; subscriptions retain provider-specific key information. Internal telemetry and persisted model metadata remain compatible with existing records.

Exam generation uses the existing persistent worker for all question counts. The active UI reads accepted, deduplicated question counts from the saved exam, with a determinate progress indicator and a non-blocking coverage advisory. An active exam is not editable while its worker writes questions; once generation finishes, the available questions are immediately usable, including partial exams. Reopening an exam attaches to its existing task by its unique scope key. The tutor clears its response state after local persistence, before optional activity bookkeeping. No Room, backup or signing identifier changes are involved.

Manual device checks still needed: open and close settings from the library and from the PDF reader in tablet RTL and LTR; generate a short quiz, a 50-question quiz and a short-source partial quiz; leave and reopen a running quiz; verify the tutor finishes its spinner after the answer, including an interrupted request. Verify older saved exams and lessons still open. Further reader, pen and media features are separate implementation slices.

### Floating study workspace

`SubjectWorkspaceScreen` keeps the continuous document reader mounted beneath a non-modal
`FloatingStudyWindow`. The existing Tutor, Topics and Exams destinations share one window
with a drag grip, top pin, maximize/restore, edge bubble and two resize handles. Window
geometry is clamped in physical screen coordinates and retained through saveable state;
tab-local saveable state survives minimizing or switching tabs. The exam creation/session
screen is embedded in the Exams destination, while the standalone dialog remains available
to its other host. Legacy split preferences remain readable; no stored schema or backup
format changes. Actual stylus/reader coexistence, keyboard resizing and orientation behavior
still require a physical-device check.

The floating header also offers a local elapsed-study timer using the monotonic clock.
Timer state survives minimization and pause/resume does not depend on UI tick counts.
The reader's existing image placement accepts either a gallery document or a full-resolution
camera capture through the existing FileProvider and camera permission; temporary captures are
removed after processing. Camera capture needs an on-device permission/rotation test.


### Reader interaction and docking

A new subject opens with the study assistant minimized. The header pin now creates a
real split with its closest physical edge, using the existing floating width/height to
choose the split fraction. The adjacent PDF region is independent of the study region;
dragging the divider resizes both, minimizing restores the whole reader, and unpinning
restores prior floating geometry. Square windows use the nearest edge and extend along
the other axis to avoid an unusable L-shaped reader. No second document split is introduced.
The same reader stays mounted and uses its existing reading-anchor lock during resizing.

The continuous reader and single-page preview use neutral, edge-to-edge page backgrounds.
The drawing engine offers optional draw-and-hold recognition (480 ms of stationary pen
input) for ordinary pens; fast releases remain freehand. Display-only motion prediction
never modifies the saved stroke. The ruler preview shows angle and page-relative length,
not calibrated physical units. Brush pen is available in the pen-style picker; cube,
cylinder and cone are two-dimensional wireframe ink presets. The engineering, isometric
and wide-ruled templates share the existing notebook PDF generator and preview.

Bookmarks are non-rendering markers in the existing annotation storage (no schema change);
clearing ink retains bookmarks. Visibility switches filter four annotation categories
without deleting them; full document export includes all ink. The reader file tab bar
uses existing document selection and device-credential gating for locked library files.
This lock is a navigation gate, not file encryption. Manual tablet tests: hold a shape
with a stylus, pan/write during floating mode, switch RTL/LTR, dock at all four edges,
resize/restore, verify bookmarked pages after reopening and verify hidden ink survives
erase, export and layer toggles. Standalone rotatable ruler, physical 3D objects and
custom user-created layers remain outside this slice.

### Extended reader tools

The page menu appends a real template page to the current PDF using PDFBox and the
existing notebook generator. A new managed revision is saved before a conditional Room
transaction updates the file and adds the new page; earlier page identities, extracted
text and annotation anchors remain unchanged. The previous PDF is kept in existing
version history. Expanding a page instead creates a separate PDF copy with visible
annotations flattened, preserving editable notes and citations in the original; bookmarks
and media metadata are not copied. It is not an in-place geometry migration.

The interactive ruler provides independent drag and rotation handles, zoom-aware
document measurement, and optional edge snapping for ordinary pen strokes. User-created
ink layers use non-rendering descriptors in the existing annotation table; a backward-
compatible optional fifth element of the first stroke point stores the layer ID.
Moving selected ink and undo/redo replace annotation rows transactionally. Layer names
and membership are backed up; active layer and hidden-layer selection are reader UI state.
Bookmark, layer and media markers survive clearing ink and are skipped by rendering.

Page media attaches local audio recordings and selected videos to a page, using the
existing app attachment directory included in backup. Files are bounded in size, recordings
are bounded in duration, and playback uses Android platform APIs. No transcription is
performed. Media plays within the app, not as embedded multimedia in exported PDF.
Removing a media marker retains its file for undo; permanent document deletion purges
the document's media directory. Library copy, restore, export and unlock operations check
device credentials for locked documents; this remains a UI gate, not encryption.

Manual Android device validation remains necessary for microphone permission and background
recording, video decoding, camera, stylus/rotation and page reflow, RTL/LTR controls,
restoring a backup with media and custom layers, and restoring a prior PDF revision.

Hold recognition reads a single monotonic JVM clock for stroke start, movement,
preview and commit, so ordinary taps do not depend on an Android framework
clock stub. The existing exact-dot/optimistic reconciliation regression test
continues to exercise the default production timing path; draw-and-hold tests
inject timestamps to verify the unchanged hold threshold deterministically.

### Reader window docking and copy
The assistant grip supports a normal floating drag and a long-press side preview. Only release after a hold commits the proposed physical left/right dock. The reader is not remeasured during the preview; the same reader and conversation stay composed. The initial split is 70% reader / 30% assistant of the space excluding the divider (8dp). Divider adjustment keeps the reader at least 60%. Pull the docked grip inward at least 24dp to detach it into the reader. Compact screens preserve side docking; expand/minimize remain available. Accessible grip actions allow left/right docking and undocking without a gesture.

The quick-tool strip uses distinct capture, dock customization and pen-gesture icons with visible labels. The gesture dialog reuses the existing stylus settings owner in gesture-only mode; resetting it leaves general pen/ink preferences intact. Settings retains the complete pen configuration. New reader actions use the existing app-language selection in all 30 locales. The centralized Arabic and English StudyStrings were reviewed for concise action wording and accurate local/offline behavior; existing other locale catalog rows remain compatible. No identifiers, backup keys, or document data change. On a real RTL/LTR tablet and a phone, verify hold/preview/release on both sides, cancel without docking, inward detach, window resize, keyboard opening, reader position and ink, and quick tools with any hidden tools.

PDF reading defaults to a fit-width scale of 1.0, allows zoom out to 0.65 with centered matching reader background, and resets to fit width. Native text selection uses the logical Arabic word from PDFBox separately from glyph bounds; mixed-direction runs retain their reading order. The AI grip supports left/right docking with a default 70/30 split and a pull-inward gesture to detach.

Reader regression checks: pinch across fit-width and reset on a later page, verify the focal point and horizontal edges. In both tablet directions, dock and resize with a zoomed page and verify both panes clip their own contents. Launch an exam and confirm its dialog closes back to the same workspace. Quick tools open application settings; the pen gesture editor is available through settings. Native Arabic selection uses individual letter coordinates when available. For PDFs with ambiguous text mappings, reverse Arabic letter clusters from the selection bar before copying or sending to the tutor.

The solver retains the session and existing history data. At 840dp and wider its searchable history is alongside the solution; smaller windows use a history dialog. Verify gallery/camera permissions, symbol insertion at the text cursor, step disclosure and restored history on device.

Reader ink controls use PenToolSettings for tool-specific stabilization, prediction and laser style. HandwritingToolSettings owns shared alignment. Linked video metadata uses the existing page media marker and never resolves as a local file. Verify RTL/LTR tablet layouts, actual stylus pressure and eraser hover, microphone lifecycle and embedded playback on hardware.

### Reader tools and in-document insertion

The dock reports its window bounds to one popup position provider; pen settings, ink correction, layers, page creation, images and customization follow the dock. Recordings use a physical right-side panel regardless of layout direction. Text search remains a separate dialog. Sticky-note editing uses a paper-colored editor on the page and persists the existing annotation format, with no title field. The pen release setting is stored independently of draw-and-hold; recognition uses bounded raw samples before stabilization and avoids small letter-sized strokes. Short Arabic selections use the direction evidence from the surrounding line.

Adding a blank PDF page now inserts before or after the current page; spread left/right map to reading order. PDFBox writes a new binary and keeps the donor alive through save. In one Room transaction, existing pages, chunks, ink, bookmarks, reading positions, page-anchored indexes and structured citation page lists shift while custom layer definitions remain document-level. Historical free-text AI answers may retain the original printed page numbers. Existing backup and annotation formats remain compatible. On-device validation is required for drag, tablet/phone sizing, recognizer behavior, and playback because public video hosts can independently restrict embedding. Titles are fetched from public metadata with a bounded request, and a source link remains accessible when playback is restricted.

### Reader revision history

PdfAnnotationRepository serializes ink edits and PDF insertions in one per-file undo sequence. StudyLocalDao switches the binary and remaps page references in a transaction. Undo checks the inserted page hash and refuses to discard unexpected annotations. Both revisions must remain available. History is session-only. The viewer keys transient ink and placement by revision. Plain text formatting uses an optional knowra_text_v1 title marker and defaults to regular text for legacy notes.

Check Arabic and English tablet layouts with the keyboard open. Insert before and after marked pages, undo and redo across ink edits, then reopen and export. Verify dock resize in split screen, pinned layers, sticky notes near both edges and microphone controls above system navigation.

The page navigator exposes editing, moving to a final one-based position and confirmed deletion. A null destination means deletion. DocumentImport verifies the expected revision before creating a new file. StudyLocalDao moves page-scoped data in one transaction and retains the detached rows for session undo. Layer definitions stay document-wide. Contiguous course ranges cover the remapped endpoints and may include intervening pages.

### Academic prose and PDF exports
Teacher and topic prompts retain explicit file/page evidence in stored Markdown for source navigation.
AcademicResponseFormatter separates marked external context from course prose. StudyTextPdf uses
AcademicCitation to render compact numbered in-text references and one deduplicated reference list at
the end of the selected export; the stored text and source anchors remain unchanged. The parser
also accepts older quoted citations that lack a page label. On-device Arabic/English mixed-script
PDF layout still needs visual validation on a tablet.
