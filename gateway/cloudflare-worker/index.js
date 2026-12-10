/**
 * ScholarAI Hybrid AI Gateway & Controlled Auto-Update Proxy — Cloudflare Workers ($0 Free Tier)
 *
 * Security & Architecture Guarantees:
 * - Zero API keys or Google Drive credentials are ever shipped in the Android APK.
 * - Supports private Google Drive access for `/v1/update/manifest` and `/v1/update/download`
 *   using OAuth2 Refresh Token exchange (`GOOGLE_DRIVE_CLIENT_ID`, `GOOGLE_DRIVE_CLIENT_SECRET`,
 *   `GOOGLE_DRIVE_REFRESH_TOKEN` — the same credentials used in rclone.conf) with in-memory
 *   access token caching, so the Google Drive folder does NOT need to be exposed publicly.
 * - Also supports public/shared Google Drive files with automatic virus-scan HTML confirmation
 *   page resolution (`drive.usercontent.google.com/download?...&confirm=t&uuid=...`),
 *   streaming binary pass-through, and HTTP `Range` (`206 Partial Content`) resumable downloads.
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

let cachedDriveToken = {
  accessToken: "",
  expiresAtMs: 0
};

function redactSecrets(text) {
  let out = String(text || "");
  for (const rx of SECRET_REGEXES) {
    out = out.replace(rx, "[REDACTED]");
  }
  return out;
}

function jsonResponse(payload, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...extraHeaders
    }
  });
}

function isAuthorizedForUpdateEndpoints(request, env) {
  const requiredToken = (env.UPDATE_CLIENT_TOKEN || "").trim();
  if (!requiredToken) {
    return true;
  }
  const authHeader = request.headers.get("Authorization") || "";
  const customHeader = request.headers.get("X-ScholarAI-Update-Token") || "";
  return authHeader === `Bearer ${requiredToken}` || customHeader === requiredToken;
}

/**
 * Obtains a valid Google Drive OAuth2 Bearer access token by exchanging the configured
 * refresh token (`GOOGLE_DRIVE_CLIENT_ID`, `GOOGLE_DRIVE_CLIENT_SECRET`, `GOOGLE_DRIVE_REFRESH_TOKEN`)
 * or reading `RCLONE_TOKEN_JSON` / `GOOGLE_DRIVE_BEARER_TOKEN`.
 */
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

/**
 * Resolves the latest `update.json` (or `update-debug.json` / `update-release.json`) File ID
 * from Google Drive API v3 when `UPDATE_MANIFEST_DRIVE_FILE_ID` is not hardcoded.
 */
async function lookupManifestFileIdOnDrive(env, accessToken, channel = "") {
  if (!accessToken) return "";
  const targetName = channel === "release" || channel === "debug"
    ? `update-${channel}.json`
    : "update.json";
  const q = `name = '${targetName}' and trashed = false`;
  const searchUrl = `https://www.googleapis.com/drive/v3/files?q=${encodeURIComponent(q)}&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,name,modifiedTime)`;
  const resp = await fetch(searchUrl, {
    method: "GET",
    headers: { "Authorization": `Bearer ${accessToken}` }
  });
  if (!resp.ok) return "";
  const data = await resp.json();
  const files = Array.isArray(data?.files) ? data.files : [];
  return files[0]?.id ? String(files[0].id).trim() : "";
}

/**
 * Parses Google Drive's HTML virus-scan warning page for large files (>25MB) and constructs
 * the confirmed `drive.usercontent.google.com/download` URL.
 */
function extractConfirmedDriveDownloadUrl(html, fileId) {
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

/**
 * Fetches a file from Google Drive by `fileId` with full support for:
 * 1. Private files via OAuth2 Bearer token (`drive/v3/files/<fileId>?alt=media`).
 * 2. Scoped API Key (`drive/v3/files/<fileId>?alt=media&key=...`).
 * 3. Direct public download (`drive.usercontent.google.com/download`) with automatic
 *    large-file confirmation HTML redirect handling and HTTP `Range` forwarding.
 */
async function fetchGoogleDriveFileResponse(env, fileId, rangeHeader = null) {
  const cleanId = String(fileId || "").trim();
  if (!/^[A-Za-z0-9_\-]{10,128}$/.test(cleanId)) {
    return jsonResponse({ error: "Invalid Google Drive fileId" }, 400);
  }

  const accessToken = await resolveGoogleDriveAccessToken(env);
  const driveApiKey = (env.GOOGLE_DRIVE_API_KEY || "").trim();

  const requestHeaders = {};
  if (rangeHeader && /^bytes=\d+-\d*$/i.test(rangeHeader.trim())) {
    requestHeaders["Range"] = rangeHeader.trim();
  }

  // Path 1: Authenticated Drive API v3 (works for private Google Drive files + supports Range!)
  if (accessToken) {
    requestHeaders["Authorization"] = `Bearer ${accessToken}`;
    const apiUrl = `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(cleanId)}?alt=media`;
    return fetch(apiUrl, {
      method: "GET",
      headers: requestHeaders,
      redirect: "follow"
    });
  }

  // Path 2: Google Drive API v3 with API Key (works for shared files + supports Range)
  if (driveApiKey) {
    const apiUrl = `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(cleanId)}?alt=media&key=${encodeURIComponent(driveApiKey)}`;
    return fetch(apiUrl, {
      method: "GET",
      headers: requestHeaders,
      redirect: "follow"
    });
  }

  // Path 3: Public download URL with automatic virus-scan confirmation page resolution
  const directUrl = `https://drive.usercontent.google.com/download?id=${encodeURIComponent(cleanId)}&export=download&confirm=t`;
  const initialResp = await fetch(directUrl, {
    method: "GET",
    headers: requestHeaders,
    redirect: "follow"
  });

  const contentType = (initialResp.headers.get("Content-Type") || "").toLowerCase();
  if (initialResp.ok && contentType.includes("text/html")) {
    const html = await initialResp.text();
    const confirmedUrl = extractConfirmedDriveDownloadUrl(html, cleanId);
    if (confirmedUrl) {
      return fetch(confirmedUrl, {
        method: "GET",
        headers: requestHeaders,
        redirect: "follow"
      });
    }
    return jsonResponse(
      {
        error: "Google Drive returned an HTML login/permission page instead of file content. Configure GOOGLE_DRIVE_CLIENT_ID / GOOGLE_DRIVE_CLIENT_SECRET / GOOGLE_DRIVE_REFRESH_TOKEN in Cloudflare Worker secrets for private Drive access."
      },
      502
    );
  }

  return initialResp;
}

async function callGeminiUnary(env, model, prompt, systemInstruction, maxOutputTokens, expectJson) {
  const apiKey = (env.GEMINI_API_KEY || "").trim();
  if (!apiKey) {
    return { ok: false, status: 503, error: "GEMINI_API_KEY secret is not configured in gateway." };
  }
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
  const combinedPrompt = systemInstruction ? `${systemInstruction}\n\n${prompt}` : prompt;
  const body = {
    contents: [{ role: "user", parts: [{ text: combinedPrompt }] }],
    generationConfig: {
      maxOutputTokens: Math.min(Math.max(Number(maxOutputTokens) || 4096, 128), 32768),
      ...(expectJson ? { responseMimeType: "application/json" } : {})
    }
  };
  const upstream = await fetch(url, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-goog-api-key": apiKey
    },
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

async function callOpenAiCompatibleUnary(baseUrl, apiKey, providerName, model, prompt, systemInstruction, history, maxOutputTokens) {
  if (!apiKey) {
    return { ok: false, status: 503, error: `${providerName} secret is not configured in gateway.` };
  }
  const messages = [];
  if (systemInstruction) messages.push({ role: "system", content: systemInstruction });
  if (Array.isArray(history)) {
    for (const msg of history) {
      if (msg && msg.role && msg.content) {
        messages.push({ role: msg.role, content: String(msg.content) });
      }
    }
  }
  messages.push({ role: "user", content: prompt });

  const upstream = await fetch(`${baseUrl}/chat/completions`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "Authorization": `Bearer ${apiKey}`
    },
    body: JSON.stringify({
      model,
      messages,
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

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse({ status: "ok", service: "scholarai-hybrid-gateway" });
    }

    // Controlled In-App Auto-Update Manifest Endpoint
    if (request.method === "GET" && url.pathname === "/v1/update/manifest") {
      if (!isAuthorizedForUpdateEndpoints(request, env)) {
        return jsonResponse({ error: "Unauthorized" }, 401);
      }
      const channel = (url.searchParams.get("channel") || "").trim().toLowerCase();
      let manifestFileId = (url.searchParams.get("fileId") || env.UPDATE_MANIFEST_DRIVE_FILE_ID || "").trim();
      if (!manifestFileId) {
        const token = await resolveGoogleDriveAccessToken(env);
        manifestFileId = await lookupManifestFileIdOnDrive(env, token, channel);
      }
      if (!manifestFileId) {
        return jsonResponse(
          {
            error: "Update manifest File ID could not be resolved. Set UPDATE_MANIFEST_DRIVE_FILE_ID or Google Drive OAuth secrets."
          },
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
        // Rewrite downloadUrl to point back to this gateway's controlled /v1/update/download route
        if (parsed && parsed.apkFileId) {
          parsed.downloadUrl = `${url.origin}/v1/update/download?fileId=${encodeURIComponent(String(parsed.apkFileId).trim())}`;
        }
        return jsonResponse(parsed, 200);
      } catch {
        return jsonResponse({ error: "Upstream update.json is not valid JSON" }, 502);
      }
    }

    // Controlled In-App Auto-Update APK Binary Streaming Endpoint (Supports HTTP Range 206)
    if (request.method === "GET" && url.pathname === "/v1/update/download") {
      if (!isAuthorizedForUpdateEndpoints(request, env)) {
        return jsonResponse({ error: "Unauthorized" }, 401);
      }
      const apkFileId = (url.searchParams.get("fileId") || "").trim();
      if (!apkFileId) {
        return jsonResponse({ error: "Missing fileId query parameter" }, 400);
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

    // Optional shared gateway bearer token validation (stored in Worker Secret GATEWAY_CLIENT_TOKEN)
    if (env.GATEWAY_CLIENT_TOKEN) {
      const auth = request.headers.get("Authorization") || "";
      if (auth !== `Bearer ${env.GATEWAY_CLIENT_TOKEN}`) {
        return jsonResponse({ error: "Unauthorized" }, 401);
      }
    }

    let payload;
    try {
      payload = await request.json();
    } catch {
      return jsonResponse({ error: "Invalid JSON request body" }, 400);
    }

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

    const routes = [{ provider, model, isFallback: false }];
    if (provider === "GEMINI" && allowFallback) {
      if (env.GROQ_API_KEY) {
        routes.push({ provider: "GROQ", model: "llama-3.3-70b-versatile", isFallback: true });
      }
      if (env.OPENROUTER_API_KEY) {
        routes.push({ provider: "OPENROUTER", model: "qwen/qwen-2.5-72b-instruct:free", isFallback: true });
      }
    }

    let lastFailure = { status: 503, error: "No upstream provider available" };
    for (const route of routes) {
      let res;
      if (route.provider === "GEMINI") {
        res = await callGeminiUnary(env, route.model, prompt, systemInstruction, maxOutputTokens, expectJson);
      } else if (route.provider === "GROQ") {
        res = await callOpenAiCompatibleUnary(
          "https://api.groq.com/openai/v1",
          (env.GROQ_API_KEY || "").trim(),
          "GROQ",
          route.model,
          prompt,
          systemInstruction,
          history,
          maxOutputTokens
        );
      } else if (route.provider === "OPENROUTER") {
        res = await callOpenAiCompatibleUnary(
          "https://openrouter.ai/api/v1",
          (env.OPENROUTER_API_KEY || "").trim(),
          "OPENROUTER",
          route.model,
          prompt,
          systemInstruction,
          history,
          maxOutputTokens
        );
      } else {
        return jsonResponse({ error: `Unsupported provider: ${route.provider}` }, 400);
      }

      if (res.ok) {
        if (url.pathname === "/v1/stream") {
          const encoder = new TextEncoder();
          const bodyStream = new ReadableStream({
            start(controller) {
              const eventPayload = JSON.stringify({
                delta: res.text,
                provider: res.provider,
                model: res.model,
                wasFallback: route.isFallback,
                finishReason: "STOP"
              });
              controller.enqueue(encoder.encode(`data: ${eventPayload}\n\ndata: [DONE]\n\n`));
              controller.close();
            }
          });
          return new Response(bodyStream, {
            status: 200,
            headers: {
              "Content-Type": "text/event-stream; charset=utf-8",
              "Cache-Control": "no-cache",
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
  }
};
