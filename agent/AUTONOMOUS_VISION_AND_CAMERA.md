# Autonomous vision and camera exploration

The user-facing product must not ask the player to enter plot coordinates or draw field boundaries. Manual annotation is a development-only dataset tool.

## Intended autonomous loop

1. Capture a fresh frame with MediaProjection.
2. Run a trained instance-segmentation model to detect each plot and classify its state.
3. Detect stable landmarks (shop, barn, silo, buildings) and estimate camera pose / zoom.
4. Update a farm map in normalized scene coordinates. Do not treat screen pixel positions as permanent plot locations.
5. Estimate unexplored viewport edges and plan a safe camera exploration move.
6. Convert the user's natural-language goal into a bounded task plan.
7. Before any game input, validate detections, camera pose, storage state, and task preconditions.
8. After an action, capture again and verify the expected visual state transition.

## Implemented planning foundations

- `FarmDecisionEngine`: transparent goal-to-plan conversion from detections.
- `CameraExplorationPlanner`: proposes zoom/pan exploration based on coverage and landmark confidence.
- `FarmMapSnapshot`: stores automatically detected plot state in scene coordinates.

These components are planning foundations only. They are not yet connected to a trained model or Android gesture controller and do not send game input.

## Model requirements

The eventual detector must perform instance segmentation, not one bounding box for the whole farm. Each visible plot is a separate instance. Training and evaluation splits must be separated by original gameplay session to avoid near-duplicate leakage. The app must show a live overlay and confidence before action is enabled.

## Safety gates

- Never move the camera when landmark confidence is insufficient.
- Never harvest or plant from stale or low-confidence detections.
- Never infer storage capacity or shop quantities from missing/occluded UI.
- Pause for human review on unexpected dialogs, full storage, network errors, or ambiguous shop states.
- Keep a visible stop control available at all times.
