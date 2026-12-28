# Registration-gated farm tracking

RegistrationGatedFarmMapTracker is the boundary between camera registration and persistent farm-map identity association.

## Input coordinate contract

- Each incoming plot center is normalized to the current frame (0..1).
- ScaleTranslationRegistration maps current-frame coordinates into the previous shared scene/map coordinate system: previous = scale * current + translation.
- The caller supplies plot state, confidence, and capture timestamps. This component does not detect or classify plots and does not estimate motion.

## Acceptance rules

An update is rejected unless registration is marked stable, its confidence meets the configured threshold, its transform and match metadata are valid, and every transformed plot center remains inside the normalized shared scene. Rejected updates do not call the map merger and therefore cannot create IDs.

Accepted detections are transformed before FarmMapMerger performs its one-to-one nearest-center association. Existing IDs are preserved for matches; unmatched detections may receive new IDs according to the merger policy.

## Safety and limitations

- The transform is only uniform scale plus translation. Rotation, perspective, non-uniform scaling, and large scene changes are not represented.
- A stable registration estimate is a geometric confidence gate, not proof that visual correspondences are semantically correct.
- The upstream matcher and transform thresholds still require validation on recorded Hay Day frames at multiple zoom levels.
- This layer does not provide polygon tracking or polygon-to-plot association. Current-frame polygons must still be decoded and associated separately.
- It does not authorize taps, harvesting, planting, or selling. No game actions are performed by this tracker.
