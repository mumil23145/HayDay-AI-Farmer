# Field model status

Status: **training preparation only — no trained model is included.**

Implemented in Android:
- MediaProjection frame capture.
- RGBA frame to Bitmap conversion.
- Vision pipeline interface.
- Plot state and polygon data contract.

Prepared:
- Three field-instance classes and dataset layout.
- Annotation checklist.
- Reproducible training entry point.

Not yet implemented:
- A Hay Day-trained segmentation model.
- Model export and Android inference runtime.
- Segmentation-mask decoding and screen-coordinate mapping.
- Accuracy evaluation on an independent test set.
- Any automated game input.

The detector must remain disabled until test-set quality and on-device inference are verified.
