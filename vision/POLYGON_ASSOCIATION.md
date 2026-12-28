# Registration-Gated Polygon Association

## Purpose

`PolygonAssociation` links current-frame polygon detections to previous stable
plot IDs after a trusted `ScaleTranslationRegistration` has mapped the current
frame into the previous scene coordinate system.

It is a geometry association component only. It does not detect plots, find
visual landmarks, estimate camera motion, or perform game actions.

## Coordinate contract

- Every input vertex is a normalized coordinate in the inclusive 0..1 range.
- Registration follows `previous = scale * current + translation`.
- The transform is applied to every vertex, not only to a polygon center.
- If any transformed vertex leaves the shared scene bounds, the whole
  association request is rejected.

## Matching

The current implementation combines:
- bounding-box intersection-over-union,
- polygon centroid proximity, and
- polygon area ratio.

This is a practical shape/footprint similarity score, not exact polygon IoU.
Candidate pairs below the configured minimum score are ignored. Remaining
pairs are assigned one-to-one using a rectangular Hungarian optimization, maximizing the total accepted similarity score instead of relying on a locally greedy edge choice. Dummy assignments allow previous plots to remain unmatched when no acceptable current candidate exists. If either a previous
polygon or a current polygon has two near-equal candidate scores within the
ambiguity margin, the whole request is rejected rather than guessing an ID.

Unmatched current detections are returned without a previous ID. This component
does not create IDs or maintain temporal retention; those responsibilities
remain with the farm-map layer.

## Limitations

- The similarity uses polygon area and centroid but uses bounding-box IoU as
  its overlap term; irregular or strongly concave shapes can be less well
  distinguished than with exact polygon intersection.
- Only uniform scale and translation are supported by the registration type.
  Rotation, perspective, and non-uniform scaling are not handled.
- Input polygons must be valid, non-degenerate, normalized polygons.
- A stable registration is necessary but does not prove that the upstream
  landmark matches or polygon detections are correct.
- No detector or end-to-end live tracking pipeline is wired by this component.

## Tests

The unit tests cover camera pan/zoom transformation, stable-ID preservation,
unstable registration rejection, out-of-bounds rejection, invalid geometry,
unmatched detections, empty inputs, and one-to-one global assignment.
