# KNOWRA for iPhone and iPad

This standalone Gradle build uses the repository wrapper, Kotlin Multiplatform and Compose. It has no registration in Android settings, no Android source changes and no publishing step. Android still owns its existing code. Apple commonMain currently serves iOS and JVM tests only.

## Build on an Apple silicon Mac
1. Install Xcode with the iOS SDK, JDK 21, Python 3 and XcodeGen. From the repository root run `python3 apple/check_contract.py` and `bash gradlew -p apple jvmTest`.
2. For account testing, register the approved iOS bundle ID under the **same Firebase project as Android** with Google login enabled. Put the downloaded Apple configuration at `apple/iOS/GoogleService-Info.plist`. Keep this file local. Confirm its PROJECT_ID against Android before testing. If App Check is enforced, configure its Apple provider before testing protected operations. Never disable enforcement.
3. Run `python3 apple/prepare.py` after any configuration change. Without the plist, the app uses the proposed com.knowra.study identifier, skips Firebase and opens a temporary study workspace on the simulator. The Appetize ZIP contains only the ARM64 simulator app and no Firebase plist. Upload the ZIP directly without unpacking it.
4. Open `apple/Knowra.xcodeproj` and run Knowra on an arm64 simulator. Select the approved team for devices. The build phase compiles the corresponding static Kotlin framework. No IPA or store publishing is configured.

## Rollout checks
- Test iPhone portrait and iPad split view in Arabic and English. Verify launch artwork, search, subject navigation, flashcard reveal and PDF zoom.
- Use a dedicated test account on both platforms. Confirm identical Firebase UID and database, then create a test subject on each device and check propagation in both directions. This build writes new subjects, explicit quiz results, paired tutor messages and flashcard review status. Never run this test on personal study data.
- Test account switching during a pending snapshot and sign out offline. No content from the prior account should remain visible. Test reconnect and failed writes.
- Compare topic order, saved explanations, chat history, flashcards, artifacts and quiz results with Android. The Apple views currently read those collections by subject. They do not sync local Android PDF bytes. PDFKit opens a temporary local copy. Test pen, highlighter, undo, zoom and export. Toggle the active drawing tool off to navigate. Verify the shared copy includes annotations and the original is unchanged. Test Arabic multipage PDF export for individual topics and tutor-only conversations.
- Remaining work includes Android visual parity, conversation grouping and PDF-grounded tutoring, AI-generated quizzes, topic workflows and Markdown, Pencil pressure and annotation autosave, local-first storage, backup, App Check, settings, accessibility and device acceptance. Do not release this starter as a complete client.

The text tutor needs Firebase AI Logic with the Google AI backend and access to the configured Android catalog model. On Send it sends the subject title, up to six preceding messages for that subject and the question to Gemini. PDF files are not attached. Check auth changes, canceled generation, offline writes, failed responses and quota behavior before release. A response and its question are saved in one batch. Review AI usage accounting and model fallback against Android before enabling production.
