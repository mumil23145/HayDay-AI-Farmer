# Semantic scene tracking

## Purpose

`SemanticSceneTracker` associates semantic detections from successive scene
observations with stable, locally generated entity IDs. The transition analyzer
can then compare a plot across frames even when the detector's temporary IDs
change or the normalized bounding region shifts slightly.

## Current behavior

- Uses normalized bounding regions, intersection-over-union, and center distance.
- Performs greedy one-to-one association, highest score first.
- Allows only plausible plot-state transitions (empty → growing wheat →
  harvest-ready) in addition to unchanged roles and unknown-role continuity.
- Expires tracks after a configurable time gap.
- Rejects out-of-order timestamps and duplicate detection IDs.
- Does not infer entities when region evidence is missing; it creates a new ID.
- IDs are in-memory and reset when the tracker is reset or recreated.

## Boundaries

This is an association component, not an object detector or trained vision model.
It assumes upstream code supplies semantic roles, confidence, and normalized
regions. It does not persist tracks, infer causal actions, record touch
coordinates, or control the game. The matching is a deterministic baseline;
crowded/overlapping plots and large camera/layout changes will require stronger
appearance features and measured evaluation data.
