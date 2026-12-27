# KNOWRA · AI Study

تطبيق أندرويد للدراسة بالعربية والإنجليزية. يجمع ملفات المادة وملاحظات PDF والبطاقات والاختبارات والمساعد الدراسي. تعمل المكتبة المحلية في وضع الضيف، وتتطلب خدمات التوليد والمزامنة اتصالاً وإعداداً منفصلين.

[مراجعة المشروع بالعربية](docs/REVIEW_AR.md) · [Project map](docs/PROJECT_MAP.md) · [Agent rules](AGENTS.md) · [Android architecture](app/ARCHITECTURE.md) · [Design](DESIGN.md) · [Configuration](docs/SECRETS_SETUP.md) · [Worker](gateway/cloudflare-worker/README.md)

## Repository map

| Path | Responsibility |
| --- | --- |
| [app/src/main/java/com/example/ui](app/src/main/java/com/example/ui) | Compose screens, components, theme, view models and interaction state |
| [domain](app/src/main/java/com/example/domain) | Exam and study logic, math parsing, PDF and Office rendering, retrieval and background processing |
| [data](app/src/main/java/com/example/data) | Room, Firebase, AI transports, backups and app updates |
| [core](app/src/main/java/com/example/core) | Preferences, languages, feature flags and shared utilities |
| [app/schemas](app/schemas) | Exported Room snapshots for migration review |
| [app/src/test](app/src/test) | JUnit, Robolectric and Compose tests |
| [firebase.json](firebase.json) · [firestore.rules](firestore.rules) | Firestore configuration and rules for the named application database |
| [gateway/cloudflare-worker](gateway/cloudflare-worker) | Separately deployed AI and update proxy |
| [.github/workflows](.github/workflows) | Pull request checks, Android publishing and manual maintenance |

## Android

Use JDK 21, the checked-in Gradle wrapper, Android SDK Platform 36.1 and Build Tools 36.0.0. The minimum Android version is API 24. Run from the repository root.

```sh
sdkmanager --install "platforms;android-36.1" "build-tools;36.0.0" "platform-tools"
./gradlew :app:testDebugUnitTest
```

Open the root project in Android Studio. For cloud features, supply your Firebase configuration at `app/google-services.json`. The test build allows that file to be absent. For local APK assembly, use a local debug keystore at the repository root as described in [Configuration](docs/SECRETS_SETUP.md), then run `./gradlew :app:assembleDebug`. APKs produced with a different key cannot update an existing installation in place.

## Backend checks

Use Node.js 24 and JDK 21. The first emulator run downloads its runtime. The Firestore tests use a demo project on the local emulator. Gateway tests use mocked upstream services.

```sh
npm ci --ignore-scripts
npm test
```

Run either suite separately with `npm run test:gateway` or `npm run test:firestore`. The gateway suite also runs without installing dependencies via `node --test gateway/cloudflare-worker/worker.test.mjs`.

## Runtime and publishing

- The app uses Firebase AI Logic or the user's Gemini REST configuration. The APK excludes the Worker client. Updates use an explicit HTTPS download URL or the Drive file ID.
- The app and the backend are released independently. A pull request runs checks without production credentials. A push to `main` triggers the existing Android build and Drive upload, including update metadata. Merging does not deploy Firestore rules or Cloudflare code.
- To review a Room change, compare the generated JSON with the previous schema, preserve the previous file and test upgrades with populated data.
