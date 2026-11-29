# ScholarAI — Experimental AI Engine Installation & Model Setup Guide

## 1. Zero-Dependency Project Integration
The Experimental AI Engine (`com.example.experimental`) requires **zero modifications** to `app/build.gradle.kts`, `gradle/libs.versions.toml`, or `.env`. It compiles cleanly with the existing project toolchain.

## 2. Installing Ollama & Downloading Open-Weight Models Locally
To test live generative inference with Qwen 2.5, Gemma 2, or Microsoft Phi-3.5 on your development machine:

1. **Install Ollama** (Linux / macOS / Windows):
   - Download from [https://ollama.com](https://ollama.com) or run:
     ```bash
     curl -fsSL https://ollama.com/install.sh | sh
     ```

2. **Pull Recommended Quantized Open-Weight Models**:
   - **Qwen 2.5 (7B Instruct, Q4_K_M — Recommended for Arabic + English Science, ~4.7 GB, Min 6 GB RAM)**:
     ```bash
     ollama pull qwen2.5:7b
     ```
   - **Qwen 2.5 (3B Instruct, Q4_K_M — Lightweight Bilingual Option, ~1.9 GB, Min 3 GB RAM)**:
     ```bash
     ollama pull qwen2.5:3b
     ```
   - **Google Gemma 2 (9B Instruct, Q4_K_M — High Factual Precision, ~5.4 GB, Min 8 GB RAM)**:
     ```bash
     ollama pull gemma2:9b
     ```
   - **Google Gemma 2 (2B Instruct, Q4_K_M — Ultra-Low RAM Option, ~1.6 GB, Min 2.5 GB RAM)**:
     ```bash
     ollama pull gemma2:2b
     ```
   - **Microsoft Phi-3.5 Mini (3.8B Instruct, Q4_K_M — MIT License English STEM, ~2.4 GB, Min 3.5 GB RAM)**:
     ```bash
     ollama pull phi3.5:3.8b
     ```

3. **Start the Local Ollama Daemon**:
   ```bash
   ollama serve
   ```
   By default, Ollama listens on `http://127.0.0.1:11434`.

## 3. Connecting from Android Emulator or Physical Android Tablet
- **Local JVM Unit Tests**: Connect directly to `http://127.0.0.1:11434` (`ExperimentalConfig.DEFAULT_OLLAMA_LOCAL_URL`).
- **Android Emulator**: Pass `ollamaBaseUrl = ExperimentalConfig.ANDROID_EMULATOR_OLLAMA_URL` (`http://10.0.2.2:11434`), which routes from the Android guest to the host machine's loopback port `11434`.
- **Physical Android Tablet over USB**:
  Run port forwarding on your computer:
  ```bash
  adb reverse tcp:11434 tcp:11434
  ```
  Then use `http://127.0.0.1:11434` inside `ExperimentalConfig`.

## 4. Alternative: OpenAI-Compatible Local Server (`llama.cpp` / `LM Studio`)
If you prefer `llama.cpp` (`llama-server`) or `LM Studio`:
```bash
./llama-server -m qwen2.5-7b-instruct-q4_k_m.gguf --host 127.0.0.1 --port 8080
```
Then configure `ExperimentalConfig(enabled = true, defaultProviderId = "openai-compatible", openAiCompatibleBaseUrl = "http://127.0.0.1:8080")`.
