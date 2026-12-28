# Scale and translation registration

This estimator extends the geometric model available to future scene-map
registration. It estimates a uniform scale and x/y translation from landmark
correspondences supplied by a matcher.

## Scope

- Estimates a robust median scale from pairwise landmark distances.
- Estimates translation after applying that scale.
- Rejects invalid matches and scales outside configured bounds.
- Reports residual-based inliers and a stability decision.

## Limits and safety

- It does not detect or match landmarks.
- It does not estimate rotation, perspective, or a homography.
- The current bitmap patch matcher is not scale-invariant. Therefore this
  estimator does not, by itself, make zoomed screenshots match successfully.
- Do not merge plot observations unless registration is stable and the
  upstream matcher has been validated for the relevant camera change.
- No gameplay actions are authorized by this estimator.
