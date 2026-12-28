# Field model status

Status: **model/data preparation and raw inference plumbing only — no trained Hay Day model is included.**

## Implemented

- Android MediaProjection frame capture and RGBA-to-Bitmap conversion.
- Sampled-frame pipeline with optional TensorFlow Lite runtime loading.
- Explicit JSON model-contract loading and input/output signature checks.
- Raw TFLite invocation when both model and contract assets are present.
- Training screenshot/video annotation and dataset export workflow.
- Dataset validation, training entry point, TFLite inspection, and model-bundle validation tools.
- Goal parsing and a pure-Kotlin decision-planning layer with stale-observation and geometry checks.
- Scene-registration estimators and diagnostic landmark matching.

## Not yet implemented or verified

- A trained Hay Day field-segmentation model and its matching model-contract asset.
- A model-specific segmentation output decoder and field polygon reconstruction.
- End-to-end live field detections connected to the farm map and decision planner.
- Independent held-out accuracy results across gameplay sessions, zoom levels, and camera positions.
- Device-level inference performance and memory validation on the target Android phone.
- Safe, verified game-input execution. No game input is currently sent.

## Required completion gates

1. Collect and manually annotate diverse gameplay frames, keeping adjacent frames from one session in one split.
2. Train and evaluate on a held-out test split; report per-class precision/recall and segmentation metrics.
3. Inspect the exact TFLite export and confirm its tensor semantics and class mapping.
4. Implement and unit-test the matching decoder, including mask-to-screen coordinate mapping.
5. Validate stable field tracking and decision output on real gameplay recordings.
6. Test on the target Android device for latency, thermal behavior, and memory stability.
7. Keep all game actions disabled until the preceding gates pass and action safeguards are separately verified.

Raw tensor inference, a passing Android build, or an empty plot count must never be described as successful field detection.
