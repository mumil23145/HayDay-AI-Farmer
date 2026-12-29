# Single-Model Live Screen Agent Architecture

## Product contract

HayDay AI Farmer is one general-purpose conversational agent with a persistent multimodal session and Android control tools. It is not a scripted farm bot and it must not route screenshots to a separate vision classifier whose output becomes the agent's understanding.

The same Realtime model receives the user's text/audio and current screen frames, reasons over the shared conversation, and emits function calls. The Android app executes those calls and returns their results to the same model session.

## Chosen model and why

Use **`gpt-realtime-2.1`** with the Realtime API over WebRTC.

This is the correct fit for the user's single-brain requirement because the model supports text, image, and audio input plus direct function calling in the same session. Do not use GPT-Live delegation or a second Responses model.

Important platform limitation: `gpt-realtime-2.1` does not accept a native video track. The app therefore shares the game screen by sampling frames from Android MediaProjection and sending those frames as `input_image` conversation items over the same Realtime data channel. This is direct visual input to the same active model conversation—not an upload to a separate image-analysis service or another model. Frame cadence and image size must be tuned for latency, cost, and device performance. The agent should be told that the frames are periodic samples, not a guarantee that every animation frame is visible.

## Required interaction

1. The user explicitly starts screen sharing and grants Android MediaProjection permission.
2. The app opens one persistent Realtime WebRTC session. Microphone and assistant audio use media tracks; typed messages and sampled screen frames use the data channel.
3. While sharing is active, the app periodically samples the selected game display and sends each frame as an `input_image` item to the same conversation. No other model or vision endpoint is called.
4. The user can ask general questions at any time. General conversation must not require a game-specific intent classifier or screen image.
5. When the user requests an in-game action, the same model can call an app function such as `game.tap`, `game.swipe`, or `game.get_screen_status`. Function arguments come from the model, not from a separate crop-classification model.
6. The app checks permissions, arming state, bounds, rate limits, and action safety before dispatching Android Accessibility gestures.
7. The app returns the function result to the same Realtime conversation. Subsequent sampled frames let the model verify outcomes. It reports completion only when verified.
8. The user can stop sharing or mute the microphone at any time. No screen frames are persisted by default.

## Explicit non-goals

- No screenshot upload to a second vision model for crop classification.
- No GPT-Live client/Responses delegation, second LLM planner, or scripted response bot.
- No hard-coded wheat-only conversational brain. Game-control functions may be introduced incrementally, but the agent remains general-purpose.
- No automatic game actions without user authorization and app-side safety checks.

## Realtime connection and credentials

Use the Realtime WebRTC flow and `POST /v1/realtime/client_secrets` to mint a short-lived client secret. A small trusted broker holds the OpenAI project API key and returns only the ephemeral secret to Android. Configure `gpt-realtime-2.1` and the required session settings server-side. The Android app must never contain the project API key.

The existing Sign in with ChatGPT OAuth session and ChatGPT plan permission are not an OpenAI API project key and cannot authenticate Realtime API calls. API usage is billed separately from a ChatGPT subscription.

## Function tools

Register direct Realtime function tools for app-side execution. The first set should be deliberately small:
- `game.get_screen_status`: request a fresh frame and return capture status/age.
- `game.tap`: one bounded tap, only while explicit game-control arming is active.
- `game.swipe`: bounded swipe, initially disabled until path safety is established.
- `game.stop_control`: immediately disarm further game gestures.

The app parses `response.function_call_arguments.done`, validates the complete call, executes only allowed functions, and returns `function_call_output` with the matching call ID. All tool output must state whether the Android gesture was accepted and whether the game outcome was visually verified; these are different states.

## Security and safety

- A trusted session broker must create ephemeral client secrets and keep the project API key server-side.
- Screen sharing, microphone use, and Accessibility control require explicit Android user permission.
- Game-control tools are unavailable unless the user arms control in the app.
- Enforce coordinate bounds, action rate limits, one game action at a time, and post-action visual verification.
- Reject stale frame-based actions and stop execution when the session disconnects or screen sharing ends.
- Default to no recording or persistent storage of screen/audio streams.

## Implementation sequence

1. Add a secure client-secret broker and configuration for its HTTPS URL.
2. Add Android WebRTC session lifecycle using an ephemeral secret, with text and audio interaction on one persistent session.
3. Integrate MediaProjection frame sampling and send `input_image` items to that same Realtime conversation; remove the old per-request screenshot-to-Responses analysis path from the new agent flow.
4. Add direct function-call parsing and Android tool registry with strict app-side safety checks.
5. Route the existing chat composer into the same Realtime conversation so typed and spoken turns share context.
6. Add explicit start/stop sharing, microphone mute, connection status, and clear cost/privacy notices.
7. Add tests for token/session lifecycle, reconnect/cleanup, frame cadence, function-call parsing, authorization gates, and gesture verification.

## Blocking prerequisite

A Realtime-enabled OpenAI project API key and a trusted broker deployment are required. A ChatGPT subscription or the existing Sign in with ChatGPT token does not provide Realtime API access or cover API usage charges. The app must not silently fall back to the old screenshot-to-Responses flow and call that live-agent behavior.
