# Semantic learning by demonstration

## Core principle

The agent must learn what an action means and what state change it causes, not memorize the player's touch coordinates or replay a gesture macro. A demonstration is evidence for inferring concepts, preconditions, abstract actions, and expected outcomes.

## Example: learn to plant wheat

1. Identify an entity whose role is `EMPTY_PLOT`.
2. Open the seed-selection interface.
3. Identify the wheat option as `WHEAT_SEED_OPTION`.
4. Select wheat.
5. Apply the selected seed to a currently detected empty plot.
6. Verify that the target plot is now `GROWING_WHEAT`.

Observed entity locations are temporary visual evidence. Later execution must detect the current scene and locate semantic targets afresh. Screen resolution, camera position, and zoom changes must not require replaying old coordinates.

## Knowledge layers

- **Scene understanding:** semantic entities, visual attributes, confidence, observed regions, and relations.
- **Demonstration evidence:** before/after scene observations, inferred action meaning, target concept, expected result, causal evidence, and optional input hints.
- **Semantic skill:** user intent, goal predicate, preconditions, abstract action steps, postconditions, recovery behavior, confidence, and provenance.
- **Action policy:** a separate future component that grounds semantic targets in the current frame. It must not treat demonstration regions or input hints as executable instructions.

## Teaching dialogue

Unknown skill → request demonstration → observe scene transitions → infer concepts and abstract steps → ask for confirmation when uncertain → verify expected postconditions in a controlled mode → mark learned only after successful verification.

A raw touch trace alone is never sufficient to create a learned skill. If semantic before/after evidence or a coherent inferred model is missing, request more teaching.

## Current implementation boundary

This milestone defines semantic Kotlin data types and teaching/verification state. It does **not** yet implement live scene recognition, causal inference, a conversational language model, persistent skill storage, accessibility-based input, or game control. The current vision pipeline does not yet provide the semantic entities required by this model. Do not present this code as a working in-game learner.