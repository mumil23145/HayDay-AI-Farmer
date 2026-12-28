# Scene registration (translation-only)

This module estimates a translation between two normalized camera frames from
landmark correspondences supplied by a future visual feature detector/matcher.

## What it does

- Requires a minimum number of valid matched landmarks.
- Estimates horizontal and vertical translation using the median displacement.
- Counts inliers within a configurable residual threshold.
- Reports confidence, inlier count, and a stable/unstable decision.
- Exposes coordinate transformation helpers for current-frame points.

## What it does not do

- It does not detect or match landmarks in screenshots.
- It does not estimate rotation, scale, perspective, or a homography.
- It does not move the camera or merge farm maps itself.
- It must not be used to merge plot observations unless `stable == true`.

A future OpenCV feature-matching component must produce the landmark correspondences.
Only after registration is stable should plot detections be transformed into the
shared scene coordinate system and passed to `FarmMapMerger`. If there are too few
matches or the correspondences disagree, the estimator returns null or an unstable
result; the safe behavior is to hold the current map and request another view.
