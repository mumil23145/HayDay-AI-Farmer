# HayDay field-segmentation training

This folder defines the first reproducible training workflow for the field detector. It does **not** contain a trained Hay Day model.

## Target classes

The model segments each individual field as one instance and assigns one class:

| ID | Class | Meaning |
|---:|---|---|
| 0 | empty_plot | Empty, prepared field |
| 1 | growing_wheat | Wheat planted but not ready |
| 2 | ripe_wheat | Wheat ready to harvest |

Roads, buildings, decorations, controls, and other scenery are background. If the model returns no field instance there, the Android app treats that region as non-plot.

## Import a gameplay video on Android

1. Open **HayDay AI Farmer** and tap **Annotate training screenshots**.
2. Tap **Import gameplay video** and choose a recording from the phone.
3. The app extracts one candidate frame every 1.5 seconds into its private dataset storage. It also writes a CSV manifest with the source filename and timestamps.
4. Tap **Next video frame** to review the extracted frames.
5. Select the correct class, then mark the boundary of **one individual field** with at least three points and tap **Add field**. Repeat for every visible field in that frame.
6. Tap **Save labels** before moving to the next frame.
7. Use **Export dataset ZIP** to save the images, manifests, and labels to a location you choose.

Importing a video only extracts candidate frames. It does not automatically identify fields, create labels, or train a model. Frames without labels remain unassigned. Do not label a whole group of adjacent plots as one large field.

## Optional desktop extraction

For longer recordings, the repository also includes a Python utility:

```bash
python -m pip install -r training/requirements.txt
python training/extract_frames.py gameplay.mp4 --output dataset/unassigned --interval 1.5 --session-id farm-session-01
```

The script skips frames that are too similar to the last saved frame and writes a CSV manifest plus a JSON session record. It does not label frames or automatically split the dataset.

## Dataset layout

After review, arrange the labelled images as follows:

```
dataset/
  images/
    train/
    val/
    test/
  labels/
    train/
    val/
    test/
```

Each image must have a matching YOLO segmentation text file with the same base name. Each non-empty label line is:

```
<class_id> x1 y1 x2 y2 x3 y3 ... xn yn
```

Coordinates are normalized to 0..1. Use a polygon around the visible boundary of one field. A field with an uncertain state should be excluded from state training rather than guessed.

## Split policy

- Split by gameplay session / original video, not by individual frames or cropped tiles from the same recording.
- Keep near-duplicate frames and crops in the same split.
- Use train for fitting, val for model selection, and test only for final evaluation.
- Include different zoom levels, camera positions, lighting, and UI states in all splits.
- Review masks carefully: neighbouring fields must remain separate instances.

## Validate before training

After arranging labelled images into the `images/train|val|test` and
`labels/train|val|test` folders, run:

```bash
python training/validate_dataset.py /absolute/path/to/hayday-field-dataset
```

The validator checks image/label pairing, image readability, known class IDs,
polygon coordinate format and normalized coordinate bounds. It reports the
number of instances per class. It does not judge whether a polygon follows the true visual field boundary; that still requires human review.

## Training

Install a compatible Ultralytics package in a separate Python environment, review its license for your intended distribution, then run:

```bash
python training/train.py --data training/dataset.yaml --model yolo11n-seg.pt --epochs 100 --imgsz 960
```

The script writes training output under `runs/segment/`. It does not automatically copy a model into the Android app.

## Export and Android integration

Do not export or ship a model until the held-out test set has been reviewed. The Android runtime and output decoder must match the exact exported model format. Model conversion, mask reconstruction, coordinate mapping, and on-device performance will be validated as a separate step.

## Licensing

Ultralytics model/code licensing can impose AGPL-3.0 obligations or require a separate commercial license depending on how it is used and distributed. Review the current license before training with or distributing an Ultralytics-derived model in an app. This repository does not grant rights to third-party model weights or libraries.
