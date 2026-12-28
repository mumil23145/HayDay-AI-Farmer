# Inspecting an exported TFLite model

After training and exporting a model, inspect the exact TFLite file before
writing the Android model contract or implementing a segmentation decoder.

## Run

Install one supported interpreter package in the training environment:

    pip install tflite-runtime

If a compatible tflite-runtime wheel is unavailable, install TensorFlow instead.
Then run:

    python training/inspect_tflite_model.py path/to/model.tflite --output tflite-model-inspection.json

The report records each input and output tensor's index, name, shape,
shape signature, data type, and quantization parameters.

## Important limitation

This report describes the interpreter-visible tensor signature only. It does
not establish whether an output is a detection tensor, a prototype mask,
already-decoded instance masks, or another representation. It also does not
prove the class order. Confirm those semantics from the exact exporter/version
and validate them against held-out labelled frames before creating
hayday-plot-seg.json or enabling plot detections.

The script deliberately marks decoder semantics as NOT_SPECIFIED. It never
guesses a decoder from tensor dimensions.
