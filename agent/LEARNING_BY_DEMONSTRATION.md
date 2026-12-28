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

## Live in-game teaching capture milestone

The screen-observation service now exposes **Start teaching this skill** and **Finish teaching** in its floating assistant panel. Enter a short skill name or intent in the command field, start teaching, perform the action manually in Hay Day, and finish the session.

While teaching is active, the service saves one screenshot approximately every 500 ms into the app-private dataset directory:

\`dataset/teaching_sessions/<session_id>/frames/\`

Each session includes:
- \`session.txt\`: skill name, source, start/end times, duration, frame count, and review status.
- \`frames.csv\`: frame index, filename, elapsed time, and wall-clock capture time.
- JPEG frames captured from the live screen.

The images are private app data and are included in the existing dataset ZIP export. No touch coordinates, gesture paths, or replay macros are recorded. Stopping screen observation also closes an active teaching session.

**Important boundary:** this milestone records a live demonstration as visual evidence. It does not yet recognize the semantic entities or infer which user action caused each state transition. The session must still be reviewed/annotated, and a future inference stage must connect scene changes to abstract skill steps before the skill can be marked learned or executed.
## Reviewing live teaching sessions in Teach Farm

Teach Farm now lists the app-private live teaching sessions created by the screen-observation service. Choose a session to browse its captured frames in timestamp order, then annotate each visible field with the existing polygon workflow. The existing label writer stores YOLO segmentation labels under `dataset/labels/unassigned`; this review step does not claim that the skill has been inferred or learned. Export the dataset ZIP to include both the original live session evidence and the manually reviewed labels.

## User-labelled action boundaries in live teaching

The floating teaching panel now includes an action-description field with **Mark action start** and **Mark action complete** controls. While a live teaching session is active, the user can label the beginning and end of a meaningful step (for example, `select wheat` or `plant wheat`). The app records each marker's phase, label, elapsed time, wall-clock timestamp, and number of captured frames at that point in `action_markers.csv`.

These markers provide human-supplied temporal hints for a future semantic transition learner. They do not record taps, touch coordinates, gesture paths, or prove that the labelled action caused an observed state change. A later stage must compare the visual states around each marked interval, detect the relevant entities, and ask for clarification when evidence is ambiguous. Markers alone must never create a verified skill or authorize game control.
