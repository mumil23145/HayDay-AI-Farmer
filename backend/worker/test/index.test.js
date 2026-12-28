import { test } from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";

const env = { OPENAI_API_KEY: "test-key", APP_ACCESS_TOKEN: "app-token" };
const request = (path, options = {}) => new Request("https://worker.test" + path, options);

test("health reports configuration without exposing secrets", async () => {
  const response = await worker.fetch(request("/health"), env);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), {
    ok: true, service: "hayday-vision", configured: true
  });
});

test("vision endpoint rejects missing authorization", async () => {
  const response = await worker.fetch(request("/v1/vision/analyze", {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ question: "What is shown?", image: "data:image/jpeg;base64,AA==" })
  }), env);
  assert.equal(response.status, 401);
});

test("vision endpoint validates the question and image", async () => {
  const response = await worker.fetch(request("/v1/vision/analyze", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: "Bearer app-token" },
    body: JSON.stringify({ question: "", image: "not-an-image" })
  }), env);
  assert.equal(response.status, 400);
});

test("vision endpoint sends image to Responses API and returns answer", async () => {
  const originalFetch = globalThis.fetch;
  let sent;
  globalThis.fetch = async (url, options) => {
    assert.equal(url, "https://api.openai.com/v1/responses");
    sent = JSON.parse(options.body);
    return Response.json({ output_text: "أرى مزرعة وحقولاً خضراء." });
  };
  try {
    const response = await worker.fetch(request("/v1/vision/analyze", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer app-token" },
      body: JSON.stringify({
        question: "ماذا ترى؟",
        image: "data:image/jpeg;base64,AA=="
      })
    }), env);
    assert.equal(response.status, 200);
    assert.equal((await response.json()).answer, "أرى مزرعة وحقولاً خضراء.");
    assert.equal(sent.store, false);
    assert.equal(sent.input[0].content[1].type, "input_image");
  } finally {
    globalThis.fetch = originalFetch;
  }
});
