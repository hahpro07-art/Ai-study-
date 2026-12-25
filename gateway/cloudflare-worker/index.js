/**
 * ScholarAI / KNOWRA Hybrid AI Gateway & Controlled Auto-Update Proxy — Cloudflare Workers
 *
 * Security & Architecture Guarantees:
 * - Zero API keys or Google Drive credentials are ever shipped in the Android APK.
 * - Fail-closed authentication:
 *   - Update routes (`/v1/update/manifest`, `/v1/update/download`) require `UPDATE_CLIENT_TOKEN`.
 *   - AI routes (`/v1/generate`, `/v1/stream`) require either `GATEWAY_CLIENT_TOKEN`
 *     or a verified Firebase Auth ID token (`FIREBASE_PROJECT_ID`, RS256 via Google JWKS).
 *   - All secret/token comparisons use constant-time `timingSafeEqual`.
 * - IDOR prevention:
 *   - `/v1/update/manifest` ignores client-supplied `fileId` overrides and resolves only server-side.
 *   - `/v1/update/download` enforces an allowlist against the active manifest's `apkFileId`
 *     and optional `ALLOWED_APK_FILE_IDS`.
 * - Per-IP and per-user sliding-window rate limiting + strict request body size limits.
 * - Proper Gemini `systemInstruction` + multi-turn `contents` history mapping.
 * - True upstream SSE streaming passthrough for Gemini, Groq, and OpenRouter.
 * - HTTP `Range` (`206 Partial Content`) support for resumable APK downloads.
 */

const SECRET_REGEXES = [
  /AIza[0-9A-Za-z_\-]{12,}/g,
  /gsk_[0-9A-Za-z_\-]{10,}/g,
  /sk-or-v1-[0-9A-Za-z_\-]{10,}/g,
  /sk-[0-9A-Za-z_\-]{12,}/g,
  /ya29\.[0-9A-Za-z_\-.]+/g,
  /1\/\/[0-9A-Za-z_\-.]+/g,
  /Bearer\s+[0-9A-Za-z_\-.:]{10,}/gi
];

const DRIVE_FILE_ID_REGEX = /^[A-Za-z0-9_\-]{10,128}$/;
const SAFE_MODEL_REGEX = /^[A-Za-z0-9._:/\-]{3,96}$/;
const DEFAULT_MAX_BODY_BYTES = 256 * 1024;
const DEFAULT_AI_RATE_LIMIT_PER_MIN = 60;
const DEFAULT_UPDATE_RATE_LIMIT_PER_MIN = 30;
const RATE_WINDOW_MS = 60_000;
const MAX_RATE_BUCKETS = 2000;
const FIREBASE_JWKS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const MANIFEST_CACHE_TTL_MS = 60_000;

let cachedDriveToken = { accessToken: "", expiresAtMs: 0 };
let cachedJwks = { keys: [], expiresAtMs: 0 };
let cachedManifestApkIds = { ids: new Set(), expiresAtMs: 0 };
const rateLimitBuckets = new Map();

export function resetWorkerCachesForTest() {
  cachedDriveToken = { accessToken: "", expiresAtMs: 0 };
  cachedJwks = { keys: [], expiresAtMs: 0 };
  cachedManifestApkIds = { ids: new Set(), expiresAtMs: 0 };
  rateLimitBuckets.clear();
}

export function redactSecrets(text) {
  let out = String(text || "");
  for (const rx of SECRET_REGEXES) {
    out = out.replace(rx, "[REDACTED]");
  }
  return out;
}

/**
 * Constant-time string comparison to avoid timing side-channels on bearer tokens.
 */
export function timingSafeEqual(a, b) {
  const enc = new TextEncoder();
  const ab = enc.encode(String(a || ""));
  const bb = enc.encode(String(b || ""));
  const maxLen = Math.max(ab.length, bb.length);
  let diff = ab.length ^ bb.length;
  for (let i = 0; i < maxLen; i++) {
    diff |= (ab[i] ?? 0) ^ (bb[i] ?? 0);
  }
  return diff === 0 && ab.length > 0;
}

function jsonResponse(payload, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      ...extraHeaders
    }
  });
}

function extractBearerToken(request) {
  const auth = request.headers.get("Authorization") || "";
  if (!auth.toLowerCase().startsWith("bearer ")) return "";
  return auth.slice(7).trim();
}

function getClientIp(request) {
  return (
    request.headers.get("CF-Connecting-IP") ||
    request.headers.get("X-Forwarded-For")?.split(",")[0]?.trim() ||
    "unknown"
  );
}

function checkRateLimit(key, limitPerMin, nowMs = Date.now()) {
  if (rateLimitBuckets.size > MAX_RATE_BUCKETS) {
    for (const [k, v] of rateLimitBuckets.entries()) {
      if (nowMs - v.windowStartMs > RATE_WINDOW_MS) {
        rateLimitBuckets.delete(k);
      }
    }
  }
  const existing = rateLimitBuckets.get(key);
  if (!existing || nowMs - existing.windowStartMs >= RATE_WINDOW_MS) {
    rateLimitBuckets.set(key, { windowStartMs: nowMs, count: 1 });
    return { allowed: true, retryAfterSec: 0 };
  }
  if (existing.count >= limitPerMin) {
    const retryAfterSec = Math.max(1, Math.ceil((RATE_WINDOW_MS - (nowMs - existing.windowStartMs)) / 1000));
    return { allowed: false, retryAfterSec };
  }
  existing.count += 1;
  return { allowed: true, retryAfterSec: 0 };
}

function base64UrlToUint8Array(b64url) {
  const padded = b64url.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(b64url.length / 4) * 4, "=");
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function decodeBase64UrlJson(b64url) {
  const bytes = base64UrlToUint8Array(b64url);
  return JSON.parse(new TextDecoder().decode(bytes));
}

async function fetchGoogleSecureTokenJwks(fetchImpl = fetch) {
  const now = Date.now();
  if (cachedJwks.keys.length > 0 && now < cachedJwks.expiresAtMs) {
    return cachedJwks.keys;
  }
  const resp = await fetchImpl(FIREBASE_JWKS_URL, { method: "GET" });
  if (!resp.ok) return [];
  const data = await resp.json();
  const keys = Array.isArray(data?.keys) ? data.keys : [];
  let ttlMs = 3_600_000;
  const cc = resp.headers.get("Cache-Control") || "";
  const m = /max-age=(\d+)/i.exec(cc);
  if (m) ttlMs = Math.min(Math.max(Number(m[1]) * 1000, 60_000), 6 * 3_600_000);
  cachedJwks = { keys, expiresAtMs: now + ttlMs };
  return keys;
}

/**
 * Verifies a Firebase Auth ID Token (RS256 JWT) using Google's public JWKS and Web Crypto API.
 */
export async function verifyFirebaseIdToken(token, projectId, options = {}) {
  if (!token || !projectId) return { ok: false, reason: "missing_token_or_project" };
  const parts = String(token).split(".");
  if (parts.length !== 3) return { ok: false, reason: "malformed_jwt" };
  const [headerB64, payloadB64, sigB64] = parts;

  let header;
  let claims;
  try {
    header = decodeBase64UrlJson(headerB64);
    claims = decodeBase64UrlJson(payloadB64);
  } catch {
    return { ok: false, reason: "invalid_jwt_encoding" };
  }

  if (header?.alg !== "RS256" || !header?.kid) {
    return { ok: false, reason: "unsupported_jwt_alg" };
  }

  const nowSec = Math.floor((options.nowMs ?? Date.now()) / 1000);
  const expectedIss = `https://securetoken.google.com/${projectId}`;
  if (claims?.aud !== projectId || claims?.iss !== expectedIss) {
    return { ok: false, reason: "invalid_aud_or_iss" };
  }
  if (!claims?.sub || typeof claims.sub !== "string" || claims.sub.length > 128) {
    return { ok: false, reason: "invalid_sub" };
  }
  if (typeof claims?.exp !== "number" || claims.exp <= nowSec - 30) {
    return { ok: false, reason: "expired_token" };
  }
  if (typeof claims?.iat === "number" && claims.iat > nowSec + 60) {
    return { ok: false, reason: "token_issued_in_future" };
  }

  const jwks = options.jwks || (await fetchGoogleSecureTokenJwks(options.fetchImpl || fetch));
  const jwk = jwks.find((k) => k && k.kid === header.kid);
  if (!jwk) {
    return { ok: false, reason: "unknown_kid" };
  }

  try {
    const key = await crypto.subtle.importKey(
      "jwk",
      jwk,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"]
    );
    const signingInput = new TextEncoder().encode(`${headerB64}.${payloadB64}`);
    const signature = base64UrlToUint8Array(sigB64);
    const valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, signature, signingInput);
    if (!valid) return { ok: false, reason: "invalid_signature" };
    return { ok: true, uid: claims.sub, claims };
  } catch {
    return { ok: false, reason: "signature_verify_error" };
  }
}

function authorizeUpdateEndpoint(request, env) {
  const requiredToken = String(env.UPDATE_CLIENT_TOKEN || "").trim();
  if (!requiredToken) {
    return { ok: false, status: 503, error: "Update endpoint authentication is not configured." };
  }
  const bearerToken = extractBearerToken(request);
  const customHeader = (request.headers.get("X-ScholarAI-Update-Token") || "").trim();
  if (timingSafeEqual(bearerToken, requiredToken) || timingSafeEqual(customHeader, requiredToken)) {
    return { ok: true };
  }
  return { ok: false, status: 401, error: "Unauthorized" };
}

async function authorizeAiEndpoint(request, env) {
  const requiredToken = String(env.GATEWAY_CLIENT_TOKEN || "").trim();
  const firebaseProjectId = String(env.FIREBASE_PROJECT_ID || "").trim();

  if (!requiredToken && !firebaseProjectId) {
    return { ok: false, status: 503, error: "Gateway authentication is not configured." };
  }

  const bearerToken = extractBearerToken(request);
  if (!bearerToken) {
    return { ok: false, status: 401, error: "Missing bearer token" };
  }

  if (requiredToken && timingSafeEqual(bearerToken, requiredToken)) {
    return { ok: true, principal: "service_token" };
  }

  if (firebaseProjectId) {
    const verified = await verifyFirebaseIdToken(bearerToken, firebaseProjectId);
    if (verified.ok) {
      return { ok: true, principal: `uid:${verified.uid}` };
    }
  }

  return { ok: false, status: 401, error: "Unauthorized" };
}

async function readJsonWithSizeLimit(request, maxBytes) {
  const declaredLen = Number(request.headers.get("Content-Length") || 0);
  if (declaredLen > maxBytes) {
    return { ok: false, status: 413, error: "Request body too large" };
  }
  const reader = request.body?.getReader?.();
  if (!reader) {
    const text = await request.text();
    if (new TextEncoder().encode(text).length > maxBytes) {
      return { ok: false, status: 413, error: "Request body too large" };
    }
    try {
      return { ok: true, data: JSON.parse(text) };
    } catch {
      return { ok: false, status: 400, error: "Invalid JSON request body" };
    }
  }
  const chunks = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel().catch(() => {});
      return { ok: false, status: 413, error: "Request body too large" };
    }
    chunks.push(value);
  }
  const combined = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    combined.set(chunk, offset);
    offset += chunk.byteLength;
  }
  try {
    return { ok: true, data: JSON.parse(new TextDecoder().decode(combined)) };
  } catch {
    return { ok: false, status: 400, error: "Invalid JSON request body" };
  }
}

async function resolveGoogleDriveAccessToken(env) {
  const now = Date.now();
  if (cachedDriveToken.accessToken && now + 60_000 < cachedDriveToken.expiresAtMs) {
    return cachedDriveToken.accessToken;
  }

  const clientId = (env.GOOGLE_DRIVE_CLIENT_ID || "").trim();
  const clientSecret = (env.GOOGLE_DRIVE_CLIENT_SECRET || "").trim();
  let refreshToken = (env.GOOGLE_DRIVE_REFRESH_TOKEN || "").trim();

  if (!refreshToken && env.RCLONE_TOKEN_JSON) {
    try {
      const parsedToken = JSON.parse(env.RCLONE_TOKEN_JSON);
      if (parsedToken && parsedToken.refresh_token) {
        refreshToken = String(parsedToken.refresh_token).trim();
      }
    } catch {
      // ignore malformed RCLONE_TOKEN_JSON
    }
  }

  if (clientId && clientSecret && refreshToken) {
    const form = new URLSearchParams();
    form.set("client_id", clientId);
    form.set("client_secret", clientSecret);
    form.set("refresh_token", refreshToken);
    form.set("grant_type", "refresh_token");

    const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: form.toString()
    });
    if (tokenResp.ok) {
      const data = await tokenResp.json();
      if (data && data.access_token) {
        const expiresInSec = Number(data.expires_in || 3500);
        cachedDriveToken = {
          accessToken: String(data.access_token),
          expiresAtMs: now + Math.max(expiresInSec - 60, 60) * 1000
        };
        return cachedDriveToken.accessToken;
      }
    }
  }

  if (env.GOOGLE_DRIVE_BEARER_TOKEN) {
    return String(env.GOOGLE_DRIVE_BEARER_TOKEN).trim();
  }
  return "";
}

async function lookupManifestFileIdOnDrive(accessToken, channel = "") {
  if (!accessToken) return "";
  const targetName =
    channel === "release" || channel === "debug" ? `update-${channel}.json` : "update.json";
  const q = `name = '${targetName}' and trashed = false`;
  const searchUrl = `https://www.googleapis.com/drive/v3/files?q=${encodeURIComponent(q)}&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,name,modifiedTime)`;
  const resp = await fetch(searchUrl, {
    method: "GET",
    headers: { Authorization: `Bearer ${accessToken}` }
  });
  if (!resp.ok) return "";
  const data = await resp.json();
  const files = Array.isArray(data?.files) ? data.files : [];
  return files[0]?.id ? String(files[0].id).trim() : "";
}

function getPinnedManifestFileId(env, channel) {
  if (channel === "debug" && env.UPDATE_MANIFEST_DEBUG_DRIVE_FILE_ID) {
    return String(env.UPDATE_MANIFEST_DEBUG_DRIVE_FILE_ID).trim();
  }
  if (channel === "release" && env.UPDATE_MANIFEST_RELEASE_DRIVE_FILE_ID) {
    return String(env.UPDATE_MANIFEST_RELEASE_DRIVE_FILE_ID).trim();
  }
  return String(env.UPDATE_MANIFEST_DRIVE_FILE_ID || "").trim();
}

export function extractConfirmedDriveDownloadUrl(html, fileId) {
  const actionMatch = /action=["'](https:\/\/drive\.usercontent\.google\.com\/download[^"']*)["']/i.exec(html);
  const idMatch = /name=["']id["']\s+value=["']([^"']+)["']/i.exec(html);
  const confirmMatch = /name=["']confirm["']\s+value=["']([^"']+)["']/i.exec(html);
  const uuidMatch = /name=["']uuid["']\s+value=["']([^"']+)["']/i.exec(html);

  const resolvedId = (idMatch && idMatch[1]) || fileId;
  const confirmVal = (confirmMatch && confirmMatch[1]) || "t";
  const uuidVal = (uuidMatch && uuidMatch[1]) || "";

  if (actionMatch || uuidVal) {
    const base = actionMatch ? actionMatch[1].split("?")[0] : "https://drive.usercontent.google.com/download";
    let confirmed = `${base}?id=${encodeURIComponent(resolvedId)}&export=download&confirm=${encodeURIComponent(confirmVal)}`;
    if (uuidVal) {
      confirmed += `&uuid=${encodeURIComponent(uuidVal)}`;
    }
    return confirmed;
  }
  return "";
}

async function fetchGoogleDriveFileResponse(env, fileId, rangeHeader = null) {
  const cleanId = String(fileId || "").trim();
  if (!DRIVE_FILE_ID_REGEX.test(cleanId)) {
    return jsonResponse({ error: "Invalid Google Drive fileId" }, 400);
  }

  const accessToken = await resolveGoogleDriveAccessToken(env);
  const driveApiKey = (env.GOOGLE_DRIVE_API_KEY || "").trim();

  const requestHeaders = {};
  if (rangeHeader && /^bytes=\d+-\d*$/i.test(rangeHeader.trim())) {
    requestHeaders["Range"] = rangeHeader.trim();
  }

  if (accessToken) {
    requestHeaders["Authorization"] = `Bearer ${accessToken}`;
    const apiUrl = `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(cleanId)}?alt=media`;
    return fetch(apiUrl, { method: "GET", headers: requestHeaders, redirect: "follow" });
  }

  if (driveApiKey) {
    const apiUrl = `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(cleanId)}?alt=media&key=${encodeURIComponent(driveApiKey)}`;
    return fetch(apiUrl, { method: "GET", headers: requestHeaders, redirect: "follow" });
  }

  const directUrl = `https://drive.usercontent.google.com/download?id=${encodeURIComponent(cleanId)}&export=download&confirm=t`;
  const initialResp = await fetch(directUrl, { method: "GET", headers: requestHeaders, redirect: "follow" });
  const contentType = (initialResp.headers.get("Content-Type") || "").toLowerCase();
  if (initialResp.ok && contentType.includes("text/html")) {
    const html = await initialResp.text();
    const confirmedUrl = extractConfirmedDriveDownloadUrl(html, cleanId);
    if (confirmedUrl) {
      return fetch(confirmedUrl, { method: "GET", headers: requestHeaders, redirect: "follow" });
    }
    return jsonResponse(
      { error: "Upstream Drive returned HTML instead of file content. Configure Drive OAuth secrets." },
      502
    );
  }
  return initialResp;
}

export function resolveAllowedApkIds(env) {
  const raw = String(env.ALLOWED_APK_FILE_IDS || "").trim();
  const ids = new Set();
  if (!raw) return ids;
  for (const part of raw.split(",")) {
    const cleaned = part.trim();
    if (DRIVE_FILE_ID_REGEX.test(cleaned)) ids.add(cleaned);
  }
  return ids;
}

async function resolveActiveManifestApkIds(env) {
  const now = Date.now();
  if (cachedManifestApkIds.ids.size > 0 && now < cachedManifestApkIds.expiresAtMs) {
    return cachedManifestApkIds.ids;
  }
  const ids = resolveAllowedApkIds(env);
  const channels = ["", "debug", "release"];
  const accessToken = await resolveGoogleDriveAccessToken(env);
  const checkedManifestIds = new Set();

  for (const channel of channels) {
    let manifestFileId = getPinnedManifestFileId(env, channel);
    if (!manifestFileId && accessToken) {
      manifestFileId = await lookupManifestFileIdOnDrive(accessToken, channel);
    }
    if (!manifestFileId || checkedManifestIds.has(manifestFileId)) continue;
    checkedManifestIds.add(manifestFileId);
    try {
      const resp = await fetchGoogleDriveFileResponse(env, manifestFileId);
      if (resp.ok) {
        const parsed = await resp.json();
        const apkId = String(parsed?.apkFileId || "").trim();
        if (DRIVE_FILE_ID_REGEX.test(apkId)) {
          ids.add(apkId);
        }
      }
    } catch {
      // keep remaining channels resolvable
    }
  }
  cachedManifestApkIds = { ids, expiresAtMs: now + MANIFEST_CACHE_TTL_MS };
  return ids;
}

function buildGeminiContents(prompt, history) {
  const contents = [];
  if (Array.isArray(history)) {
    for (const msg of history.slice(-30)) {
      if (!msg || typeof msg.content !== "string") continue;
      const text = msg.content.trim();
      if (!text) continue;
      const rawRole = String(msg.role || "user").toLowerCase();
      const role = rawRole === "assistant" || rawRole === "model" ? "model" : "user";
      contents.push({ role, parts: [{ text }] });
    }
  }
  contents.push({ role: "user", parts: [{ text: prompt }] });
  return contents;
}

function buildOpenAiMessages(prompt, systemInstruction, history) {
  const messages = [];
  if (systemInstruction) messages.push({ role: "system", content: systemInstruction });
  if (Array.isArray(history)) {
    for (const msg of history.slice(-30)) {
      if (!msg || typeof msg.content !== "string") continue;
      const content = msg.content.trim();
      if (!content) continue;
      const rawRole = String(msg.role || "user").toLowerCase();
      const role = rawRole === "model" ? "assistant" : rawRole === "system" ? "user" : rawRole === "assistant" ? "assistant" : "user";
      messages.push({ role, content });
    }
  }
  messages.push({ role: "user", content: prompt });
  return messages;
}

async function callGeminiUnary(env, model, prompt, systemInstruction, history, maxOutputTokens, expectJson) {
  const apiKey = (env.GEMINI_API_KEY || "").trim();
  if (!apiKey) {
    return { ok: false, status: 503, error: "GEMINI_API_KEY secret is not configured in gateway." };
  }
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
  const body = {
    contents: buildGeminiContents(prompt, history),
    generationConfig: {
      maxOutputTokens: Math.min(Math.max(Number(maxOutputTokens) || 4096, 128), 32768),
      ...(expectJson ? { responseMimeType: "application/json" } : {})
    }
  };
  if (systemInstruction) {
    body.systemInstruction = { parts: [{ text: systemInstruction }] };
  }
  const upstream = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
    body: JSON.stringify(body)
  });
  const raw = await upstream.text();
  if (!upstream.ok) {
    return { ok: false, status: upstream.status, error: redactSecrets(raw.slice(0, 400)) };
  }
  const parsed = JSON.parse(raw);
  const parts = parsed?.candidates?.[0]?.content?.parts || [];
  const text = parts.map((p) => p?.text || "").join("");
  const usage = parsed?.usageMetadata || {};
  return {
    ok: true,
    provider: "GEMINI",
    model,
    text,
    usage: {
      promptTokens: usage.promptTokenCount || 0,
      outputTokens: usage.candidatesTokenCount || 0,
      totalTokens: usage.totalTokenCount || 0
    }
  };
}

function transformUpstreamSseToGatewaySse(upstreamBody, provider, model, wasFallback, extractDelta) {
  const encoder = new TextEncoder();
  const decoder = new TextDecoder();
  let buffer = "";

  const transformer = new TransformStream({
    transform(chunk, controller) {
      buffer += decoder.decode(chunk, { stream: true });
      const lines = buffer.split(/\r?\n/);
      buffer = lines.pop() ?? "";
      for (const line of lines) {
        const trimmed = line.trim();
        if (!trimmed.startsWith("data:")) continue;
        const dataStr = trimmed.slice(5).trim();
        if (!dataStr || dataStr === "[DONE]") continue;
        try {
          const parsed = JSON.parse(dataStr);
          const delta = extractDelta(parsed);
          if (delta) {
            const eventPayload = JSON.stringify({
              delta,
              provider,
              model: parsed?.model || model,
              wasFallback
            });
            controller.enqueue(encoder.encode(`data: ${eventPayload}\n\n`));
          }
        } catch {
          // ignore non-JSON keepalive lines
        }
      }
    },
    flush(controller) {
      const donePayload = JSON.stringify({
        delta: "",
        provider,
        model,
        wasFallback,
        finishReason: "STOP"
      });
      controller.enqueue(encoder.encode(`data: ${donePayload}\n\ndata: [DONE]\n\n`));
    }
  });

  return upstreamBody.pipeThrough(transformer);
}

async function callGeminiStream(env, model, prompt, systemInstruction, history, maxOutputTokens, wasFallback) {
  const apiKey = (env.GEMINI_API_KEY || "").trim();
  if (!apiKey) {
    return { ok: false, status: 503, error: "GEMINI_API_KEY secret is not configured in gateway." };
  }
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:streamGenerateContent?alt=sse`;
  const body = {
    contents: buildGeminiContents(prompt, history),
    generationConfig: {
      maxOutputTokens: Math.min(Math.max(Number(maxOutputTokens) || 4096, 128), 32768)
    }
  };
  if (systemInstruction) {
    body.systemInstruction = { parts: [{ text: systemInstruction }] };
  }
  const upstream = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
    body: JSON.stringify(body)
  });
  if (!upstream.ok || !upstream.body) {
    const raw = await upstream.text().catch(() => "");
    return { ok: false, status: upstream.status || 502, error: redactSecrets(raw.slice(0, 400)) };
  }
  const sseStream = transformUpstreamSseToGatewaySse(
    upstream.body,
    "GEMINI",
    model,
    wasFallback,
    (parsed) => (parsed?.candidates?.[0]?.content?.parts || []).map((p) => p?.text || "").join("")
  );
  return { ok: true, provider: "GEMINI", model, stream: sseStream };
}

async function callOpenAiCompatibleUnary(baseUrl, apiKey, providerName, model, prompt, systemInstruction, history, maxOutputTokens) {
  if (!apiKey) {
    return { ok: false, status: 503, error: `${providerName} secret is not configured in gateway.` };
  }
  const upstream = await fetch(`${baseUrl}/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${apiKey}` },
    body: JSON.stringify({
      model,
      messages: buildOpenAiMessages(prompt, systemInstruction, history),
      max_tokens: Math.min(Math.max(Number(maxOutputTokens) || 4096, 128), 8192)
    })
  });
  const raw = await upstream.text();
  if (!upstream.ok) {
    return { ok: false, status: upstream.status, error: redactSecrets(raw.slice(0, 400)) };
  }
  const parsed = JSON.parse(raw);
  const text = parsed?.choices?.[0]?.message?.content || "";
  const u = parsed?.usage || {};
  return {
    ok: true,
    provider: providerName,
    model: parsed?.model || model,
    text,
    usage: {
      promptTokens: u.prompt_tokens || 0,
      outputTokens: u.completion_tokens || 0,
      totalTokens: u.total_tokens || 0
    }
  };
}

async function callOpenAiCompatibleStream(baseUrl, apiKey, providerName, model, prompt, systemInstruction, history, maxOutputTokens, wasFallback) {
  if (!apiKey) {
    return { ok: false, status: 503, error: `${providerName} secret is not configured in gateway.` };
  }
  const upstream = await fetch(`${baseUrl}/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${apiKey}` },
    body: JSON.stringify({
      model,
      stream: true,
      messages: buildOpenAiMessages(prompt, systemInstruction, history),
      max_tokens: Math.min(Math.max(Number(maxOutputTokens) || 4096, 128), 8192)
    })
  });
  if (!upstream.ok || !upstream.body) {
    const raw = await upstream.text().catch(() => "");
    return { ok: false, status: upstream.status || 502, error: redactSecrets(raw.slice(0, 400)) };
  }
  const sseStream = transformUpstreamSseToGatewaySse(
    upstream.body,
    providerName,
    model,
    wasFallback,
    (parsed) => parsed?.choices?.[0]?.delta?.content || ""
  );
  return { ok: true, provider: providerName, model, stream: sseStream };
}

export default {
  async fetch(request, env) {
    try {
      const url = new URL(request.url);
      if (request.method === "GET" && url.pathname === "/health") {
        return jsonResponse({ status: "ok", service: "scholarai-hybrid-gateway" });
      }

      const clientIp = getClientIp(request);

      // Controlled In-App Auto-Update Manifest Endpoint
      if (request.method === "GET" && url.pathname === "/v1/update/manifest") {
        const authResult = authorizeUpdateEndpoint(request, env);
        if (!authResult.ok) {
          return jsonResponse({ error: authResult.error }, authResult.status);
        }
        const updateLimit = Number(env.UPDATE_RATE_LIMIT_PER_MIN || DEFAULT_UPDATE_RATE_LIMIT_PER_MIN);
        const rl = checkRateLimit(`upd:${clientIp}`, updateLimit);
        if (!rl.allowed) {
          return jsonResponse({ error: "Rate limit exceeded" }, 429, { "Retry-After": String(rl.retryAfterSec) });
        }

        const channel = (url.searchParams.get("channel") || "").trim().toLowerCase();
        // Never accept arbitrary client-supplied manifest fileId (prevents IDOR).
        let manifestFileId = getPinnedManifestFileId(env, channel);
        if (!manifestFileId) {
          const token = await resolveGoogleDriveAccessToken(env);
          manifestFileId = await lookupManifestFileIdOnDrive(token, channel);
        }
        if (!manifestFileId) {
          return jsonResponse(
            { error: "Update manifest File ID could not be resolved. Configure server-side Drive secrets." },
            404
          );
        }
        const upstream = await fetchGoogleDriveFileResponse(env, manifestFileId);
        const raw = await upstream.text();
        if (!upstream.ok) {
          return jsonResponse({ error: redactSecrets(raw.slice(0, 300)) }, upstream.status);
        }
        try {
          const parsed = JSON.parse(raw);
          if (parsed && parsed.apkFileId && DRIVE_FILE_ID_REGEX.test(String(parsed.apkFileId).trim())) {
            const cleanApkId = String(parsed.apkFileId).trim();
            cachedManifestApkIds.ids.add(cleanApkId);
            cachedManifestApkIds.expiresAtMs = Date.now() + MANIFEST_CACHE_TTL_MS;
            parsed.downloadUrl = `${url.origin}/v1/update/download?fileId=${encodeURIComponent(cleanApkId)}`;
          }
          return jsonResponse(parsed, 200);
        } catch {
          return jsonResponse({ error: "Upstream update.json is not valid JSON" }, 502);
        }
      }

      // Controlled In-App Auto-Update APK Binary Streaming Endpoint (Supports HTTP Range 206)
      if (request.method === "GET" && url.pathname === "/v1/update/download") {
        const authResult = authorizeUpdateEndpoint(request, env);
        if (!authResult.ok) {
          return jsonResponse({ error: authResult.error }, authResult.status);
        }
        const updateLimit = Number(env.UPDATE_RATE_LIMIT_PER_MIN || DEFAULT_UPDATE_RATE_LIMIT_PER_MIN);
        const rl = checkRateLimit(`upd-dl:${clientIp}`, updateLimit);
        if (!rl.allowed) {
          return jsonResponse({ error: "Rate limit exceeded" }, 429, { "Retry-After": String(rl.retryAfterSec) });
        }

        const apkFileId = (url.searchParams.get("fileId") || "").trim();
        if (!DRIVE_FILE_ID_REGEX.test(apkFileId)) {
          return jsonResponse({ error: "Invalid or missing fileId query parameter" }, 400);
        }

        // Enforce strict allowlist against active manifest apkFileId / ALLOWED_APK_FILE_IDS (prevents IDOR)
        const allowedApkIds = await resolveActiveManifestApkIds(env);
        if (!allowedApkIds.has(apkFileId)) {
          return jsonResponse({ error: "Requested fileId is not authorized for download" }, 403);
        }

        const rangeHeader = request.headers.get("Range");
        const upstream = await fetchGoogleDriveFileResponse(env, apkFileId, rangeHeader);
        if (!upstream.ok && upstream.status !== 206) {
          const errText = await upstream.text();
          return jsonResponse({ error: redactSecrets(errText.slice(0, 300)) }, upstream.status);
        }
        const upstreamType = (upstream.headers.get("Content-Type") || "").toLowerCase();
        if (upstreamType.includes("text/html")) {
          return jsonResponse(
            { error: "Upstream returned HTML instead of an APK binary. Verify private Drive OAuth credentials." },
            502
          );
        }
        const responseHeaders = new Headers();
        responseHeaders.set("Content-Type", "application/vnd.android.package-archive");
        responseHeaders.set("Cache-Control", "no-store");
        responseHeaders.set("X-Content-Type-Options", "nosniff");
        responseHeaders.set("Accept-Ranges", "bytes");
        const contentLen = upstream.headers.get("Content-Length");
        if (contentLen) responseHeaders.set("Content-Length", contentLen);
        const contentRange = upstream.headers.get("Content-Range");
        if (contentRange) responseHeaders.set("Content-Range", contentRange);
        return new Response(upstream.body, {
          status: upstream.status,
          headers: responseHeaders
        });
      }

      if (request.method !== "POST" || (url.pathname !== "/v1/generate" && url.pathname !== "/v1/stream")) {
        return jsonResponse({ error: "Not Found" }, 404);
      }

      // Fail-closed AI gateway auth (shared bearer token OR verified Firebase Auth ID token)
      const aiAuth = await authorizeAiEndpoint(request, env);
      if (!aiAuth.ok) {
        return jsonResponse({ error: aiAuth.error }, aiAuth.status);
      }

      const aiLimit = Number(env.RATE_LIMIT_PER_MIN || DEFAULT_AI_RATE_LIMIT_PER_MIN);
      const ipRl = checkRateLimit(`ai-ip:${clientIp}`, aiLimit);
      if (!ipRl.allowed) {
        return jsonResponse({ error: "Rate limit exceeded" }, 429, { "Retry-After": String(ipRl.retryAfterSec) });
      }
      if (aiAuth.principal && aiAuth.principal !== "service_token") {
        const userRl = checkRateLimit(`ai-user:${aiAuth.principal}`, aiLimit);
        if (!userRl.allowed) {
          return jsonResponse({ error: "User rate limit exceeded" }, 429, { "Retry-After": String(userRl.retryAfterSec) });
        }
      }

      const maxBodyBytes = Number(env.MAX_REQUEST_BODY_BYTES || DEFAULT_MAX_BODY_BYTES);
      const bodyResult = await readJsonWithSizeLimit(request, maxBodyBytes);
      if (!bodyResult.ok) {
        return jsonResponse({ error: bodyResult.error }, bodyResult.status);
      }
      const payload = bodyResult.data || {};

      const provider = String(payload.provider || "GEMINI").toUpperCase();
      const model = String(payload.model || "gemini-2.5-flash").trim();
      const prompt = String(payload.prompt || "").trim();
      const systemInstruction = String(payload.systemInstruction || "").trim();
      const allowFallback = Boolean(payload.allowFallback);
      const maxOutputTokens = Number(payload.maxOutputTokens || 4096);
      const expectJson = Boolean(payload.expectJson);
      const history = Array.isArray(payload.history) ? payload.history : [];

      if (!prompt) {
        return jsonResponse({ error: "Prompt must not be empty" }, 400);
      }
      if (!SAFE_MODEL_REGEX.test(model)) {
        return jsonResponse({ error: "Invalid model identifier" }, 400);
      }

      const routes = [{ provider, model, isFallback: false }];
      if (provider === "GEMINI" && allowFallback) {
        if (env.GROQ_API_KEY) {
          routes.push({ provider: "GROQ", model: "llama-3.3-70b-versatile", isFallback: true });
        }
        if (env.OPENROUTER_API_KEY) {
          routes.push({ provider: "OPENROUTER", model: "qwen/qwen-2.5-72b-instruct:free", isFallback: true });
        }
      }

      const isStream = url.pathname === "/v1/stream";
      let lastFailure = { status: 503, error: "No upstream provider available" };

      for (const route of routes) {
        let res;
        if (route.provider === "GEMINI") {
          res = isStream
            ? await callGeminiStream(env, route.model, prompt, systemInstruction, history, maxOutputTokens, route.isFallback)
            : await callGeminiUnary(env, route.model, prompt, systemInstruction, history, maxOutputTokens, expectJson);
        } else if (route.provider === "GROQ") {
          res = isStream
            ? await callOpenAiCompatibleStream("https://api.groq.com/openai/v1", (env.GROQ_API_KEY || "").trim(), "GROQ", route.model, prompt, systemInstruction, history, maxOutputTokens, route.isFallback)
            : await callOpenAiCompatibleUnary("https://api.groq.com/openai/v1", (env.GROQ_API_KEY || "").trim(), "GROQ", route.model, prompt, systemInstruction, history, maxOutputTokens);
        } else if (route.provider === "OPENROUTER") {
          res = isStream
            ? await callOpenAiCompatibleStream("https://openrouter.ai/api/v1", (env.OPENROUTER_API_KEY || "").trim(), "OPENROUTER", route.model, prompt, systemInstruction, history, maxOutputTokens, route.isFallback)
            : await callOpenAiCompatibleUnary("https://openrouter.ai/api/v1", (env.OPENROUTER_API_KEY || "").trim(), "OPENROUTER", route.model, prompt, systemInstruction, history, maxOutputTokens);
        } else {
          return jsonResponse({ error: `Unsupported provider: ${route.provider}` }, 400);
        }

        if (res.ok) {
          if (isStream) {
            return new Response(res.stream, {
              status: 200,
              headers: {
                "Content-Type": "text/event-stream; charset=utf-8",
                "Cache-Control": "no-cache",
                "X-Content-Type-Options": "nosniff",
                "X-ScholarAI-Provider-Used": res.provider,
                "X-ScholarAI-Model-Used": res.model
              }
            });
          }
          return jsonResponse(
            {
              text: res.text,
              provider: res.provider,
              model: res.model,
              wasFallback: route.isFallback,
              usage: res.usage
            },
            200,
            {
              "X-ScholarAI-Provider-Used": res.provider,
              "X-ScholarAI-Model-Used": res.model
            }
          );
        }

        lastFailure = res;
        if (res.status === 400 || res.status === 401 || res.status === 403) {
          break;
        }
      }

      return jsonResponse(
        { error: redactSecrets(lastFailure.error), providerRequested: provider },
        lastFailure.status || 502
      );
    } catch (err) {
      return jsonResponse({ error: redactSecrets(err?.message || "Internal gateway error") }, 500);
    }
  }
};
