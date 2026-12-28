# HayDay plot segmentation training

This folder contains the reproducible training entry point for the future on-device
plot detector. The Android app does **not** contain a trained model yet.

## Classes (fixed order)

0. `empty_plot`
1. `growing_wheat`
2. `ripe_wheat`

Annotate the complete visible plot boundary as a YOLO segmentation polygon.
Do not label roads, buildings, decorations, crop signs, or UI panels as plots.
Use whole recording sessions for train/validation/test separation; never randomly
split adjacent frames from the same short video across all three sets.

## Dataset structure

```
dataset/
  data.yaml
  images/train/
  images/val/
  images/test/
  labels/train/
  labels/val/
  labels/test/
```

Example `data.yaml`:

```yaml
path: /content/dataset
train: images/train
val: images/val
test: images/test
names:
  0: empty_plot
  1: growing_wheat
  2: ripe_wheat
```

## Training and export

Install a compatible Ultralytics environment and PyYAML, then run:

```bash
python train_segmentation.py --data dataset/data.yaml --epochs 100 --imgsz 640
```

The script trains a small segmentation model, evaluates it on the held-out test
split, and requests a TFLite export. Keep the test results and export logs with
the model artifact. Do not copy a model into the Android app until the exported
model's input/output tensors and class mapping have been checked against the
Android decoder.

## Required validation before enabling detection

- Test on screenshots and recording sessions not used for training.
- Report per-class precision/recall and mask mAP/IoU.
- Check multiple zoom levels, camera positions, crop growth stages, and UI overlays.
- Reject low-confidence or malformed masks; never treat an absent detection as an
  empty plot.
- Keep the app in observation-only mode until the model is validated.

## Licensing

Review the current Ultralytics licensing terms before distributing a model or
application built with its code. This training script is infrastructure, not a
trained or validated Hay Day model.
