# GPT-Live Screen Agent Architecture

## Product contract

HayDay AI Farmer is one general-purpose conversational agent with live visual input and Android game-control tools. It is not a scripted farm bot and it must not route screenshots to a separate vision classifier whose output becomes the agent's understanding.

The GPT-Live session is the single conversational decision-maker. It receives the user's live screen stream and conversation input, reasons about both, and may call narrowly scoped Android tools. The Android app executes those tool calls and returns their results to the same session.

## Required interaction

1. The user explicitly starts screen sharing and grants Android MediaProjection permission.
2. The app streams the selected game display as a WebRTC video track to one GPT-Live session. Microphone audio and assistant audio use the same session.
3. The user can speak or type general questions at any time. General conversation must not require a game screenshot or a game-specific intent classifier.
4. When the user requests an in-game action, the same model decides whether it has enough visual context and calls an app tool such as `game.tap` or `game.swipe`.
5. The app checks permissions, arming state, bounds, rate limits, and action safety before dispatching Android Accessibility gestures.
6. The app returns tool results to the same live conversation. The model observes subsequent shared frames and reports completion only when verified.
7. The user can stop sharing at any time. No screen frames are persisted by default.

## Explicit non-goals

- No screenshot upload to a second vision model for crop classification.
- No separate LLM planner or scripted response bot.
- No hard-coded wheat-only conversational brain. Current game-control tools may be introduced incrementally, but the agent remains general-purpose.
- No automatic game actions without user authorization and app-side safety checks.

## OpenAI transport

Use GPT-Live `gpt-live-1.2` over WebRTC with a send-only video track sourced from Android MediaProjection, microphone audio, remote assistant audio, and a data channel for session events and tool calls. Configure direct tool execution by the Android app; do not configure Responses delegation or a second reasoning model.

GPT-Live session creation uses `POST /v1/live/sessions` with an SDP offer and a project API key. The API key must stay on a trusted backend. The existing Sign in with ChatGPT OAuth session and ChatGPT plan permission are not an OpenAI API project key and cannot authenticate GPT-Live API calls. API usage is billed separately from a ChatGPT subscription.

## Security and safety

- A trusted session broker must create the Live session and keep the project API key server-side.
- The app receives only the SDP answer/session metadata; never ship a project API key in the APK.
- Screen sharing, microphone use, and Accessibility control require explicit Android user permission.
- Game-control tools are unavailable unless the user arms control in the app.
- Enforce coordinate bounds, action rate limits, single-action-at-a-time, and post-action visual verification.
- Tool execution results must distinguish accepted gestures from verified game outcomes.
- Default to no recording or persistent storage of screen/audio streams.

## Implementation sequence

1. Replace the screenshot-request path with a persistent GPT-Live WebRTC session and live screen video source.
2. Add a secure session broker contract and deployment configuration; no API key in the Android client.
3. Add typed data-channel tool-call handling and an Android tool registry. Start with observe/status and bounded tap; add swipe only after safety validation.
4. Route the existing chat composer into the same live conversation so text and voice share context.
5. Add explicit start/stop sharing, microphone mute, connection status, and clear cost/privacy notices.
6. Add tests for SDP/session lifecycle, reconnect/cleanup, tool-call parsing, authorization gates, and gesture verification.

## Blocking prerequisite

A GPT-Live project API key and a trusted broker deployment are required. A ChatGPT Plus/Go/Pro subscription or the existing Sign in with ChatGPT token does not provide GPT-Live API access or cover API usage charges. The app must not silently fall back to the old screenshot-to-Responses flow and call that live-agent behavior.
