# Android TensorFlow Lite model integration

The Android app now includes the TensorFlow Lite interpreter runtime and a small
model loader at:

`app/src/main/java/com/hayday/aifarmer/vision/TfliteModelRuntime.kt`

## Model location

When a trained model is ready, package it at:

`app/src/main/assets/models/hayday-plot-seg.tflite`

The loader currently checks that the asset exists, opens the interpreter, and
reports the input/output tensor shapes and data types. If the asset is missing
or invalid, loading returns null.

## Important limitation

This is runtime initialization and model-signature inspection, not plot
detection. The app does not yet preprocess frames, invoke the model, decode
YOLO instance-segmentation outputs, or map detections to plot states.

Before enabling inference, record the exact exported model signature:
- input tensor dimensions and data type;
- RGB/BGR channel order and normalization;
- output tensor count, dimensions, and data types;
- mask prototype and detection tensor layout;
- confidence and non-maximum-suppression behavior.

Implement and test the decoder against that exact signature. Do not infer
empty/growing/ripe plot states from unverified output layouts. Keep all game
actions disabled until independent validation demonstrates reliable detection.
