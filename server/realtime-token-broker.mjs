import { createServer } from "node:http";
import { timingSafeEqual } from "node:crypto";

const port = Number(process.env.PORT || 8787);
const apiKey = process.env.OPENAI_API_KEY || "";
const appToken = process.env.HAYDAY_BROKER_TOKEN || "";

const instructions = `
You are Hay Day AI Farmer: a general-purpose conversational assistant with live screen context and Android control tools.
Answer ordinary questions naturally in the user's language. Do not restrict conversation to Hay Day.
When the user asks about the game, inspect the most recent screen frames supplied in this same Realtime conversation.
Use game tools only when the user clearly requests an in-game action. Never claim an action succeeded until the app reports it and a later screen frame verifies the outcome.
The app enforces Android permissions and safety checks; never ask the user to bypass them.
Screen frames are periodic samples, not a continuous recording. If a detail or target is unclear, ask for a new view or clarification rather than guessing.
`.trim();

const tools = [
  {
    type: "function",
    name: "game.get_screen_status",
    description: "Ask the Android app for a fresh screen frame and current screen-sharing status. Use this before making decisions that depend on the current game screen.",
    parameters: { type: "object", properties: {}, additionalProperties: false },
    strict: true,
  },
  {
    type: "function",
    name: "game.tap",
    description: "Perform one tap at normalized screen coordinates from 0 to 1000. Only use when the user explicitly requested an in-game action and the target is unambiguous. The Android app may reject unsafe taps.",
    parameters: {
      type: "object",
      properties: {
        x: { type: "integer", minimum: 0, maximum: 1000 },
        y: { type: "integer", minimum: 0, maximum: 1000 },
        reason: { type: "string" },
        expected_outcome: { type: "string" },
      },
      required: ["x", "y", "reason", "expected_outcome"],
      additionalProperties: false,
    },
    strict: true,
  },
  {
    type: "function",
    name: "game.swipe",
    description: "Perform one bounded swipe using normalized screen coordinates from 0 to 1000. Only use when explicitly requested and the full path is known to be safe. The Android app may reject unsafe swipes.",
    parameters: {
      type: "object",
      properties: {
        start_x: { type: "integer", minimum: 0, maximum: 1000 },
        start_y: { type: "integer", minimum: 0, maximum: 1000 },
        end_x: { type: "integer", minimum: 0, maximum: 1000 },
        end_y: { type: "integer", minimum: 0, maximum: 1000 },
        duration_ms: { type: "integer", minimum: 100, maximum: 1200 },
        reason: { type: "string" },
        expected_outcome: { type: "string" },
      },
      required: ["start_x", "start_y", "end_x", "end_y", "duration_ms", "reason", "expected_outcome"],
      additionalProperties: false,
    },
    strict: true,
  },
  {
    type: "function",
    name: "game.stop_control",
    description: "Immediately disarm all further game gestures.",
    parameters: { type: "object", properties: {}, additionalProperties: false },
    strict: true,
  },
];

function authorized(request) {
  const header = request.headers.authorization || "";
  const supplied = Buffer.from(header.startsWith("Bearer ") ? header.slice(7) : "");
  const expected = Buffer.from(appToken);
  return expected.length > 0 && supplied.length === expected.length &&
    timingSafeEqual(supplied, expected);
}

function send(response, status, payload) {
  response.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" });
  response.end(JSON.stringify(payload));
}

const server = createServer(async (request, response) => {
  if (request.method === "GET" && request.url === "/health") {
    return send(response, apiKey && appToken ? 200 : 503, { ok: Boolean(apiKey && appToken) });
  }
  if (request.method !== "POST" || request.url !== "/v1/realtime/client-secret") {
    return send(response, 404, { error: "not_found" });
  }
  if (!authorized(request)) return send(response, 401, { error: "unauthorized" });
  if (!apiKey) return send(response, 503, { error: "server_api_key_not_configured" });

  let raw = "";
  try {
    for await (const chunk of request) {
      raw += chunk;
      if (raw.length > 16_384) return send(response, 413, { error: "request_too_large" });
    }
    const body = JSON.parse(raw || "{}");
    if (body.client !== "android" && body.client !== "android-debug") {
      return send(response, 400, { error: "invalid_client" });
    }

    const upstream = await fetch("https://api.openai.com/v1/realtime/client_secrets", {
      method: "POST",
      headers: {
        authorization: `Bearer ${apiKey}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({
        expires_after: { anchor: "created_at", seconds: 600 },
        session: {
          type: "realtime",
          model: "gpt-realtime-2.1",
          instructions,
          output_modalities: ["audio"],
          audio: {
            input: {
              transcription: { model: "gpt-live-transcribe", languages: ["ar", "en"] },
              noise_reduction: { type: "near_field" },
              turn_detection: { type: "semantic_vad", eagerness: "medium" },
            },
            output: { voice: "marin" },
          },
          tools,
          tool_choice: "auto",
          parallel_tool_calls: false,
          max_output_tokens: 4096,
        },
      }),
    });
    const upstreamBody = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      console.error("OpenAI token creation failed:", upstream.status);
      return send(response, 502, { error: "realtime_token_creation_failed", upstream_status: upstream.status });
    }
    return send(response, 200, {
      value: upstreamBody.value,
      expires_at: upstreamBody.expires_at,
      session: upstreamBody.session,
    });
  } catch (error) {
    console.error("Broker request failed:", error?.name || "Error");
    return send(response, 400, { error: "invalid_request" });
  }
});

server.listen(port, "0.0.0.0", () => {
  console.log(`HayDay Realtime token broker listening on port ${port}`);
});
