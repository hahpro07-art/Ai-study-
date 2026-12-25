import test from "node:test";
import assert from "node:assert/strict";
import worker, {
  redactSecrets,
  resetWorkerCachesForTest,
  timingSafeEqual,
  verifyFirebaseIdToken
} from "./index.js";

test("timingSafeEqual handles matches, mismatches, and empty inputs", () => {
  assert.equal(timingSafeEqual("secret-token-123", "secret-token-123"), true);
  assert.equal(timingSafeEqual("secret-token-123", "secret-token-124"), false);
  assert.equal(timingSafeEqual("short", "much-longer-token"), false);
  assert.equal(timingSafeEqual("", ""), false);
});

test("redactSecrets strips API keys, bearer tokens, and OAuth tokens", () => {
  const raw = "Failed AIzaSyDummyKeyValue123456 with Bearer eyJhbGciOiJSUzI1NiJ9.abc.def and ya29.a0AfH6SM";
  const redacted = redactSecrets(raw);
  assert.equal(redacted.includes("AIzaSy"), false);
  assert.equal(redacted.includes("eyJhbGciOiJSUzI1NiJ9"), false);
  assert.equal(redacted.includes("ya29."), false);
  assert.equal(redacted.includes("[REDACTED]"), true);
});

test("update endpoints fail closed when UPDATE_CLIENT_TOKEN is unset", async () => {
  resetWorkerCachesForTest();
  const req = new Request("https://worker.example.com/v1/update/manifest");
  const resp = await worker.fetch(req, {});
  assert.equal(resp.status, 503);
});

test("update endpoints reject wrong token with 401", async () => {
  resetWorkerCachesForTest();
  const req = new Request("https://worker.example.com/v1/update/manifest", {
    headers: { Authorization: "Bearer wrong-token" }
  });
  const resp = await worker.fetch(req, { UPDATE_CLIENT_TOKEN: "real-update-token" });
  assert.equal(resp.status, 401);
});

test("AI endpoints fail closed when neither GATEWAY_CLIENT_TOKEN nor FIREBASE_PROJECT_ID is set", async () => {
  resetWorkerCachesForTest();
  const req = new Request("https://worker.example.com/v1/generate", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ prompt: "Hello" })
  });
  const resp = await worker.fetch(req, {});
  assert.equal(resp.status, 503);
});

test("AI endpoint rejects oversized request bodies with 413", async () => {
  resetWorkerCachesForTest();
  const bigPrompt = "a".repeat(2048);
  const req = new Request("https://worker.example.com/v1/generate", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: "Bearer gw-token",
      "Content-Length": String(bigPrompt.length + 32)
    },
    body: JSON.stringify({ prompt: bigPrompt })
  });
  const resp = await worker.fetch(req, {
    GATEWAY_CLIENT_TOKEN: "gw-token",
    MAX_REQUEST_BODY_BYTES: "256"
  });
  assert.equal(resp.status, 413);
});

test("update download blocks unauthorized Drive fileId (IDOR prevention)", async () => {
  resetWorkerCachesForTest();
  const origFetch = globalThis.fetch;
  globalThis.fetch = async () => new Response(JSON.stringify({ apkFileId: "allowedApkFileId1234" }), { status: 200 });
  try {
    const req = new Request("https://worker.example.com/v1/update/download?fileId=evilArbitraryFileId99", {
      headers: { Authorization: "Bearer upd-secret" }
    });
    const resp = await worker.fetch(req, {
      UPDATE_CLIENT_TOKEN: "upd-secret",
      UPDATE_MANIFEST_DRIVE_FILE_ID: "manifestFileId123456",
      GOOGLE_DRIVE_API_KEY: "dummy-drive-key"
    });
    assert.equal(resp.status, 403);
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("update download forwards Range header and returns 206 for allowlisted apkFileId", async () => {
  resetWorkerCachesForTest();
  const origFetch = globalThis.fetch;
  let capturedRange = "";
  globalThis.fetch = async (url, init) => {
    capturedRange = init?.headers?.Range || "";
    return new Response(new Uint8Array([0x50, 0x4b, 0x03, 0x04]), {
      status: 206,
      headers: {
        "Content-Type": "application/octet-stream",
        "Content-Length": "4",
        "Content-Range": "bytes 0-3/100"
      }
    });
  };
  try {
    const req = new Request("https://worker.example.com/v1/update/download?fileId=allowedApkFileId1234", {
      headers: {
        Authorization: "Bearer upd-secret",
        Range: "bytes=0-3"
      }
    });
    const resp = await worker.fetch(req, {
      UPDATE_CLIENT_TOKEN: "upd-secret",
      ALLOWED_APK_FILE_IDS: "allowedApkFileId1234",
      GOOGLE_DRIVE_API_KEY: "dummy-drive-key"
    });
    assert.equal(resp.status, 206);
    assert.equal(capturedRange, "bytes=0-3");
    assert.equal(resp.headers.get("Content-Range"), "bytes 0-3/100");
    assert.equal(resp.headers.get("Content-Type"), "application/vnd.android.package-archive");
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("Gemini unary request sends separate systemInstruction and multi-turn contents history", async () => {
  resetWorkerCachesForTest();
  const origFetch = globalThis.fetch;
  let capturedBody = null;
  globalThis.fetch = async (url, init) => {
    capturedBody = JSON.parse(init.body);
    return new Response(
      JSON.stringify({
        candidates: [{ content: { parts: [{ text: "Osmosis is water movement." }] } }],
        usageMetadata: { promptTokenCount: 10, candidatesTokenCount: 5, totalTokenCount: 15 }
      }),
      { status: 200 }
    );
  };
  try {
    const req = new Request("https://worker.example.com/v1/generate", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer gw-token"
      },
      body: JSON.stringify({
        provider: "GEMINI",
        model: "gemini-2.5-flash",
        systemInstruction: "Be concise.",
        history: [
          { role: "user", content: "Hi" },
          { role: "assistant", content: "Hello!" }
        ],
        prompt: "Define osmosis"
      })
    });
    const resp = await worker.fetch(req, {
      GATEWAY_CLIENT_TOKEN: "gw-token",
      GEMINI_API_KEY: "AIzaFakeKeyForTest123456"
    });
    assert.equal(resp.status, 200);
    assert.equal(capturedBody.systemInstruction.parts[0].text, "Be concise.");
    assert.equal(capturedBody.contents.length, 3);
    assert.equal(capturedBody.contents[1].role, "model");
    assert.equal(capturedBody.contents[2].parts[0].text, "Define osmosis");
    const json = await resp.json();
    assert.equal(json.text, "Osmosis is water movement.");
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("Gemini /v1/stream emits incremental SSE chunks from upstream stream", async () => {
  resetWorkerCachesForTest();
  const origFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    assert.equal(String(url).includes(":streamGenerateContent?alt=sse"), true);
    const enc = new TextEncoder();
    const stream = new ReadableStream({
      start(controller) {
        controller.enqueue(enc.encode('data: {"candidates":[{"content":{"parts":[{"text":"Part 1 "}]}}]}\n\n'));
        controller.enqueue(enc.encode('data: {"candidates":[{"content":{"parts":[{"text":"Part 2"}]},"finishReason":"STOP"}]}\n\n'));
        controller.close();
      }
    });
    return new Response(stream, {
      status: 200,
      headers: { "Content-Type": "text/event-stream" }
    });
  };
  try {
    const req = new Request("https://worker.example.com/v1/stream", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer gw-token"
      },
      body: JSON.stringify({ provider: "GEMINI", prompt: "Stream test" })
    });
    const resp = await worker.fetch(req, {
      GATEWAY_CLIENT_TOKEN: "gw-token",
      GEMINI_API_KEY: "AIzaFakeKeyForTest123456"
    });
    assert.equal(resp.status, 200);
    assert.equal(resp.headers.get("Content-Type"), "text/event-stream; charset=utf-8");
    const bodyText = await resp.text();
    assert.equal(bodyText.includes('"delta":"Part 1 "'), true);
    assert.equal(bodyText.includes('"delta":"Part 2"'), true);
    assert.equal(bodyText.includes("[DONE]"), true);
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("verifyFirebaseIdToken verifies valid RS256 JWT and rejects wrong audience", async () => {
  const keyPair = await crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256"
    },
    true,
    ["sign", "verify"]
  );
  const publicJwk = await crypto.subtle.exportKey("jwk", keyPair.publicKey);
  publicJwk.kid = "test-kid-1";

  const b64u = (obj) =>
    Buffer.from(JSON.stringify(obj)).toString("base64url");
  const nowSec = Math.floor(Date.now() / 1000);
  const headerB64 = b64u({ alg: "RS256", typ: "JWT", kid: "test-kid-1" });
  const payloadB64 = b64u({
    aud: "knowra-test-proj",
    iss: "https://securetoken.google.com/knowra-test-proj",
    sub: "user-abc-123",
    iat: nowSec - 10,
    exp: nowSec + 3600
  });
  const sig = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    keyPair.privateKey,
    new TextEncoder().encode(`${headerB64}.${payloadB64}`)
  );
  const jwt = `${headerB64}.${payloadB64}.${Buffer.from(sig).toString("base64url")}`;

  const okRes = await verifyFirebaseIdToken(jwt, "knowra-test-proj", { jwks: [publicJwk] });
  assert.equal(okRes.ok, true);
  assert.equal(okRes.uid, "user-abc-123");

  const badAud = await verifyFirebaseIdToken(jwt, "wrong-project", { jwks: [publicJwk] });
  assert.equal(badAud.ok, false);
});

function requestAi(t, path, fetchImpl, fields = {}) {
  resetWorkerCachesForTest();
  t.mock.method(globalThis, "fetch", fetchImpl);
  return worker.fetch(new Request("https://worker.example.com/v1/" + path, {
    method: "POST",
    headers: { Authorization: "Bearer test-client" },
    body: JSON.stringify({ prompt: "Explain", ...fields })
  }), {
    GATEWAY_CLIENT_TOKEN: "test-client",
    GEMINI_API_KEY: "test-primary",
    GROQ_API_KEY: "test-secondary"
  });
}

test("SSE keeps split Arabic UTF-8, whitespace, and an unterminated final frame", async t => {
  const frame = 'data: {"candidates":[{"content":{"parts":[{"thought":true,"text":"hidden"},{"text":"مرحبا"}]}}]}\r\n\r\n' +
    'data: {"candidates":[{"content":{"parts":[{"text":" "}]},"finishReason":"STOP"}]}';
  const bytes = new TextEncoder().encode(frame);
  let config;
  const response = await requestAi(t, "stream", async (_, init) => {
    config = JSON.parse(init.body).generationConfig;
    return new Response(new ReadableStream({
      start(controller) {
        for (const byte of bytes) controller.enqueue(Uint8Array.of(byte));
        controller.close();
      }
    }));
  }, { expectJson: true });
  const text = await response.text();
  assert.equal(config.responseMimeType, "application/json");
  assert.match(text, /"delta":"مرحبا"/);
  assert.match(text, /"delta":" "/);
  assert.doesNotMatch(text, /hidden/);
  assert.equal(text.match(/\[DONE\]/g).length, 1);
});

test("interrupted SSE keeps partial text without manufacturing success", async t => {
  const response = await requestAi(t, "stream", async () =>
    new Response('data: {"candidates":[{"content":{"parts":[{"text":"partial"}]}}]}\n\n'));
  const text = await response.text();
  assert.match(text, /partial/);
  assert.match(text, /"error"/);
  assert.doesNotMatch(text, /STOP|\[DONE\]/);
});

test("upstream errors cannot be hidden by a later done marker", async t => {
  const response = await requestAi(t, "stream", async () =>
    new Response('data: {"error":{"message":"provider details"}}\n\ndata: [DONE]\n\n'));
  const text = await response.text();
  assert.match(text, /"error"/);
  assert.doesNotMatch(text, /provider details|\[DONE\]/);
});

test("OpenAI-compatible stream preserves length limit and final model", async t => {
  const response = await requestAi(t, "stream", async () =>
    new Response('data: {"model":"actual","choices":[{"delta":{"content":"start"},"finish_reason":"length"}]}\n\ndata: [DONE]'),
    { provider: "GROQ", model: "example" });
  const text = await response.text();
  assert.match(text, /"finishReason":"LENGTH"/);
  assert.doesNotMatch(text, /STOP|"model":"example"/);
});

test("a thought-only unary response is not a successful answer", async t => {
  const response = await requestAi(t, "generate", async () =>
    Response.json({ candidates: [{ content: { parts: [{ thought: true, text: "hidden" }] } }] }));
  assert.equal(response.status, 502);
  assert.doesNotMatch(await response.text(), /hidden/);
});

test("transport failure can fall back only when requested", async t => {
  const response = await requestAi(t, "generate", async url => {
    if (url.includes("googleapis")) throw new Error("offline");
    return Response.json({ choices: [{ message: { content: "alternative" } }] });
  }, { allowFallback: true });
  const answer = await response.json();
  assert.equal(answer.provider, "GROQ");
  assert.equal(answer.wasFallback, true);
  assert.equal(answer.text, "alternative");
});

test("a string false cannot opt in to another provider", async t => {
  let calls = 0;
  const response = await requestAi(t, "generate", async () => {
    calls++;
    return new Response("offline", { status: 503 });
  }, { allowFallback: "false" });
  assert.equal(response.status, 503);
  assert.equal(calls, 1);
});
