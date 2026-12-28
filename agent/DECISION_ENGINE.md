# Decision engine milestone

The project now separates **what the vision model sees** from **what the user asked the agent to do**.

## Current flow

1. A future segmentation model supplies field polygons, class labels, and confidence.
2. `FarmObservation` packages detections with frame dimensions and capture time.
3. The user selects a fixed goal: harvest ripe wheat, plant empty plots, or harvest then plant.
4. `FarmDecisionEngine` filters stale, malformed, and low-confidence detections.
5. It produces a transparent plan with counts and explanations.

## Important boundary

This is a planning layer, not a trained AI model and not an input controller. It does not send taps or swipes. At present, the Android app still has no trained Hay Day detector, so the engine cannot yet make real farm decisions from the live screen.

The next technical milestone is to integrate a licensed, trained instance-segmentation model and display its polygons and confidence over live captured frames. Only after independent validation should any separately reviewed interaction layer be considered.
