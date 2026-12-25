// Only user-facing Gemini parts belong in an answer, for both unary and SSE requests.
export function geminiText(payload) {
  const parts = payload?.candidates?.[0]?.content?.parts;
  if (!Array.isArray(parts)) return "";
  return parts.filter(p => !p?.thought && typeof p?.text === "string").map(p => p.text).join("");
}

export function toGatewayStream(body, provider, requestedModel, wasFallback) {
  const encoder = new TextEncoder();
  const decoder = new TextDecoder();
  let model = requestedModel;
  let buffer = "";
  let data = [];
  let finishReason = "";
  let done = false;
  let hasText = false;
  let failed = false;

  function send(controller, fields) {
    const payload = JSON.stringify({ provider, model, wasFallback, ...fields });
    controller.enqueue(encoder.encode(`data: ${payload}\n\n`));
  }

  function dispatch(controller) {
    const raw = data.join("\n").trim();
    data = [];
    if (!raw || done || failed) return;
    if (raw === "[DONE]") {
      done = true;
      return;
    }
    let frame;
    try {
      frame = JSON.parse(raw);
    } catch {
      failed = true;
      return;
    }
    if (frame?.error || frame?.promptFeedback?.blockReason) {
      failed = true;
      return;
    }
    if (frame?.model) model = frame.model;
    const gemini = provider === "GEMINI";
    const choice = frame?.choices?.[0];
    const delta = gemini ? geminiText(frame) : choice?.delta?.content;
    const reason = gemini ? frame?.candidates?.[0]?.finishReason : choice?.finish_reason;
    if (reason) finishReason = String(reason).toUpperCase();
    if (typeof delta === "string" && delta.length) {
      if (delta.trim()) hasText = true;
      send(controller, { delta });
    }
  }

  function readLines(controller, eof) {
    const lines = buffer.split(/\r?\n/);
    buffer = eof ? "" : lines.pop();
    for (const line of lines) {
      if (line === "") dispatch(controller);
      else if (line.startsWith("data:")) data.push(line.slice(5).replace(/^ /, ""));
    }
    if (eof) dispatch(controller);
  }

  return body.pipeThrough(new TransformStream({
    transform(chunk, controller) {
      buffer += decoder.decode(chunk, { stream: true });
      readLines(controller, false);
    },
    flush(controller) {
      buffer += decoder.decode();
      readLines(controller, true);
      // EOF alone is not a successful finish. Preserve the partial answer for recovery.
      if (failed || !hasText || (!done && !finishReason)) {
        send(controller, { error: "Incomplete upstream response" });
        return;
      }
      send(controller, { delta: "", finishReason: finishReason || "STOP" });
      controller.enqueue(encoder.encode("data: [DONE]\n\n"));
    }
  }));
}
