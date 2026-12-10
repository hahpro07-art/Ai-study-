# ScholarAI Hybrid AI Gateway & Auto-Update Proxy ($0 Free-Tier Cloudflare Worker)

This backend proxy lets ScholarAI:
1. Route AI requests to Gemini (primary) and optional free-tier fallback providers (Groq / OpenRouter) while keeping all shared API keys inside Cloudflare Worker Secrets.
2. Serve `update.json` (`/v1/update/manifest`) and stream APK binaries (`/v1/update/download?fileId=...`) directly from your **private** `gdrive:ScholarAI Builds` Google Drive folder using OAuth2 Refresh Token exchange (with HTTP `Range` `206 Partial Content` support), so you never have to expose your Google Drive folder publicly.

## Zero-Cost Deployment Steps
1. Install Wrangler: `npm install -g wrangler`
2. Authenticate: `wrangler login`
3. Set your AI & Google Drive secrets (extract `client_id`, `client_secret`, and `refresh_token` from your existing `rclone.conf`):
   ```bash
   wrangler secret put GEMINI_API_KEY
   wrangler secret put GOOGLE_DRIVE_CLIENT_ID
   wrangler secret put GOOGLE_DRIVE_CLIENT_SECRET
   wrangler secret put GOOGLE_DRIVE_REFRESH_TOKEN
   # Optional: pin a specific update.json Drive File ID (if omitted, the worker looks up update.json automatically via Drive API v3)
   wrangler secret put UPDATE_MANIFEST_DRIVE_FILE_ID
   ```
4. Deploy: `wrangler deploy`
5. Configure `https://<your-worker>.workers.dev/v1/update/manifest` as `UPDATE_MANIFEST_URL` in AI Studio Secrets (or inside ScholarAI Settings -> App Updates -> Configure Endpoint).
