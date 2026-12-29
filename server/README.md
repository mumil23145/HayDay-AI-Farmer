# Realtime token broker

This small Node.js service keeps the OpenAI project API key off the Android device and mints short-lived Realtime client secrets.

## Requirements

- Node.js 20 or newer.
- An OpenAI API project with access to `gpt-realtime-2.1` and billing enabled.
- HTTPS in production (terminate TLS at a trusted reverse proxy or hosting platform).

## Configure

Set these environment variables on the server only:

- `OPENAI_API_KEY`: the OpenAI project API key. Never put this in the APK or Android preferences.
- `HAYDAY_BROKER_TOKEN`: a long random bearer token shared with the Android app through its secure settings.
- `PORT`: optional; defaults to `8787`.

Start it:

```sh
OPENAI_API_KEY="..." HAYDAY_BROKER_TOKEN="a-long-random-secret" node server/realtime-token-broker.mjs
```

Endpoints:

- `GET /health`: reports whether required server secrets are configured.
- `POST /v1/realtime/client-secret`: requires `Authorization: Bearer <HAYDAY_BROKER_TOKEN>` and JSON `{"client":"android"}`; returns a short-lived Realtime client secret and session metadata.

The broker configures one `gpt-realtime-2.1` session with direct app-side function tools and no Responses/GPT-Live delegation. The Android app is responsible for executing function calls and returning results over the same Realtime data channel.

## Important

- ChatGPT subscriptions and Sign in with ChatGPT OAuth tokens do not pay for or authenticate Realtime API usage. Realtime API usage is billed separately to the OpenAI API project.
- Do not expose this endpoint publicly without HTTPS, authentication, rate limiting, and abuse monitoring. The bearer token is an app-to-broker credential; rotate it if exposed.
- Do not log client secrets, audio, or screen frames.
- The Android client integration is a separate implementation step; this broker alone does not make the current APK a live agent.
