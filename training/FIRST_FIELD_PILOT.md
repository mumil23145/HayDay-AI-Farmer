# First field-annotation pilot

This is the next acceptance gate before collecting a large dataset or training a model.

## Purpose

Verify that the Android teaching workflow can produce correct, reusable instance-segmentation labels for individual Hay Day plots. This is a human annotation quality check, not an AI detection test.

## Pilot procedure

1. Open one clear, stable farm screenshot in **Teach Farm**.
2. Select exactly one class: `empty_plot`, `growing_wheat`, or `ripe_wheat`.
3. Trace the visible boundary of one plot with at least three points. Keep the polygon inside the plot and do not include neighbouring plots, roads, decorations, or UI.
4. Save the label, then reopen/review the saved frame and confirm that the polygon overlays the same field.
5. Repeat for 5-10 visible plots in the same screenshot, including more than one state only when the state is visually unambiguous.
6. Export the dataset ZIP and preserve the original screenshot/session identifiers.

## Acceptance checklist

- [ ] Every labelled polygon corresponds to one physical plot only.
- [ ] Adjacent plots have separate polygons and do not overlap.
- [ ] Each state label is visually justified; ambiguous examples are skipped.
- [ ] Saved polygons remain aligned after reopening the image.
- [ ] Export contains the source images, YOLO segmentation labels, and `annotations.jsonl` provenance manifest.
- [ ] The manifest links every image and label to the same source session.
- [ ] The dataset validator passes after the pilot data is arranged into the required split layout.
- [ ] Train/validation/test are split by source session/video, never by neighbouring frames from the same recording.

## Important split rule for a small pilot

Do not duplicate one screenshot or one gameplay session across train, validation, and test to fill the folders. For the initial pilot, keep the export in an unassigned/review area until multiple independent source sessions have been collected. A tiny pilot can validate annotation quality, but it is not enough to claim model accuracy or to train a useful detector.

## After the pilot

Review polygon alignment and class definitions first. Then collect varied independent sessions and build the dataset. Only after there are enough labelled examples from multiple sessions should the dataset be split and the training workflow run.

## Current project boundary

The app's annotation UI writes training examples. It does not train a model on the phone. The TFLite runtime can execute a compatible model, but the segmentation decoder and live field detections are not complete. Field tracking also depends on reliable detections in a shared registered scene coordinate system.
