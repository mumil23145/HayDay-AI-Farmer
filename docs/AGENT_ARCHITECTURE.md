# HayDay AI Farmer — Local-First Agent Architecture

## Product direction

HayDay AI Farmer is a local-first Android agent for learning game skills by demonstration and reusing them without recurring cloud AI calls. The user's goal is to teach a task once, confirm what the agent understood, and then have the app recognize the current game state, apply the stored semantic skill, and verify the result.

The default product must not require a paid AI API, VPS, cloud backend, or a separate subscription. ChatGPT subscription access is not treated as an API credential or as an automatic entitlement for a third-party Android app.

## Core design principle

**Use AI to help interpret unfamiliar demonstrations when an approved and available option exists; use local perception, semantic skill memory, and deterministic execution logic for routine repetition.**

The agent must not send every screenshot to a cloud model. Routine execution should be offline-capable once the required local perception and skill capabilities are implemented. If a local component cannot confidently interpret a scene, the agent should stop and ask the user rather than silently guessing.

## Core interaction loop

1. **Observe** — obtain a current screenshot through the user-approved Android MediaProjection session.
2. **Perceive locally** — run the installed on-device vision model and convert its outputs into semantic game entities such as empty plots, growing wheat, and harvest-ready plots. Do not claim reliable perception until the model decoder and held-out validation exist.
3. **Teach** — align before/after observations with the user's narrated intent and demonstrated activity. Infer semantic transitions, not a reusable sequence of screen coordinates.
4. **Clarify** — show the inferred goal and steps; ask the user to correct ambiguity.
5. **Remember** — persist a structured skill only after the user confirms the interpretation and its expected postconditions have been verified.
6. **Retrieve** — match a later natural-language request to a verified skill using local intent/alias matching.
7. **Plan locally** — evaluate skill preconditions against the current scene and derive targets from current detections.
8. **Authorize** — require explicit approval for first execution and for consequential actions such as selling, spending, or consuming resources.
9. **Act** — use a clearly disclosed Android interaction mechanism, subject to Android permissions and game rules. This remains disabled until implemented and tested.
10. **Verify** — capture a fresh screenshot after each small action and check the expected semantic state transition. Stop or ask for help if verification fails.

## Component boundaries

### Android app (local)

- **Screen capture:** keep the existing MediaProjection foreground service and user consent flow.
- **Local vision:** use an on-device model for game-scene detection and semantic classification. The decoder must match the exact exported model contract and be validated on held-out gameplay sessions.
- **Conversation UI:** keep the floating assistant as the user-facing chat surface; show observations, clarifications, proposed actions, and verification outcomes.
- **Agent coordinator:** own the observe/teach/retrieve/plan/authorize/act/verify loop. Keep it independent from Android UI classes so it can be unit tested.
- **Action gateway:** a narrow interface for future Android gesture execution. Its implementation must remain unavailable/disabled until a visible permission/onboarding flow and on-device tests exist.
- **Skill memory:** persist confirmed demonstrations as structured records with intent, aliases, preconditions, semantic steps, expected postconditions, evidence, user corrections, and recovery notes.
- **Offline skill matching:** match a request against a verified skill's intent, display name, and user-confirmed demonstration phrases. Use exact normalized phrase matching and reject ambiguous matches rather than guessing.
- **Semantic skill planner:** build a proposal only from a verified skill and a fresh scene. Re-check skill and step preconditions, require confident entities and current visual regions for targets, and reject stale or incomplete observations. The planner produces semantic target references only; it does not create tap coordinates or execute gestures.
- **Local persistence:** keep skill records in private app storage. Do not require a server for saving or retrieving them.
- **Privacy and cost:** routine screen analysis and skill execution should remain on-device. Do not upload screenshots by default.

### Optional AI assistance

A remote multimodal model may be considered only as an optional teaching aid for unfamiliar demonstrations, and only if the user explicitly opts in to a supported, no-additional-cost access route. Do not assume a ChatGPT subscription grants API access. Do not build a paid API or hosted backend dependency into the default workflow.

The app must continue to work with deterministic/local capabilities when no remote model is configured. Provider errors, missing credentials, network unavailability, or unavailable account entitlements must never block local skill retrieval or cause game actions.

### Vision grounding

Model output must refer to the current screenshot, not remembered screen coordinates. Before any gesture, validate that the target is grounded in a fresh current observation. If the screen has changed or the target cannot be confidently identified, observe again or ask the user.

Existing TFLite and dataset tooling are optional local-vision foundations. They are not proof of field detection until a real model, decoder, and held-out validation exist.

## Skill memory format

A confirmed skill record should include:

- stable skill identifier, display name, natural-language intent, and supported aliases;
- required game/screen preconditions;
- semantic steps such as opening a selector, choosing an option, or applying it to a target role;
- expected visible postcondition after each step;
- confidence and evidence references;
- user corrections and known failure/recovery cases;
- confirmation status and last successful verification.

Do not store raw coordinates or replayed gestures as the definition of a skill. A target location may be derived transiently from a fresh detection immediately before an action; it must not be reused as a fixed coordinate from the teaching session.

## Safety rules

- Observation-only remains the default until local perception and action execution are implemented and tested.
- Never claim that teaching capture alone creates an executable skill.
- Never execute a low-confidence or ambiguous action.
- Execute at most one action before observing and verifying again.
- Ask before selling, spending, consuming, deleting, or otherwise changing valuable game resources.
- Respect Android permission requirements and the game's terms and restrictions. Do not bypass platform or game protections.
- Stop immediately when the user stops the agent, capture is revoked, or the screen cannot be reliably observed.
- Keep the skill archive in private app storage and do not upload gameplay screenshots by default.

## Delivery phases

### Phase 0 — foundation (current repository state)

- User-approved live screen capture and floating conversation surface.
- Teaching-session evidence and review.
- Semantic skill models, deterministic codec, private-storage repository, and teaching lifecycle.
- Honest capability/status reporting.
- No validated live field detector and no game interaction yet.

### Phase 1 — local skill learning and retrieval

- Connect the existing teaching lifecycle to semantic before/after scene observations.
- Improve local intent matching so natural-language requests can retrieve confirmed skills without a cloud call.
- Add skill-memory lifecycle tests for persistence, correction, retrieval, and failed verification.
- Keep cloud AI optional and out of the default execution path.

### Phase 2 — reliable on-device perception

- Train or select a suitable local detector/classifier for the required Hay Day scene classes.
- Implement the decoder for the exact exported TFLite model.
- Validate field detection, classification, identity tracking, and before/after transitions on held-out gameplay sessions and supported devices.
- Do not use unvalidated detections to drive actions.

### Phase 3 — grounded action capability

- Implement a user-visible Android action permission/onboarding flow.
- Add a disabled-by-default action gateway and test gesture dispatch on-device.
- Require approval, freshness checks, confidence checks, and one-action-at-a-time verification.
- Start with harmless navigation/selection experiments; do not enable selling or resource spending by default.

### Phase 4 — local routine execution

- Retrieve a confirmed skill from local memory.
- Re-evaluate its preconditions against the current screen.
- Derive targets from fresh detections, perform one action, and verify the expected state change.
- Recover by stopping and asking for a new demonstration when the live scene differs from the learned skill.

## Current limitations (must remain explicit)

The repository does not yet include a validated Hay Day field detector/decoder or an Android game-control service. Existing TFLite support does not currently provide validated field detections. Existing semantic skill storage can persist structured, verified skill records, but the full live perception-to-skill-learning pipeline is not yet connected. No feature should be described as autonomous planting, harvesting, or selling until it is implemented and verified on a real device.
