import { geminiText, toGatewayStream } from "./stream.mjs";

const SECRET_REGEXES = [
  /AIza[0-9A-Za-z_\-]{12,}/g,
  /gsk_[0-9A-Za-z_\-]{10,}/g,
  /sk-or-v1-[0-9A-Za-z_\-]{10,}/g,
  /sk-[0-9A-Za-z_\-]{12,}/g,
  /ya29\.[0-9A-Za-z_\-.]+/g,
  /1\/\/[0-9A-Za-z_\-.]+/g,
  /Bearer\s+[0-9A-Za-z_\-.:]{10,}/gi
];

export function redactSecrets(text) {
  let out = String(text || "");
  for (const rx of SECRET_REGEXES) {
    out = out.replace(rx, "[REDACTED]");
  }
  return out;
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

export async function callGemini(env, route, { prompt, systemInstruction, history, maxOutputTokens, expectJson, isStream }) {
  const { model, isFallback: wasFallback } = route;
  const apiKey = (env.GEMINI_API_KEY || "").trim();
  if (!apiKey) {
    return { ok: false, status: 503, error: "GEMINI_API_KEY secret is not configured in gateway." };
  }
  const endpoint = isStream ? "streamGenerateContent?alt=sse" : "generateContent";
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:${endpoint}`;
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
  if (isStream) {
    if (!upstream.ok || !upstream.body) {
      const raw = await upstream.text().catch(() => "");
      return { ok: false, status: upstream.ok ? 502 : upstream.status, error: redactSecrets(raw.slice(0, 400)) };
    }
    const sseStream = toGatewayStream(upstream.body, "GEMINI", model, wasFallback);
    return { ok: true, provider: "GEMINI", model, stream: sseStream };
  }
  const raw = await upstream.text();
  if (!upstream.ok) {
    return { ok: false, status: upstream.status, error: redactSecrets(raw.slice(0, 400)) };
  }
  const parsed = JSON.parse(raw);
  const text = geminiText(parsed);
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

export async function callOpenAiCompatible(env, route, { prompt, systemInstruction, history, maxOutputTokens, isStream }) {
  const { provider: providerName, model, isFallback: wasFallback } = route;
  const groq = providerName === "GROQ";
  const baseUrl = groq ? "https://api.groq.com/openai/v1" : "https://openrouter.ai/api/v1";
  const apiKey = ((groq ? env.GROQ_API_KEY : env.OPENROUTER_API_KEY) || "").trim();
  if (!apiKey) {
    return { ok: false, status: 503, error: `${providerName} secret is not configured in gateway.` };
  }
  const upstream = await fetch(`${baseUrl}/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${apiKey}` },
    body: JSON.stringify({
      model,
      ...(isStream ? { stream: true } : {}),
      messages: buildOpenAiMessages(prompt, systemInstruction, history),
      max_tokens: Math.min(Math.max(Number(maxOutputTokens) || 4096, 128), 8192)
    })
  });
  if (isStream) {
    if (!upstream.ok || !upstream.body) {
      const raw = await upstream.text().catch(() => "");
      return { ok: false, status: upstream.ok ? 502 : upstream.status, error: redactSecrets(raw.slice(0, 400)) };
    }
    const sseStream = toGatewayStream(upstream.body, providerName, model, wasFallback);
    return { ok: true, provider: providerName, model, stream: sseStream };
  }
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
