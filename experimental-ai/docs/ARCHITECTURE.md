# ScholarAI — Experimental Independent AI Engine Architecture

## 1. High-Level Isolation Architecture
The Experimental AI Engine (`com.example.experimental`) is a parallel, opt-in research engine designed to evaluate open-weight scientific LLMs (Qwen 2.5, Gemma 2, Microsoft Phi-3.5 / Phi-4) and zero-mandatory-cost runtimes (Ollama, `llama.cpp`, LM Studio, vLLM) without modifying any existing file in ScholarAI.

```
┌─────────────────────────────────────────────────────────────────────────┐
│                    EXISTING SCHOLARAI PRODUCTION APP                    │
│  MainActivity -> StudyAppViewModel -> HybridStudyRepository             │
│  StudyAiService (Firebase AI Logic / Gemini) -> StudyLocalDatabase      │
│                     [100% UNCHANGED & UNTOUCHED]                        │
└─────────────────────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────────────────────┐
│             ISOLATED EXPERIMENTAL AI ENGINE (OPT-IN SANDBOX)            │
│  com.example.experimental.*  |  Default: EXPERIMENTAL_AI_ENABLED=false  │
│                                                                         │
│  ExperimentalAiLabScreen / ExperimentalRoutes (/api/experimental-ai/*)  │
│                                 │                                       │
│                                 ▼                                       │
│                       ExperimentalAIManager                             │
│         ┌───────────────────────┼───────────────────────┐               │
│         ▼                       ▼                       ▼               │
│  ExperimentalDocuments     ModelRouter &           ExperimentalMemory   │
│  - PDFExtractor (ReadOnly) FallbackManager         & ExperimentalCache  │
│  - SemanticChunker              │                  (Isolated Namespace) │
│  - EmbeddingManager             ▼                                       │
│  - RetrievalEngine (BM25+Vec) ProviderRegistry                          │
│  - CitationManager         - OllamaProvider (127.0.0.1 / 10.0.2.2)      │
│                            - OpenAICompatibleProvider (llama.cpp/vLLM)  │
│                            - ExtractiveOfflineProvider (0-Network)      │
└─────────────────────────────────────────────────────────────────────────┘
```

## 2. Open-Weight Model Candidates & Hardware/License Trade-offs
| Model ID | Family | Params | Quantization | Min RAM | Context | License | Bilingual Arabic + Scientific Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `qwen2.5:7b-instruct-q4_K_M` | Qwen 2.5 | 7.6B | `Q4_K_M` | 6 GB | 32K | Apache-2.0 | Best overall Arabic + English scientific prose and structured JSON. |
| `qwen2.5:3b-instruct-q4_K_M` | Qwen 2.5 | 3.1B | `Q4_K_M` | 3 GB | 32K | Qwen Research | Fast on 4GB-6GB laptops; note non-Apache research license threshold. |
| `gemma2:9b-instruct-q4_K_M` | Gemma 2 | 9.2B | `Q4_K_M` | 7.5 GB | 8K | Gemma Terms | Strong medical/biological accuracy; requires 8GB+ RAM and 8K context limit. |
| `gemma2:2b-instruct-q4_K_M` | Gemma 2 | 2.6B | `Q4_K_M` | 2.5 GB | 8K | Gemma Terms | Ultra-lightweight for basic QA/summaries; weaker on complex nested JSON. |
| `phi3.5:3.8b-mini-instruct-q4_K_M` | Microsoft Phi | 3.8B | `Q4_K_M` | 3.5 GB | 128K | MIT | Permissive MIT license & 128K context; strong English STEM, weaker Arabic fluency. |
| `extractive-scientific-v1` | Deterministic Baseline | 0B | JVM Native | 64 MB | 64K | Apache-2.0 | Always-available offline extractive synthesizer with 0% fabricated citations. |

## 3. Zero-Mandatory-Cost Classification (Section 6)
To avoid misleading assumptions about "free" AI hosting, the architecture strictly distinguishes four resource categories:

### A. Free Open-Source Software (100% Free, No Quotas)
- **Ollama Runtime**, **llama.cpp (`llama-server`)**, **PDFBox-Android**, and the **ScholarAI Experimental Hybrid BM25 + Vector RAG Engine**.
- Open-weight model checkpoints (`Qwen 2.5 7B`, `Gemma 2`, `Phi-3.5 Mini`) downloaded once and executed locally.

### B. Free-Tier Infrastructure with Strict Quotas (Not Unlimited)
- **Cloudflare Pages / Workers**: Free tier is suitable **only** for static UI hosting or lightweight stateless JSON routing (10ms–50ms CPU limit per invocation on free plan). **Large LLM inference (2B–9B models) CANNOT run inside Cloudflare Workers.**
- **Hugging Face Free Serverless Inference**: Rate-limited, shared cold-start queues, no guaranteed GPU availability, and unsuitable for uploading private multi-page university PDFs without explicit user consent.

### C. Local Computing Resources (Recommended for This Experiment)
- Running Ollama or `llama.cpp` on the developer's or student's workstation (`127.0.0.1:11434`, bridged to the Android Emulator via `10.0.2.2:11434` or to a physical Android tablet via `adb reverse tcp:11434 tcp:11434`).
- Uses local CPU/RAM/GPU with zero API fees and keeps all private PDF documents on the user's local machine.

### D. Paid Infrastructure (Strictly Excluded)
- No paid OpenAI, Anthropic, or paid cloud GPU endpoints are used or configured anywhere in `com.example.experimental`.
- No automatic fallback to paid APIs exists.

## 4. Experimental PDF Understanding & Citation Verification Pipeline
1. **Read-Only Extraction (`ExperimentalPDFExtractor`)**:
   - Reads PDF pages using PDFBox `PDDocument` + `PDFTextStripper` in read-only mode.
   - Preserves 1-based page numbers, detects academic section headings, reconstructs wrapped paragraphs, extracts pipe/tab/columnar tables, and flags sparse scanned pages (`needsOcr = true`) for optional local OCR callback (`ExperimentalOcrCallback`).
2. **Page-Preserving Semantic Chunking (`ExperimentalSemanticChunker`)**:
   - Splits each page into semantic chunks (`targetChunkChars = 900`, `overlapChars = 180`) that **never cross page boundaries**, ensuring every chunk has an exact, unambiguous page number.
3. **Hybrid Retrieval (`ExperimentalEmbeddingManager` + `ExperimentalRetrievalEngine`)**:
   - Combines **Okapi BM25 lexical scoring** (weight `0.58`, essential for exact ion symbols like `Na+/K+`, `-70 mV`, `ATP`) with **256-dim L2-normalized Dense Vector Cosine Similarity** (weight `0.42`).
4. **Non-Fabricated Citation Verification (`ExperimentalCitationManager`)**:
   - Parses every `[documentName - صفحة X | "quote"]` or `[documentName - page X | "quote"]` citation in the model response.
   - Verifies that `page X` exists in the retrieved source passages and checks quote token overlap.
   - Automatically strips any fabricated page number citation and records a validation warning.
