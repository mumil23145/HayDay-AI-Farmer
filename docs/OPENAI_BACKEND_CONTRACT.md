# OpenAI multimodal backend contract

## Architecture

The Android app must never contain an OpenAI API key. It sends a deliberately selected screenshot and the user's message to a trusted HTTPS backend. The backend authenticates the app/user as appropriate, calls the OpenAI Responses API, validates the model output, and returns the small response contract below.

The Android adapter in `OpenAiBackendProvider` implements only the client-to-backend hop. It is not a direct OpenAI API client, and it cannot work until a backend URL and deployed backend are configured.

## Android request

POST JSON to the configured HTTPS endpoint:

```json
{
  "user_message": "What do you see in this farm screenshot?",
  "frame_id": 42,
  "captured_at_ms": 1730000000000,
  "mime_type": "image/jpeg",
  "image_base64": "<base64 image bytes>"
}
```

The app sends one explicitly selected image per analysis request, not the continuous capture stream. The caller must invoke network work off the Android main thread. The app coordinator rejects stale frames before calling the provider.

## Backend response

Return HTTP 200 with:

```json
{
  "kind": "INTERPRETATION",
  "interpretation": "The visible plots appear to contain growing wheat.",
  "confidence": 0.82,
  "clarification_question": null,
  "proposed_next_step": "Please confirm whether these are the plots you want me to monitor."
}
```

Allowed `kind` values: `INTERPRETATION`, `CLARIFICATION`, `UNSUPPORTED`, `UNCERTAIN`.

For `CLARIFICATION`, provide a non-empty `clarification_question`. Confidence must be numeric from 0.0 to 1.0. The Android coordinator validates these rules again.

Use suitable 4xx/5xx HTTP status codes for invalid requests, authentication failures, rate limits, provider failures, and server errors. Do not return provider credentials or raw internal exception details to the app.

## OpenAI server-side integration

Use the OpenAI Responses API (`POST /v1/responses`) with a vision-capable model available to the configured OpenAI project. Send the user text and image as multimodal input. Use Structured Outputs with a strict JSON Schema for the response contract. The server must still handle refusals, incomplete responses, API errors, and business-rule validation.

Keep the model name configurable on the server (for example, `OPENAI_MODEL`) so deployment can use a model enabled for the account without rebuilding the Android app.

Official references:
- https://developers.openai.com/api/reference/resources/responses/methods/create
- https://developers.openai.com/api/docs/guides/structured-outputs?api-mode=responses
- https://developers.openai.com/api/reference/overview

## Security and privacy requirements

- Store `OPENAI_API_KEY` only in the backend's secret manager/environment, never in the Android app, APK, or Git repository.
- Require HTTPS. Add app/user authentication and rate limiting before public deployment.
- Enforce request size and image dimension limits; validate MIME type and base64 input.
- Do not log screenshots, base64 payloads, API keys, or private conversation content.
- Select and transmit frames only when needed; disclose that selected screenshots are sent to the configured AI backend.
- Configure data retention deliberately. Responses API data storage/retention settings must be reviewed for the deployment's privacy requirements.
- The model receives no game-control tools. This phase is interpretation and clarification only.
- Never execute a tap, swipe, sale, or resource-consuming action from this response.

## Current status

This repository now has the Android HTTPS client adapter and the contract. It does not yet contain a deployed backend, configured endpoint, OpenAI credential, or live end-to-end integration. Those are separate deployment/configuration steps.
