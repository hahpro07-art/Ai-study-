# ScholarAI — Comprehensive Project Audit Report (Phase 3 Deliverable)

## A. Existing Architecture
- **Platform & Framework**: Native Android application written in **Kotlin (2.4.21)** with **Jetpack Compose (BOM 2024.09.00)** and Android Gradle Plugin (AGP 9.1.1), `minSdk = 24`, `targetSdk = 36`.
- **Architecture Pattern**: Clean Architecture / MVVM (`com.example.ui`, `com.example.domain`, `com.example.data`, `com.example.core`).
- **Entry Point**: `com.example.MainActivity` (declared in `app/src/main/AndroidManifest.xml`), which hosts `StudyCompanionApp` and `StudyAppViewModel`.
- **State & Storage**:
  - **Local Database**: AndroidX Room (`StudyLocalDatabase`, `study_local_db`) storing subjects, PDF metadata, annotations, extracted page blocks (`DocumentPageBlockEntity`), hierarchical knowledge map nodes (`KnowledgeTopicNodeEntity`), and cached topic teaching lessons (`TopicTeachingCacheEntity`).
  - **Preferences**: Jetpack DataStore (`AppPreferences`).
  - **Cloud Backend & Authentication**: Firebase Authentication (Google Sign-In via Jetpack Credential Manager `AuthHelper.kt`) and Firebase Firestore (`StudyCloudRepository.kt`) orchestrated by `HybridStudyRepository.kt`.

## B. Existing AI Workflow
- **Primary AI Provider**: Google Gemini accessed via:
  1. **Firebase AI Logic SDK** (`com.google.firebase:firebase-ai`, `Firebase.ai(backend = GenerativeBackend.googleAI())`) protected by Firebase App Check.
  2. **Optional Direct Gemini REST Client** (`GeminiDirectRestClient.kt`) when a user explicitly configures a custom API key in settings.
- **Primary AI Call Sites**:
  - `com.example.data.ai.StudyAiService.kt` — Core academic generation service (Knowledge Base generation, Deep Topic Teaching sections, Study Modes, Flashcards, Quizzes, Mind Maps, Vision OCR page extraction, and Knowledge Map batch indexing).
  - `com.example.data.ai.AutonomousTutorAiClient.kt` — Interactive AI Tutor, Smartboard lesson steps, and 3D/Motion explainer generation.
  - `com.example.domain.intelligence.DocumentIntelligenceEngine.kt` — Batched Knowledge Map indexing and cross-link synthesis.
  - `com.example.domain.intelligence.DeepTopicTeachingEngine.kt` — Multi-stage university-level topic teaching and page explanation.
- **Environment Variables**: Managed via the Secrets Gradle Plugin (`.env` / `.env.example`). Currently `.env.example` contains only a comment explaining that Firebase AI Logic uses App Check without requiring a hardcoded `GEMINI_API_KEY`.

## C. Existing PDF & Document Workflow
- **Extraction**:
  - `NativePdfTextExtractor.kt` & `DocumentStructureExtractor.kt` use **PDFBox-Android (`com.tom-roush:pdfbox-android:2.0.27.0`)** and Android's native `PdfRenderer` (`PdfPageRenderer.kt`) to extract text blocks, coordinates, headings, definitions, equations, and tables page-by-page.
  - `PageExtractionQualityEvaluator.kt` evaluates each page (`COMPLETED`, `NEEDS_OCR`, `OCR_PENDING`) and routes scanned/image-heavy pages to Gemini Vision OCR when requested.
  - `MultiFormatDocumentExtractor.kt` adds support for EPUB/XHTML, DOCX, and TXT using `org.apache.commons:commons-compress:1.27.1`.
- **Indexing & Retrieval**:
  - `RagRetriever.kt` and `PdfSourceNavigator.kt` perform chunk retrieval and map inline citations (`[fileName - صفحة X | "quote"]`) to normalized PDF bounding boxes (`PdfSourceAnchor`).

## D. Existing Dependencies (`gradle/libs.versions.toml` & `app/build.gradle.kts`)
- **Active Dependencies**:
  - Jetpack Compose UI, Material 3, Material Icons Extended, Lifecycle ViewModel Compose, Activity Compose, DataStore Preferences.
  - Room Runtime & KTX (`2.7.0`) with KSP compiler.
  - Firebase BOM (`35.1.0`): `firebase-ai`, `firebase-firestore`, `firebase-auth`, `firebase-appcheck-recaptcha`, `firebase-appcheck-debug`.
  - Google Identity & Credential Manager (`1.5.0`).
  - Kotlin Coroutines Core & Android (`1.10.2`).
  - Sherpa-ONNX (`2.0.3` AAR) for offline neural speech/TTS.
  - Apache Commons Compress (`1.27.1`).
  - PDFBox-Android (`2.0.27.0`).
  - Testing: JUnit (`4.13.2`), AndroidX Test, Kotlinx Coroutines Test, Robolectric (`4.16.1`).
- **Dependency Isolation Assessment**:
  - Because `java.net.HttpURLConnection`, `org.json.JSONObject`/`JSONArray`, `com.tom-roush.pdfbox`, Kotlin Coroutines, and Jetpack Compose are **already compiled and available** in the project, the entire Experimental AI Engine can be built with **ZERO changes to `app/build.gradle.kts` or `gradle/libs.versions.toml`**.

## E. Potential Integration Conflicts & Resolutions
1. **Language & Runtime Adaptation**:
   - The specification template shows illustrative TypeScript (`.ts`) filenames, while noting: *"Adapt filenames and extensions to the actual project's language and architecture."*
   - Since ScholarAI is a native **Kotlin / Jetpack Compose Android application**, we implement the executable engine in Kotlin under an isolated package `com.example.experimental.*` (`/app/src/main/java/com/example/experimental/`) while also creating the `/experimental-ai/` directory at the workspace root containing the documentation, configuration manifests, and architecture specifications.
2. **Zero Modification of Existing Files**:
   - Modifying `MainActivity.kt`, `StudyAppViewModel.kt`, `StudyLocalDatabase.kt`, or `app/build.gradle.kts` would violate Section 2 ("Do not overwrite any existing file", "Do not modify existing database schemas", "Do not change existing UI components").
   - **Resolution**:
     - We do **NOT** modify `MainActivity.kt`, `StudyLocalDatabase.kt`, `app/build.gradle.kts`, or any existing file.
     - All experimental storage uses a separate file-backed JSON/binary persistence manager inside `context.filesDir/experimental_ai_storage_<namespace>/` (or an isolated temp directory in JVM tests).
     - All experimental API routes (`/api/experimental-ai/*`) are served by an isolated `ExperimentalApiRouter` class that can be invoked directly by `ExperimentalAiLabScreen` or any test runner without touching existing repository or network code.
     - `ExperimentalAiLabScreen.kt` is provided as a self-contained Jetpack Compose screen composable that remains completely hidden from normal users unless explicitly opened in a developer preview or test harness.

## F. Recommended Isolated Experimental Architecture
1. **Configuration & Opt-In Gate (`com.example.experimental.config`)**:
   - `ExperimentalConfig`: Disabled by default (`enabled = false`, `defaultProviderId = "ollama"`, `allowRemote = false`). All calls to `ExperimentalAIManager` fail fast with a clear `ExperimentalDisabledException` unless explicitly enabled in the isolated config instance.
   - `ExperimentalModelRegistry`: Catalog of open-weight models (`Qwen 2.5 7B/3B`, `Gemma 2 9B/2B`, `Phi-3.5 Mini 3.8B`) with quantization metadata (`Q4_K_M`), context window limits, RAM requirements, licenses, and task affinity scores.
2. **Provider Abstraction & Zero-Cost Providers (`com.example.experimental.providers`)**:
   - `ExperimentalAIProvider` interface (`generate`, `stream`, `healthCheck`, `getCapabilities`).
   - `OllamaProvider`: Connects to a local Ollama server (default `http://127.0.0.1:11434` on desktop/JVM or `http://10.0.2.2:11434` from Android Emulator).
   - `OpenAICompatibleProvider`: Connects to any local or zero-cost OpenAI-compatible runtime (`llama.cpp`, `LM Studio`, `vLLM`).
   - `ExtractiveOfflineProvider`: Built-in zero-network deterministic grounded scientific synthesis provider so local evaluation and fallback recovery work even when no external daemon is running.
3. **Core Engine (`com.example.experimental.core`)**:
   - `ProviderRegistry`, `ModelRouter`, `FallbackManager`, `ExperimentalPromptBuilder`, `ExperimentalResponseValidator`, and `ExperimentalAIManager`.
4. **Experimental Document Intelligence (`com.example.experimental.documents`)**:
   - `ExperimentalPDFExtractor` (read-only PDFBox extraction with page numbers, headings, paragraphs, and table detection), `ExperimentalSemanticChunker`, `ExperimentalEmbeddingManager` (local n-gram scientific vector embeddings + optional Ollama/OpenAI dense embeddings), `ExperimentalRetrievalEngine` (Hybrid BM25 + Cosine Similarity), and `ExperimentalCitationManager` (strict page & quote verification).
5. **Isolated Memory & Cache (`com.example.experimental.memory`)**:
   - `ExperimentalMemory` (per-user, per-document isolated storage and explicit purge) and `ExperimentalCache` (LRU + TTL cache).
6. **Evaluation & API & UI (`com.example.experimental.evaluation`, `api`, `ui`)**:
   - `ExperimentalQualityMetrics`, `ExperimentalTestRunner` (with built-in scientific test cases on Membrane Potential, Na+/K+ ATPase, and Glycolysis), `ExperimentalRoutes`, and `ExperimentalAiLabScreen`.

## G. Exact List of New Files Created
1. `/experimental-ai/README.md`
2. `/experimental-ai/docs/AUDIT_REPORT.md`
3. `/experimental-ai/docs/ARCHITECTURE.md`
4. `/experimental-ai/docs/INSTALLATION.md`
5. `/experimental-ai/docs/TESTING.md`
6. `/experimental-ai/docs/ROLLBACK.md`
7. `/app/src/main/java/com/example/experimental/config/ExperimentalConfig.kt`
8. `/app/src/main/java/com/example/experimental/config/ExperimentalModelRegistry.kt`
9. `/app/src/main/java/com/example/experimental/providers/ExperimentalAIProvider.kt`
10. `/app/src/main/java/com/example/experimental/providers/OllamaProvider.kt`
11. `/app/src/main/java/com/example/experimental/providers/OpenAICompatibleProvider.kt`
12. `/app/src/main/java/com/example/experimental/providers/ExtractiveOfflineProvider.kt`
13. `/app/src/main/java/com/example/experimental/core/ProviderRegistry.kt`
14. `/app/src/main/java/com/example/experimental/core/ModelRouter.kt`
15. `/app/src/main/java/com/example/experimental/core/FallbackManager.kt`
16. `/app/src/main/java/com/example/experimental/core/ExperimentalPromptBuilder.kt`
17. `/app/src/main/java/com/example/experimental/core/ExperimentalResponseValidator.kt`
18. `/app/src/main/java/com/example/experimental/core/ExperimentalAIManager.kt`
19. `/app/src/main/java/com/example/experimental/documents/ExperimentalPDFExtractor.kt`
20. `/app/src/main/java/com/example/experimental/documents/ExperimentalSemanticChunker.kt`
21. `/app/src/main/java/com/example/experimental/documents/ExperimentalEmbeddingManager.kt`
22. `/app/src/main/java/com/example/experimental/documents/ExperimentalRetrievalEngine.kt`
23. `/app/src/main/java/com/example/experimental/documents/ExperimentalCitationManager.kt`
24. `/app/src/main/java/com/example/experimental/memory/ExperimentalMemory.kt`
25. `/app/src/main/java/com/example/experimental/memory/ExperimentalCache.kt`
26. `/app/src/main/java/com/example/experimental/api/ExperimentalRoutes.kt`
27. `/app/src/main/java/com/example/experimental/evaluation/ExperimentalQualityMetrics.kt`
28. `/app/src/main/java/com/example/experimental/evaluation/ExperimentalTestRunner.kt`
29. `/app/src/main/java/com/example/experimental/ui/ExperimentalAiLabScreen.kt`
30. `/app/src/test/java/com/example/experimental/ExperimentalProviderAndFallbackTest.kt`
31. `/app/src/test/java/com/example/experimental/ExperimentalRetrievalAndCitationTest.kt`
32. `/app/src/test/java/com/example/experimental/ExperimentalEvaluationAndRoutesTest.kt`
