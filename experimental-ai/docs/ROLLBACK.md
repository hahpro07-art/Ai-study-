# ScholarAI — Experimental AI Engine Rollback & Isolation Procedure

## 1. Zero-Coupling Guarantee
No existing file in ScholarAI was modified, deleted, or overwritten to create the Experimental AI Engine:
- `MainActivity.kt` — **Unchanged**
- `StudyAppViewModel.kt` — **Unchanged**
- `HybridStudyRepository.kt` — **Unchanged**
- `StudyAiService.kt` & `GeminiDirectRestClient.kt` — **Unchanged**
- `StudyLocalDatabase.kt` & all Room entities/DAOs — **Unchanged**
- `app/build.gradle.kts` & `gradle/libs.versions.toml` — **Unchanged**
- `firestore.rules` & `firebase-blueprint.json` — **Unchanged**

## 2. Step-by-Step Rollback Instructions

### Option A: Keep Code Dormant (Default State)
By default, `ExperimentalConfig.DEFAULT.enabled` is `false`. The experimental engine does not allocate background threads, open network sockets, or write files unless explicitly enabled. No action is required to keep it disabled.

### Option B: Purge Only Experimental Runtime Storage
If you ran experiments and want to delete all experimental conversation histories, chunk indexes, and caches while keeping the code:
- Call `experimentalAiManager.purgeAllExperimentalData()`, or
- Delete the isolated directory `filesDir/experimental_ai_storage_exp_v1/`.

### Option C: Complete Removal of the Experimental Engine
To completely remove every trace of the experiment from the repository:
1. Delete the root documentation directory:
   - `/experimental-ai/`
2. Delete the isolated experimental Kotlin source package:
   - `/app/src/main/java/com/example/experimental/`
3. Delete the isolated experimental unit test package:
   - `/app/src/test/java/com/example/experimental/`
4. Compile the application (`compile_applet` or `gradle assembleDebug`). Because zero production files import `com.example.experimental.*`, the original ScholarAI application compiles and runs without a single line of change.

## 3. Dependency Isolation Strategy
- **Zero New Gradle Dependencies**: The experimental engine uses standard JDK `HttpURLConnection`, `org.json.*`, existing Kotlin Coroutines, and existing `pdfbox-android` in read-only mode.
- Therefore, rolling back requires **no edits** to `app/build.gradle.kts` or `gradle/libs.versions.toml`.
