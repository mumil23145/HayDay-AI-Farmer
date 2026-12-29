# HayDay AI Farmer — ChatGPT-Centered Agent Architecture

## Product direction

HayDay AI Farmer is an Android interface and action bridge for a ChatGPT-powered Hay Day agent. **ChatGPT is the reasoning and visual-understanding model; Android supplies the live screen, user conversation surface, local skill memory, and explicitly authorized gestures.**

The required learning loop is:

`Live screen → ChatGPT interpretation → user dialogue/correction → user confirmation → local skill memory → later retrieval → fresh-screen analysis → one authorized gesture → visual verification`

The project does not require the user to capture or manually annotate screenshots as the normal teaching workflow. The user opens Hay Day, shares the screen, and demonstrates a process while the assistant observes.

## ChatGPT connection

- Use the documented open-source **Sign in with ChatGPT** flow and ChatGPT plan usage permission. The user authorizes access in the system browser; the app does not ask for a ChatGPT password or API key.
- Use the public Responses API with the OAuth access token issued for the app's dynamic registration. Never use private ChatGPT backend endpoints.
- Keep OAuth state, nonce, PKCE verifier, issued client ID, scopes, and token expiry. Validate the ID token signature, issuer, audience, expiry, and nonce.
- Encrypt access, refresh, and ID tokens with Android Keystore. Never log or commit credentials.
- Request ChatGPT plan usage explicitly with the required scope. Identity-only sign-in is not enough. Stop inference if plan permission is absent, revoked, ineligible, unavailable, or at its usage limit.
- Send Responses requests with `store: false` and `stream: true`; treat a request as complete only after `response.completed`.
- This app uses a ChatGPT model through the user's authorized plan. It does not gain access to this ChatGPT conversation's private history or memory.

## Live observation and privacy

- MediaProjection is started only after the Android user-consent flow.
- The capture service keeps a compact latest JPEG frame in memory for explicit AI requests.
- Outside a teaching session, a frame is sent only when the user submits a message that requires ChatGPT interpretation.
- During an explicitly started teaching session, a compact frame may be sent to ChatGPT at a bounded interval to observe changes. Monitoring stops when the session ends or capture stops.
- Local teaching evidence and confirmed skill summaries remain in private app storage.
- The user must know that screenshots are transmitted to OpenAI when ChatGPT analysis/teaching monitoring is active. `store: false` is set on Responses requests; it is not a claim that the app or service never processes the image.

## Teaching and memory

1. The user starts a teaching session (for example, by typing `راقبني`).
2. The app records local teaching frames and sends throttled current frames to ChatGPT while the session is active.
3. The user narrates actions in natural language. ChatGPT receives the narration and current screenshot, then describes visible changes and asks questions when uncertain.
4. When the user asks whether ChatGPT understood, it summarizes the demonstrated process in ordered steps.
5. The user can correct the summary. Only after an explicit confirmation does the app save the natural-language skill summary to its private local memory.
6. Later ChatGPT requests receive the confirmed skill summaries as context, but must re-check the current screenshot before proposing anything.

The current conversational memory is a confirmed natural-language description, not a trained neural model and not yet a fully verified semantic action graph. Do not claim a skill is executable merely because a summary was saved.

## Action proposal and execution

- ChatGPT may return at most one structured TAP or SWIPE proposal when the user explicitly asks for an in-game action and the target is clearly visible.
- Coordinates are normalized to the current screenshot (0–1000), not replayed from the teaching session.
- The local safety gate requires:
  - an explicit user action request;
  - Android Accessibility service enabled by the user;
  - game control separately armed from the floating assistant;
  - a fresh screenshot (no older than five seconds);
  - valid normalized coordinates and swipe duration;
  - action confidence of at least 0.90;
  - a stated reason and expected visible outcome.
- The Android Accessibility service can perform gestures only. It does not retrieve window content. It is disarmed by default and disarms after reconnection/interruption.
- The app hides its floating overlay briefly before dispatch so the overlay does not intercept the gesture.
- Only one gesture is dispatched per request. The next fresh screenshot is sent to ChatGPT to verify the expected outcome. A successful dispatch return from Android is not considered proof that the game action succeeded.
- No unattended multi-step farming loop is enabled. Actions such as selling, spending, or consuming valuable resources must remain explicit and should receive additional confirmation before support is expanded.

## Existing local components

The repository also contains semantic skill planning, demonstration-evidence validation, scene tracking, polygon mapping, TFLite raw inference, and screenshot/video annotation tools. These are retained as optional components. A local Hay Day detector/decoder is not required for ChatGPT to inspect screenshots and is not the primary reasoning path.

## Current implementation status

Implemented in the repository:
- Android live screen capture and floating chat surface.
- Native Sign in with ChatGPT plan authorization with protected local credential storage.
- Multimodal ChatGPT provider using the Responses API and screenshot inputs.
- Throttled live ChatGPT observation during a teaching session.
- User-confirmed local natural-language skill memory and memory context injection.
- Gesture-only Android Accessibility service, separate user arming, normalized tap/swipe bridge, action safety gate, and post-action visual verification request.
- JVM tests for gesture bounds and action safety.

Not yet verified:
- First-time OAuth and ChatGPT plan consent on the user's physical device/account.
- Actual model availability and image-input support for that account/region.
- Real Hay Day screen interpretation quality.
- Real-device gesture targeting, coordinate calibration, and post-action verification.
- End-to-end teaching, correction, memory retrieval, and successful planting/harvesting.

A passing GitHub Actions build proves compilation and unit tests only. It does not prove that the external OAuth flow, ChatGPT account entitlement, vision quality, or in-game actions work on a physical device.

## Safety rules

- Never claim screen understanding when no current frame was sent and analyzed.
- Never claim an action occurred when only a plan or Android gesture dispatch was accepted.
- Never execute if control is disarmed, the frame is stale, confidence is low, or the target is ambiguous.
- Stop after one gesture and verify before proceeding.
- Do not invent fixed coordinates or replay touch sequences from a demonstration.
- Do not silently fall back to paid API billing, hosted servers, or an unapproved provider.
- Respect Android permission requirements and the game's terms and restrictions.
