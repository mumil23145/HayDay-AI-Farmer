# Registration-gated polygon farm-map tracking

`RegistrationGatedPolygonFarmMapTracker` is the first integration layer between polygon identity association and the stable farm-map snapshot.

## Input contract

- `previous` is a structurally valid `FarmMapSnapshot`.
- `previousPolygonsById` contains exactly one normalized polygon for every previous plot ID.
- `currentFramePlots` and `currentFramePolygons` describe the same detections in the same order.
- Current polygon IDs are temporary observation identifiers; they are not promoted to stable map IDs.
- `ScaleTranslationRegistration` maps current-frame normalized coordinates into the previous shared-scene coordinate system.

## Update behavior

1. Reject invalid snapshots, timestamps, polygon coverage, detection geometry, or registration.
2. Require stable registration, confidence >= 0.70 by default, and scale in [0.5, 2.0].
3. Use `PolygonAssociation` to associate transformed current polygons with previous stable IDs.
4. Update state, confidence, and last-seen time for matched plots while preserving their IDs.
5. Retain unmatched previous plots for the configured retention interval (120 seconds by default).
6. Assign fresh numeric IDs to unmatched current detections.

Ambiguous polygon associations reject the entire update rather than guessing and risking an identity swap.

## Limitations

- This component does not detect plots, segment polygons, find visual landmarks, or estimate camera motion.
- It depends on upstream polygon detections and a valid camera registration.
- Polygon similarity currently uses bounding-box IoU as one approximate score component, not exact polygon IoU.
- The registration model supports uniform scale and translation only; it does not correct rotation, perspective, or non-uniform scale.
- Retained plots keep their last observed state and timestamp; downstream freshness checks must continue to reject stale data.
- No planting, harvesting, selling, or other game action is triggered by this component.

## Tests

The tracker tests cover registered pan identity preservation, state updates, new IDs, temporary disappearance, unstable and low-confidence registration, missing previous geometry, and ambiguous candidates.
