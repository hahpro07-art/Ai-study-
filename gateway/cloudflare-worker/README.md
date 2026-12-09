# ScholarAI Hybrid AI Gateway ($0 Free-Tier Cloudflare Worker)

This optional backend proxy lets ScholarAI route requests to Gemini (primary) and optional free-tier fallback providers (Groq / OpenRouter) while keeping **all shared API keys strictly inside Cloudflare Worker Secrets** — zero secrets are ever bundled inside the Android APK.

## Zero-Cost Deployment Steps
1. Install Wrangler: `npm install -g wrangler`
2. Authenticate: `wrangler login`
3. Set your secrets (never commit keys to Git or APK):
   ```bash
   wrangler secret put GEMINI_API_KEY
   # Optional free-tier fallbacks (used ONLY when allowFallback=true):
   wrangler secret put GROQ_API_KEY
   wrangler secret put OPENROUTER_API_KEY
   # Optional bearer token guard:
   wrangler secret put GATEWAY_CLIENT_TOKEN
   ```
4. Deploy: `wrangler deploy`
5. Configure the deployed `https://<worker>.workers.dev` URL in `ScholarAiGatewayConfig(remoteEndpointUrl = ...)`.

## Notes on Free-Tier Quotas
- Free tiers on Cloudflare Workers, Gemini AI Studio, Groq, and OpenRouter are subject to provider rate limits and policy changes.
- ScholarAI's Hybrid architecture continues to work directly with user-supplied encrypted local keys even if the remote gateway is disabled or reaches its free quota.
