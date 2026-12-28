export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const origin = request.headers.get("Origin") || "";
    const allowedOrigin = env.ALLOWED_ORIGIN || "*";
    const corsOrigin = allowedOrigin === "*" || origin === allowedOrigin ? (allowedOrigin === "*" ? "*" : origin) : "null";
    const cors = {
      "Access-Control-Allow-Origin": corsOrigin,
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
      "Vary": "Origin"
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ ok: true, service: "hayday-vision", configured: Boolean(env.OPENAI_API_KEY && env.APP_ACCESS_TOKEN) }, 200, cors);
    }

    if (url.pathname !== "/v1/vision/analyze" || request.method !== "POST") {
      return json({ error: "Not found" }, 404, cors);
    }

    if (!env.OPENAI_API_KEY || !env.APP_ACCESS_TOKEN) {
      return json({ error: "Vision service is not configured" }, 503, cors);
    }
    if (corsOrigin === "null") return json({ error: "Origin not allowed" }, 403, cors);

    const auth = request.headers.get("Authorization") || "";
    if (auth !== `Bearer ${env.APP_ACCESS_TOKEN}`) {
      return json({ error: "Unauthorized" }, 401, cors);
    }

    const length = Number(request.headers.get("Content-Length") || "0");
    if (length > 8 * 1024 * 1024) return json({ error: "Request too large" }, 413, cors);

    let body;
    try {
      body = await request.json();
    } catch {
      return json({ error: "Invalid JSON" }, 400, cors);
    }

    const image = body?.image;
    const question = typeof body?.question === "string" ? body.question.trim() : "";
    if (typeof image !== "string" || !/^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(image)) {
      return json({ error: "A base64 JPEG, PNG, or WebP data URL is required" }, 400, cors);
    }
    if (!question || question.length > 1000) {
      return json({ error: "Question must contain 1 to 1000 characters" }, 400, cors);
    }
    if (image.length > 7 * 1024 * 1024) {
      return json({ error: "Image is too large" }, 413, cors);
    }

    const model = env.OPENAI_MODEL || "gpt-6.3-astra";
    let upstream;
    try {
      upstream = await fetch("https://api.openai.com/v1/responses", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${env.OPENAI_API_KEY}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          model,
          store: false,
          instructions: "You are FARM AI, a careful visual assistant for the mobile game Hay Day. Describe only what is visibly supported by the screenshot. Distinguish observation from inference. Do not claim to have detected exact plot boundaries or crop growth stages unless clearly visible. Reply in the same language as the user's question. If the screenshot is ambiguous, say so.",
          input: [{
            role: "user",
            content: [
              { type: "input_text", text: question },
              { type: "input_image", image_url: image, detail: "high" }
            ]
          }],
          max_output_tokens: 500
        })
      });
    } catch {
      return json({ error: "Vision provider is temporarily unreachable" }, 502, cors);
    }

    const payload = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      return json({ error: "Vision provider rejected the request", provider_status: upstream.status }, 502, cors);
    }

    const answer = typeof payload.output_text === "string" ? payload.output_text.trim() : "";
    if (!answer) return json({ error: "Vision provider returned no readable answer" }, 502, cors);
    return json({ answer, model }, 200, cors);
  }
};

function json(value, status, cors) {
  return new Response(JSON.stringify(value), {
    status,
    headers: { ...cors, "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
  });
}
