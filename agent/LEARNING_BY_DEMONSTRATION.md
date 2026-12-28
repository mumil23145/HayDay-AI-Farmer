# Learning-by-demonstration agent

## Product behavior

HayDay AI Farmer is intended to become a conversational in-game agent. The floating assistant is the entry point for natural-language commands and teaching conversations.

When a command refers to an unknown skill, the agent must:
1. Explain that the skill is not known yet and ask the player to demonstrate it.
2. Observe the game screen and the player's demonstration.
3. Record synchronized observations and input events, not merely a blind list of coordinates.
4. Ask the player to finish the demonstration.
5. Replay only in a controlled verification mode and compare the resulting screen state with the demonstrated expected result.
6. Store the skill only after verification; otherwise ask for another demonstration.

## Required architecture

- **Conversation layer:** parses user intent, asks clarification questions, and explains what it is doing. The current keyword-based FarmGoalParser is only a temporary local parser, not a language model.
- **Observation layer:** MediaProjection frames, scene understanding, object/plot tracking, and visual state changes.
- **Demonstration input layer:** an explicitly enabled Android AccessibilityService is required to observe user touch gestures and, later, dispatch gestures. MediaProjection alone cannot observe touch input. Android must show its own accessibility permission screen; the app must never bypass it.
- **Skill memory:** durable versioned skill records containing intent, ordered actions, visual preconditions, expected postconditions, device-independent target descriptions, and confidence/evidence.
- **Planner and executor:** translate a command into a known skill, resolve targets from the current frame, check preconditions, execute only when confidence is sufficient, and verify each important postcondition.
- **Feedback loop:** failed or ambiguous replays are not promoted to verified skills. Ask the user for another demonstration or correction.

## Safety and correctness rules

- A recorded coordinate is not a semantic target. Coordinates may be used as demonstration evidence, but execution must re-localize the target from the current screen and account for resolution, orientation, camera movement, and zoom.
- Never execute a newly recorded skill automatically before replay verification.
- Keep the first replay in a user-visible, confirm-before-action mode.
- Abort on unexpected dialogs, scene changes, low confidence, or a failed postcondition.
- Store skill data locally by default. Do not upload screenshots or game data without an explicit user choice.
- Keep model readiness separate from skill-memory readiness: a stored skill does not mean the vision model can recognize its targets.

## Current implementation milestone

This change introduces the pure Kotlin skill record and teaching-session state machine, plus unit tests. It does **not** yet capture real touch events, persist skill records, run a replay, or control Hay Day. Those require the AccessibilityService, storage, visual target grounding, and device validation milestones.
