# ScholarAI / KNOWRA Hybrid AI Gateway & Auto-Update Proxy (Cloudflare Worker)

This backend proxy lets the app:
1. Route AI requests to Gemini (primary) and optional fallback providers (Groq / OpenRouter) with **real SSE streaming** and multi-turn `systemInstruction` + `history` support, keeping all provider keys inside Cloudflare Worker Secrets.
2. Serve `update.json` (`/v1/update/manifest`) and stream APK binaries (`/v1/update/download?fileId=...`) from your **private** Google Drive folder with HTTP `Range` (`206 Partial Content`) resumable downloads and strict `fileId` allowlist enforcement.

## Android integration

The Android app currently calls Gemini through Firebase AI Logic or direct REST. Its optional gateway client accepts text only and does not enable provider fallback. The Android update downloader does not send the bearer token required by the private update endpoints.

For SSE, a provider finish reason or `[DONE]` indicates termination. An empty response, malformed frame or premature EOF produces an error event without a success marker. Consumers should retain partial text and inspect the finish reason before marking an answer complete.

## Security Model
- **Fail-closed authentication**:
  - `/v1/update/manifest` and `/v1/update/download` require `UPDATE_CLIENT_TOKEN` (returns `503` if unset, `401` on invalid token).
  - `/v1/generate` and `/v1/stream` require either `GATEWAY_CLIENT_TOKEN` or a verified Firebase Auth ID Token (`FIREBASE_PROJECT_ID`).
  - All shared secret comparisons use constant-time `timingSafeEqual`.
- **IDOR protection**: `/v1/update/manifest` ignores client-supplied `fileId` query parameters; `/v1/update/download` only streams Drive IDs present in the active server-side manifest or `ALLOWED_APK_FILE_IDS`.
- **Abuse limits**: per-isolate sliding-window rate limits per IP/user and a 256 KB request body limit.
- **Secret redaction**: error payloads strip API keys, OAuth tokens, and Bearer credentials.

## Deployment
```bash
npm install -g wrangler
wrangler login
wrangler secret put GEMINI_API_KEY
wrangler secret put GATEWAY_CLIENT_TOKEN
wrangler secret put UPDATE_CLIENT_TOKEN
wrangler secret put FIREBASE_PROJECT_ID
wrangler secret put GOOGLE_DRIVE_CLIENT_ID
wrangler secret put GOOGLE_DRIVE_CLIENT_SECRET
wrangler secret put GOOGLE_DRIVE_REFRESH_TOKEN
wrangler secret put UPDATE_MANIFEST_DRIVE_FILE_ID
wrangler deploy
```

## Run Unit Tests from the repository root
```bash
node --test gateway/cloudflare-worker/worker.test.mjs
```
