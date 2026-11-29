# ScholarAI — Experimental Independent AI Engine (`experimental-ai`)

## 1. Overview & Purpose
This directory and its corresponding isolated Kotlin package (`com.example.experimental`) implement a **100% separate, non-destructive Experimental AI Engine** for ScholarAI.

Its objective is to explore and evaluate **zero-mandatory-cost, open-weight AI models** (Qwen 2.5, Google Gemma 2, Microsoft Phi-3.5 / Phi-4) and local/OpenAI-compatible inference runtimes (such as **Ollama**, **llama.cpp server**, **LM Studio**, and **vLLM**) alongside an independent scientific PDF understanding, hybrid retrieval (BM25 + Dense Cosine Similarity), and citation verification pipeline.

## 2. Strict Non-Destructive Guarantee
- **Zero existing files were modified, renamed, overwritten, or deleted.**
- **Disabled by default**: `ExperimentalConfig.DEFAULT.enabled == false`.
- **Zero production coupling**: No production file in `com.example.data`, `com.example.domain`, or `com.example.ui` imports `com.example.experimental.*`.
- **Complete storage isolation**: Uses a dedicated directory (`filesDir/experimental_ai_storage_<namespace>/`) and never touches the production `study_local_db` Room database or Firebase Firestore collections.
- **Instant Rollback**: Deleting `/experimental-ai` and `/app/src/main/java/com/example/experimental` (plus `/app/src/test/java/com/example/experimental`) completely removes the experiment while leaving the main ScholarAI application 100% intact.

## 3. Directory & Package Structure

### Documentation & Specifications (`/experimental-ai/`)
- `README.md` — Overview, directory map, and quick-start guide.
- `docs/AUDIT_REPORT.md` — Complete Project Audit of the existing ScholarAI Android architecture, Gemini AI workflow, PDF/RAG pipeline, dependencies, and isolation design.
- `docs/ARCHITECTURE.md` — Deep dive into the Experimental AI Engine, Model Router, Hybrid RAG, Citation Manager, and Zero-Cost Architecture.
- `docs/INSTALLATION.md` — Model download instructions (Ollama / GGUF for Qwen, Gemma, Phi), Android emulator/device port-forwarding (`adb reverse` / `10.0.2.2`), and zero-cost hosting boundaries.
- `docs/TESTING.md` — Instructions for running the local JVM test suite and scientific evaluation benchmark.
- `docs/ROLLBACK.md` — Step-by-step non-destructive rollback procedure and dependency isolation verification.

### Experimental Kotlin Engine (`/app/src/main/java/com/example/experimental/`)
- `config/ExperimentalConfig.kt` — Opt-in configuration (`EXPERIMENTAL_AI_ENABLED = false`, `EXPERIMENTAL_AI_DEFAULT_PROVIDER = "ollama"`, `EXPERIMENTAL_AI_ALLOW_REMOTE = false`), security guards, and runtime timeouts.
- `config/ExperimentalModelRegistry.kt` — Open-weight model catalog (`qwen2.5:7b-instruct-q4_K_M`, `qwen2.5:3b-instruct-q4_K_M`, `gemma2:9b-instruct-q4_K_M`, `gemma2:2b-instruct-q4_K_M`, `phi3.5:3.8b-mini-instruct-q4_K_M`) with RAM/VRAM requirements, quantization profiles, licenses, and Arabic/English scientific capabilities.
- `providers/ExperimentalAIProvider.kt` — Unified provider interface (`generate`, `stream`, `healthCheck`, `getCapabilities`) and isolated request/response data models.
- `providers/OllamaProvider.kt` — Pure `HttpURLConnection` client for Ollama (`/api/chat`, `/api/generate`, `/api/tags`, `/api/embeddings`) supporting streaming NDJSON, structured JSON mode, and health checks.
- `providers/OpenAICompatibleProvider.kt` — Pure `HttpURLConnection` client for OpenAI-compatible local/free servers (`/v1/chat/completions`, `/v1/models`, `/v1/embeddings`) such as `llama.cpp`, `vLLM`, `LM Studio`, or self-hosted endpoints.
- `providers/ExtractiveOfflineProvider.kt` — Zero-network deterministic scientific synthesis & citation fallback provider for offline testing and failure recovery verification.
- `core/ProviderRegistry.kt` — Thread-safe registry of experimental providers.
- `core/ModelRouter.kt` — Task-aware routing across Qwen, Gemma, and Phi based on task type (Scientific Explanation, QA, Summarization, Structured JSON, Arabic/English bilingual support) and hardware RAM constraints.
- `core/FallbackManager.kt` — Ordered failover chain with retry backoff, circuit breaking, and transparent fallback telemetry (never falls back to any paid API).
- `core/ExperimentalPromptBuilder.kt` — Bilingual (Arabic/English) scientific prompt templates with strict source-page citation rules (`[fileName - صفحة X | "exact quote"]`).
- `core/ExperimentalResponseValidator.kt` — Post-generation validator that checks citation grounding against source pages, strips internal tags, and flags unsupported claims.
- `core/ExperimentalAIManager.kt` — Top-level orchestrator enforcing the opt-in gate, user/document isolation, RAG context injection, and telemetry recording.
- `documents/ExperimentalPDFExtractor.kt` — Read-only PDF/text extractor using `PDFBox-Android` (`PDDocument`, `PDFTextStripper`) per page with heading detection, paragraph reconstruction, and table detection.
- `documents/ExperimentalSemanticChunker.kt` — Page-preserving semantic chunker that splits pages into overlapping context windows while keeping exact page numbers, headings, and character offsets.
- `documents/ExperimentalEmbeddingManager.kt` — Pluggable embedding engine supporting local Ollama/OpenAI-compatible dense embeddings plus deterministic character/word n-gram scientific vector embeddings (L2-normalized) for zero-server operation.
- `documents/ExperimentalRetrievalEngine.kt` — Hybrid retrieval engine combining BM25 lexical scoring + Dense Cosine Similarity + scientific terminology boosting.
- `documents/ExperimentalCitationManager.kt` — Extracts, verifies, and formats page citations against actual indexed chunks and guarantees zero fabricated page numbers.
- `memory/ExperimentalMemory.kt` — Isolated per-user, per-document conversation history and document index persistence stored exclusively under `experimental_ai_storage_<namespace>`.
- `memory/ExperimentalCache.kt` — Isolated LRU + TTL response and embedding cache with explicit purge support.
- `api/ExperimentalRoutes.kt` — Isolated in-process route dispatcher (`/api/experimental-ai/health`, `/api/experimental-ai/models`, `/api/experimental-ai/chat`, `/api/experimental-ai/documents`, `/api/experimental-ai/evaluate`).
- `evaluation/ExperimentalQualityMetrics.kt` — Scientific evaluation metrics: Factual Accuracy, Scientific Terminology Coverage, Multi-Step Reasoning Score, Citation Correctness, Hallucination Rate, Retrieval Precision@K, Retrieval Recall@K, Latency, and Memory Delta.
- `evaluation/ExperimentalTestRunner.kt` — Automated benchmark runner executing known-answer scientific test cases (Cellular Physiology, Biochemistry, Action Potential) against registered experimental providers.
- `ui/ExperimentalAiLabScreen.kt` — Standalone Jetpack Compose `ExperimentalAiLabScreen` (hidden from normal users by default) for selecting models, testing prompts, inspecting citations, running the benchmark suite, and comparing latency/metrics.

### Automated Tests (`/app/src/test/java/com/example/experimental/`)
- `ExperimentalProviderAndFallbackTest.kt`
- `ExperimentalRetrievalAndCitationTest.kt`
- `ExperimentalEvaluationAndRoutesTest.kt`
