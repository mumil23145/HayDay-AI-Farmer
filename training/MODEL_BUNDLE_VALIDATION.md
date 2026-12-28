# Validate a TFLite model bundle

After inspecting the exact exported `.tflite` file, create the Android contract
from the verified input/output metadata and confirmed exporter semantics.

Run:

    python training/inspect_tflite_model.py model.tflite --output inspection.json
    python training/validate_model_bundle.py inspection.json app/src/main/assets/models/hayday-plot-seg.json

The validator rejects mismatched input shape/type, unsupported preprocessing,
missing or duplicate output indices, placeholder output layouts, and incorrect
class order. It also requires the inspection report to mark decoder semantics
as `CONFIRMED`; that status must be set only after the exact export format and
class mapping have been verified.

A passing result proves metadata consistency only. It does not prove that
segmentation masks are decoded correctly or that plot detection is accurate.
Held-out labelled frames and decoder tests are still required before enabling
game-related decisions.
