# HayDay AI Farmer — Agent Architecture

## Product direction

HayDay AI Farmer is being developed as a live, conversational, multimodal agent for the Hay Day game. The primary workflow is direct demonstration in front of the running game, followed by the agent explaining what it understood, asking for correction when uncertain, and attempting a user-approved repetition only after the required capabilities are implemented and verified.

This document describes the target architecture. It does not claim that the current app already has a connected AI model or game-control capability.

## Core interaction loop

1. **Observe** — obtain a current screenshot through the user-approved Android MediaProjection session.
2. **Understand** — send a selected screenshot and the user's message to a multimodal model; receive a structured interpretation, confidence, and proposed next step.
3. **Clarify** — ask the user when the scene, target, or requested action is ambiguous. Do not guess.
4. **Plan** — produce one small action at a time, grounded in the current screenshot.
5. **Authorize** — require explicit user approval for the first execution of a taught skill and for consequential actions such as selling, spending, or consuming resources.
6. **Act** — use a clearly disclosed Android interaction mechanism, subject to Android permissions and game rules.
7. **Verify** — capture a fresh screenshot and check whether the expected visible state change occurred.
8. **Remember** — after user confirmation, store the successful experience as structured skill memory. A stored experience is retrieval memory, not a claim that model weights were trained.

## Component boundaries

### Android app (local)

- **Screen capture:** keep the existing MediaProjection foreground service and user consent flow.
- **Conversation UI:** keep the floating assistant as the user-facing chat surface; evolve it to show observations, clarifications, proposed actions, and verification outcomes.
- **Agent coordinator:** own the observe/understand/plan/authorize/act/verify loop. Keep it independent from Android UI classes so it can be unit tested.
- **Action gateway:** a narrow interface for future Android gesture execution. Its initial implementation must be unavailable/disabled until an explicit, visible permission flow is implemented and tested.
- **Skill memory:** persist confirmed demonstrations as structured records with task intent, preconditions, observed steps, expected postconditions, verification evidence, user corrections, and recovery notes.
- **Privacy and cost controls:** avoid uploading every captured frame. Send only selected frames required for the active conversation, explain that images may be sent to the configured provider, and provide a clear stop path.

### AI provider (not selected yet)

The provider adapter must accept a screenshot plus conversation context and return a typed response. Provider choice, model, endpoint, data handling, and API credentials must be decided before implementation. Never place API keys in source control or the APK. A client-embedded secret is not secure; production use should go through an appropriately secured backend or another approved credential strategy.

The app must handle network errors, rate limits, timeouts, malformed model output, and unavailable credentials without attempting game actions.

### Vision grounding

Model output must refer to the current screenshot, not remembered screen coordinates. Before any gesture, validate that the target is within the current screen bounds and that the observation is fresh. If the model cannot confidently identify the target or the screen has changed, capture again or ask the user.

Existing TFLite and dataset tooling may remain as optional local-vision experiments. They are not a prerequisite for the first conversational multimodal prototype and must not be treated as reliable field detection until a real model, decoder, and held-out validation exist.

## Skill memory format (target)

A confirmed skill record should include:

- stable skill identifier and user-facing name;
- natural-language goal and aliases;
- required game/screen preconditions;
- ordered semantic steps, each linked to its observation;
- expected visible postcondition after each step;
- confidence and evidence references;
- user corrections and known failure/recovery cases;
- confirmation status and last successful verification.

Do not store raw coordinates as a reusable macro. Coordinates may be transient output for a single freshly observed screen, never the definition of a skill.

## Safety rules

- Observation-only remains the default until action execution is implemented and tested.
- Never claim that teaching capture alone creates an executable skill.
- Never execute a low-confidence or ambiguous action.
- Execute at most one action before observing and verifying again.
- Ask before selling, spending, consuming, deleting, or otherwise changing valuable game resources.
- Respect Android permission requirements and the game's terms and restrictions. Do not bypass platform or game protections.
- Stop immediately when the user stops the agent, capture is revoked, or the screen cannot be reliably observed.

## Delivery phases

### Phase 0 — foundation (current repository state)
- User-approved live screen capture and floating conversation surface.
- Teaching-session evidence and review.
- Honest capability/status reporting.
- No AI provider integration and no game interaction yet.

### Phase 1 — conversational multimodal prototype
- Add provider-neutral request/response models and an agent coordinator.
- Connect one selected multimodal provider after the user approves provider and credential/data-handling approach.
- Send user messages with deliberately selected current screenshots.
- Display model interpretation and clarifying questions only; keep all game actions disabled.
- Unit-test parsing, timeout/error handling, stale-frame rejection, and no-action guarantees.

### Phase 2 — grounded action capability
- Implement a user-visible Android action permission/onboarding flow.
- Add a disabled-by-default action gateway and test gesture dispatch on-device.
- Require approval, freshness checks, confidence checks, and one-action-at-a-time verification.
- Start with harmless navigation/selection experiments; do not enable selling or resource spending by default.

### Phase 3 — confirmed skill memory
- Save structured demonstrations only after the user confirms the interpretation.
- Retrieve relevant experiences as context for new tasks.
- Verify every attempted skill against current visual postconditions; revise or reject memory when verification fails.

## Current limitations (must remain explicit)

The current repository does not yet include a connected multimodal LLM, an Android accessibility/gesture execution service, or an end-to-end verified Hay Day skill. Existing conversation parsing is deterministic Kotlin logic. Existing screen capture and teaching records are evidence collection only. Existing TFLite support does not currently provide validated plot detections. No feature should be described as autonomous planting, harvesting, or selling until it is implemented and verified on a real device.
