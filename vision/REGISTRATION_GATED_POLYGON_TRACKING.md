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
2. Require stable registration, confidence >= 0.70 by default, valid inlier metadata, and scale in [0.5, 2.0].
3. Validate polygon boundaries as simple (non-self-intersecting) polygons.
4. Use `PolygonAssociation` to associate transformed current polygons with previous stable IDs.
5. Transform current plot centers into the same shared-scene coordinate system before storing them.
6. Update state, confidence, and last-seen time for matched plots while preserving their IDs.
7. Retain unmatched previous plots and their last valid polygon geometry for the configured retention interval (120 seconds by default).
8. Assign fresh numeric IDs to unmatched current detections.
9. Return the updated polygon map alongside the snapshot so the next frame can continue association without losing geometry.

Ambiguous polygon associations reject the entire update rather than guessing and risking an identity swap.

## Limitations

- This component does not detect plots, segment polygons, find visual landmarks, or estimate camera motion.
- It depends on upstream polygon detections and a valid camera registration.
- Polygon similarity currently uses bounding-box IoU as one approximate score component, not exact polygon IoU.
- Previous polygon geometry is required for every plot in the supplied snapshot; callers must keep that geometry synchronized with retained map records.
- The accepted result returns `polygonsById` in shared-scene coordinates, keyed to exactly the IDs in its snapshot. Callers should persist this pair atomically for the next update.
- The registration model supports uniform scale and translation only; it does not correct rotation, perspective, or non-uniform scale.
- Retained plots keep their last observed state and timestamp; downstream freshness checks must continue to reject stale data.
- No planting, harvesting, selling, or other game action is triggered by this component.

## Tests

The tracker tests cover registered pan identity preservation, state updates, new IDs, temporary disappearance, unstable and low-confidence registration, missing previous geometry, and ambiguous candidates.
