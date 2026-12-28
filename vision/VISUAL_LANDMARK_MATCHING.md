# Visual landmark matching baseline

`BitmapPatchLandmarkMatcher` is the first on-device visual matching stage.
It samples high-gradient patch features across a grid, builds normalized grayscale
patch descriptors at several patch radii, performs nearest-neighbor matching in
both directions, and returns mutual landmark correspondences for geometric
registration. Multi-radius descriptors are intended to tolerate moderate
apparent scale changes by comparing each feature across the configured patch
scales.

The capture service compares downscaled consecutive frames (360 px wide) and
reports whether the estimated similarity transform is stable. The previous
frame is replaced after each comparison to bound memory use.

## Safety and limitations

- This is a lightweight patch matcher, not a trained detector and not full ORB.
- Multi-radius matching is only a scale-tolerance improvement; it is not
  guaranteed scale invariance and may increase false matches and CPU cost.
- It estimates only uniform scale and translation. Camera rotation, perspective,
  animations, popups, and large scene changes can make registration unreliable.
- A stable status is diagnostic only. It does not authorize plot actions or map
  updates; farm-map association remains gated on a stable transform and valid
  plot detections in shared scene coordinates.
- The service does not yet detect plot polygons or merge observations from
  captured frames. Those require the segmentation decoder and scene-coordinate
  integration.
- Validate on recorded gameplay frames at multiple zoom levels before relying
  on the result. If matches are insufficient or inconsistent, the safe result
  is no registration.
