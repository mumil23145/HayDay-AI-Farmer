# Scale and translation registration

This estimator extends the geometric model available to future scene-map
registration. It estimates a uniform scale and x/y translation from landmark
correspondences supplied by a matcher.

## Scope

- Generates scale hypotheses from pairwise landmark-distance ratios.
- Scores each hypothesis by geometric residual consensus.
- Refines the best hypothesis using its inlier correspondences.
- Rejects invalid matches and scales outside configured bounds.
- Reports residual-based inliers and a stability decision.
- Unit tests cover zoom/translation, invalid scale, insufficient matches, and
  one or two mismatched landmarks.

## Limits and safety

- It does not detect or match landmarks.
- It does not estimate rotation, perspective, or a homography.
- The current bitmap patch matcher is not scale-invariant. Therefore this
  estimator does not, by itself, make zoomed screenshots match successfully.
- Consensus scoring tolerates a minority of bad correspondences only when
  enough geometrically consistent matches remain; it is not a guarantee against
  a poor or spatially biased matcher.
- Do not merge plot observations unless registration is stable and the
  upstream matcher has been validated for the relevant camera change.
- No gameplay actions are authorized by this estimator.
