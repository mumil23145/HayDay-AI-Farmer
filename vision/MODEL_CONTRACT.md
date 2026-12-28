# TFLite model contract

The Android app must not infer a YOLO segmentation decoder from tensor shapes alone. Exported TFLite models can use different output layouts, class ordering, preprocessing, and mask representations.

## Required asset

When a trained model is ready, provide both files:

- `app/src/main/assets/models/hayday-plot-seg.tflite`
- `app/src/main/assets/models/hayday-plot-seg.json`

The JSON file is deliberately not populated with guessed dimensions or tensor indices. Read those values from the exact exported model and its export configuration.

## Contract format version 1

```json
{
  "format_version": 1,
  "input": {
    "shape": [1, 0, 0, 3],
    "data_type": "FLOAT32",
    "color_order": "RGB",
    "normalization": "ZERO_TO_ONE"
  },
  "outputs": [
    {
      "tensor_index": 0,
      "layout": "REPLACE_WITH_EXACT_EXPORT_LAYOUT"
    }
  ],
  "class_names": [
    "empty_plot",
    "growing_wheat",
    "ripe_wheat"
  ]
}
```

The zero dimensions and layout string above are placeholders, not valid production metadata. Replace them with the exact tensor shape and decoder layout before packaging the model.

## Validation rules

- Format version must be supported.
- Input shape and data type must match the TFLite interpreter.
- Output indices must exist and must not be duplicated.
- Class order must be exactly empty plot, growing wheat, ripe wheat.
- Color order and normalization must be declared explicitly.
- The current Android preprocessor supports RGB with zero-to-one FLOAT32 input, plus the quantized UINT8/INT8 paths. Other preprocessing modes require implementation before use.
- A valid metadata file does not itself prove that the output decoder is implemented or accurate.

## Safety boundary

Until the exact export signature and decoder have been implemented and tested against held-out images, raw model outputs must never be reported as plot detections and must never trigger game actions.
