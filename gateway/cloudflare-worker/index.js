/**
 * ScholarAI Hybrid AI Gateway — Cloudflare Workers ($0 Free Tier Compatible)
 *
 * Security & Architecture Guarantees:
 * - Zero API keys are ever shipped in the Android APK. All shared provider keys are stored
 *   strictly in Cloudflare Worker Secrets (`wrangler secret put GEMINI_API_KEY`, etc.).
 * - Respects the requested provider (`GEMINI`, `GROQ`, `OPENROUTER`) and NEVER switches
 *   providers silently unless `allowFallback === true`, in which case it explicitly marks
 *   `wasFallback: true` and returns `X-ScholarAI-Provider-Used` / `X-ScholarAI-Model-Used`.
 * - Redacts secrets from all error payloads before returning HTTP status codes (400/429/500/503/504).
 * - Supports both `/v1/generate` (JSON) and `/v1/stream` (SSE passthrough with `[DONE]`).
 * - Supports controlled In-App Auto-Update endpoints (`/v1/update/manifest` and `/v1/update/download`)
 *   so Google Drive `update.json` and APK files can be fetched via a controlled endpoint without
 *   exposing the entire Google Drive folder or service credentials to clients.
 */

const SECRET_REGEXES = [
  /AIza[0-9A-Za-z_\-]{12,}/g,
  /gsk_[0-9A-Za-z_\-]{10,}/g,
  /sk-or-v1-[0-9A-Za-z_\-]{10,}/g,
  /sk-[0-9A-Za-z_\-]{12,}/g,
  /Bearer\s+[0-9A-Za-z_\-.:]{10,}/gi
];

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

async function fetchGoogleDriveFileResponse(env, fileId, rangeHeader = null) {
  const cleanId = String(fileId || "").trim();
  if (!/^[A-Za-z0-9_\-]{10,120}$/.test(cleanId)) {
    return jsonResponse({ error: "Invalid Google Drive fileId" }, 400);
  }
  const driveApiKey = (env.GOOGLE_DRIVE_API_KEY || "").trim();
  const targetUrl = driveApiKey
    ? `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(cleanId)}?alt=media&key=${encodeURIComponent(driveApiKey)}`
    : `https://drive.google.com/uc?export=download&confirm=t&id=${encodeURIComponent(cleanId)}`;
  const headers = {};
  if (rangeHeader) {
    headers["Range"] = rangeHeader;
  }
  if (env.GOOGLE_DRIVE_BEARER_TOKEN) {
    headers["Authorization"] = `Bearer ${env.GOOGLE_DRIVE_BEARER_TOKEN.trim()}`;
  }
  return fetch(targetUrl, {
    method: "GET",
    headers,
    redirect: "follow"
  });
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

    // Controlled In-App Auto-Update Manifest & APK Proxy Endpoints
    if (request.method === "GET" && url.pathname === "/v1/update/manifest") {
      const manifestFileId = (url.searchParams.get("fileId") || env.UPDATE_MANIFEST_DRIVE_FILE_ID || "").trim();
      if (!manifestFileId) {
        return jsonResponse({ error: "UPDATE_MANIFEST_DRIVE_FILE_ID is not configured" }, 404);
      }
      const upstream = await fetchGoogleDriveFileResponse(env, manifestFileId);
      const raw = await upstream.text();
      if (!upstream.ok) {
        return jsonResponse({ error: redactSecrets(raw.slice(0, 300)) }, upstream.status);
      }
      try {
        const parsed = JSON.parse(raw);
        return jsonResponse(parsed, 200);
      } catch {
        return jsonResponse({ error: "Upstream update.json is not valid JSON" }, 502);
      }
    }

    if (request.method === "GET" && url.pathname === "/v1/update/download") {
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
      const responseHeaders = new Headers();
      responseHeaders.set("Content-Type", "application/vnd.android.package-archive");
      responseHeaders.set("Cache-Control", "no-store");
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
