# Secrets & Repository Hygiene Setup (KNOWRA)

This guide documents how to keep sensitive credentials, signing keys, and Firebase config files out of Git while keeping local development, AI Studio builds, GitHub Actions CI, and Cloudflare Workers working cleanly.

Keep the Firebase configuration in the local Android workspace or restore it in the publishing workflow. Pull request checks use the local emulator and require no production credentials.

---

## 1. Files That Must Never Be Committed

- `app/google-services.json` (and any backup copy like `google-services_*.json`)
- `.env` and `.env.*` (keep only `.env.example` with empty placeholders)
- `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `my-upload-key.jks`
- `rclone.conf`
- `update.json` / `update-*.json` (generated CI artifacts)
- `public/assets/aistudio/` (temporary screenshots, videos, and dev artifacts)

---

## 2. Local Development Setup

1. Copy `.env.example` to `.env` if you need optional build-time endpoints (never hardcode API keys in Kotlin or Gradle files).
2. Place your Firebase `app/google-services.json` locally at `app/google-services.json` (or manage Firebase via AI Studio).
   - Note: `app/build.gradle.kts` sets `googleServices { missingGoogleServicesStrategy = WARN }` so unit-test builds still run without crashing when `google-services.json` is absent.
3. For AI Studio builds, configure environment variables in the **AI Studio Secrets panel** (not `local.properties`).

---

## 3. Android publishing configuration

For a disposable local debug build on a fresh checkout, create a development keystore only if you do not already have the required one. Keep the same key for future updates of that installation.

```sh
test -f debug.keystore || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

The following names match [the publishing workflow](../.github/workflows/build-apk.yml). Supply only public configuration to Gradle build fields.

| GitHub setting | Used for |
| --- | --- |
| Secret `GOOGLE_SERVICES_JSON_BASE64` | Firebase configuration for the publishing build (must include `com.aistudio.studycompanion.kxmvrt`) |
| Secret `FIREBASE_APPLET_CONFIG_XML_BASE64` | Optional base64-encoded `app/src/main/res/values/firebase_applet_config.xml` if not committed in the repo |
| Variable or secret `RECAPTCHA_SITE_KEY` | Optional fallback reCAPTCHA Enterprise site key if `firebase_applet_config.xml` is missing or holds a placeholder |
| Secret `FIREBASE_APPCHECK_DEBUG_TOKEN` | Optional **debug-build-only** registered Firebase App Check debug token (never bundled in release APKs) |
| Secret `DEBUG_KEYSTORE_BASE64` | Stable debug signer across runs. A cache miss without this secret can change the signer. |
| Secrets `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD` | Release keystore and passwords. The configured key alias is `upload`. |
| Secret `RCLONE_CONFIG_BASE64` | Drive publishing configuration |
| Secret `UPDATE_SIGNING_PRIVATE_KEY_BASE64` | Signs update metadata in the publishing step only |
| Variable or secret `UPDATE_SIGNING_PUBLIC_KEY_BASE64` | Public verification key included in the APK. The repository variable takes precedence. |
| Variables `UPDATE_MANIFEST_URL`, `UPDATE_MANIFEST_DRIVE_FILE_ID` | Optional public update location, with URL preferred over file ID |

For keyless **Firebase AI Logic** on GitHub-built APKs:
1. Pin `DEBUG_KEYSTORE_BASE64` (debug) and `RELEASE_KEYSTORE_BASE64` (release) so signing fingerprints never rotate.
2. Register the exact signer **SHA-1 and SHA-256** fingerprints in Firebase Console (Project Settings → Android app `com.aistudio.studycompanion.kxmvrt` and App Check) and refresh `GOOGLE_SERVICES_JSON_BASE64`.
3. Ensure `app/src/main/res/values/firebase_applet_config.xml` has a valid `recaptcha_site_key` (not `recaptcha-site-key-pending-publish`), or provide `FIREBASE_APPLET_CONFIG_XML_BASE64` / `RECAPTCHA_SITE_KEY`.
4. For sideloaded **debug** APKs where reCAPTCHA Enterprise rejects the debug signature, register a debug token in Firebase Console → App Check → Manage debug tokens and add it as GitHub secret `FIREBASE_APPCHECK_DEBUG_TOKEN`.

Release update verification requires a matching public key and signed metadata. The current Android update transport does not send a Worker bearer token. Use an endpoint compatible with that transport. Keep `UPDATE_CLIENT_TOKEN` on the Worker and trusted clients only.

---

## 4. Cloudflare Worker Secrets (`gateway/cloudflare-worker`)

Set these using `wrangler secret put <NAME>`:

| Secret / Var | Required | Purpose |
| --- | --- | --- |
| `GEMINI_API_KEY` | Yes (for Gemini proxy) | Google Gemini API key |
| `GROQ_API_KEY` | Optional | Fallback provider key |
| `OPENROUTER_API_KEY` | Optional | Fallback provider key |
| `GATEWAY_CLIENT_TOKEN` | Alternative to Firebase ID tokens | Shared bearer token for `/v1/generate` and `/v1/stream` (fail-closed) |
| `FIREBASE_PROJECT_ID` | Alternative to a shared AI token | Enables strict Firebase Auth JWT verification (`RS256` via Google JWKS) |
| `UPDATE_CLIENT_TOKEN` | **Yes** | Shared bearer token for `/v1/update/manifest` and `/v1/update/download` (fail-closed) |
| `GOOGLE_DRIVE_CLIENT_ID` | For private Drive updates | OAuth2 client ID from `rclone.conf` |
| `GOOGLE_DRIVE_CLIENT_SECRET` | For private Drive updates | OAuth2 client secret from `rclone.conf` |
| `GOOGLE_DRIVE_REFRESH_TOKEN` | For private Drive updates | OAuth2 refresh token from `rclone.conf` |
| `UPDATE_MANIFEST_DRIVE_FILE_ID` | Recommended | Pinned Drive File ID for `update.json` |
| `UPDATE_MANIFEST_DEBUG_DRIVE_FILE_ID` | Optional | Pinned Drive File ID for `update-debug.json` |
| `UPDATE_MANIFEST_RELEASE_DRIVE_FILE_ID` | Optional | Pinned Drive File ID for `update-release.json` |
| `ALLOWED_APK_FILE_IDS` | Optional | Comma-separated allowlist of Drive APK file IDs |

---

## 5. Manual Git History Cleanup Commands (Run by Repository Owner)

Do **not** run history-rewriting commands automatically in CI. After backing up your repo and coordinating with collaborators, run:

### Step A: Untrack sensitive files going forward
```bash
git rm --cached app/google-services.json
git rm -r --cached public/assets/aistudio
git commit -m "chore: stop tracking local firebase config and dev artifacts"
```

### Step B: Scrub sensitive files from all historical commits (`git filter-repo`)
Install `git-filter-repo` (`pip install git-filter-repo`), make a fresh clone, and run:
```bash
git filter-repo \
  --path app/google-services.json \
  --path public/assets/aistudio/ \
  --path rclone.conf \
  --path my-upload-key.jks \
  --path-glob '*.jks' \
  --path-glob '*.keystore' \
  --invert-paths

git push origin --force --all
git push origin --force --tags
```

### Step C: Rotate any exposed credentials immediately
1. If any API key, OAuth refresh token, or signing key was previously pushed, rotate it in:
   - Google Cloud Console / Firebase Console (API key restrictions + regenerate if needed)
   - Google OAuth2 / `rclone` credentials
   - Cloudflare Worker secrets (`wrangler secret put ...`)
   - GitHub Actions Secrets
2. Keep `debug.keystore` only for local debug builds — never use it to sign production releases.
