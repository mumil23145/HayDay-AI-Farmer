# Temporal plot-state stabilization

`PlotStateStabilizer` filters single-frame classification changes before a plot state is trusted.

## Rules

- A state change requires the same class to appear for a configurable number of consecutive confident observations.
- A low-confidence or `UNKNOWN` observation breaks the candidate sequence but does not overwrite a previously stable state.
- A capture gap longer than the configured maximum invalidates the old stable state.
- Timestamps must be chronological for each plot ID.
- Tracks can be removed individually or cleared.

## Integration boundary

This component expects a stable plot identity from the farm-map association layer. It does not detect field boundaries, assign identities, or replace the segmentation decoder. The current capture pipeline still has no trained model asset or decoder, so the stabilizer is implemented and unit-tested as a downstream building block; it is not yet connected to live gameplay detections.

Defaults require two consecutive observations with confidence >= 0.75 and invalidate state after a gap greater than 2 seconds. These are conservative engineering defaults, not measured Hay Day model thresholds.
