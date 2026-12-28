# Visual landmark matching baseline

`BitmapPatchLandmarkMatcher` is the first on-device visual matching stage.
It samples high-gradient patch features across a grid, builds normalized grayscale
patch descriptors, performs nearest-neighbor matching in both directions, and
returns mutual landmark correspondences for the translation estimator.

The capture service compares downscaled consecutive frames (360 px wide) and
reports whether the estimated translation is stable. The previous frame is
replaced after each comparison to bound memory use.

## Safety and limitations

- This is a lightweight patch matcher, not a trained detector and not full ORB.
- It estimates translation only. Camera rotation, zoom changes, perspective,
  animations, popups, and large scene changes can make registration unreliable.
- A stable status is diagnostic only. It does not authorize plot actions or map
  updates; farm-map association remains gated on a stable transform and valid
  plot detections in shared scene coordinates.
- The service does not yet detect plot polygons or merge observations from
  captured frames. Those require the segmentation decoder and scene-coordinate
  integration.
- If matches are insufficient or inconsistent, the safe result is no registration.
