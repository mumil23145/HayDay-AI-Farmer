# HayDay field-segmentation training

This folder defines the training and validation workflow for the future field detector. It does **not** contain a trained Hay Day model or a labelled gameplay dataset.

## Target classes

| ID | Class | Meaning |
|---:|---|---|
| 0 | empty_plot | Empty, prepared field |
| 1 | growing_wheat | Wheat planted but not ready |
| 2 | ripe_wheat | Wheat ready to harvest |

Roads, buildings, decorations, controls, and other scenery are background. If the model returns no field instance there, the Android app should treat that region as non-plot.

## Collect and annotate gameplay

1. Open **HayDay AI Farmer** and tap **Annotate training screenshots**.
2. Import a gameplay recording or use the explicit screenshot-save control during screen observation.
3. Review extracted frames and label each visible field individually.
4. Draw one polygon around each field and assign one of the three classes.
5. Save labels and export the dataset ZIP.

Video import only extracts candidate frames. It does not automatically identify fields, create labels, or train a model. Frames without labels remain unassigned. Do not label a group of adjacent plots as one large field.

## Dataset layout

Arrange reviewed data as:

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

Coordinates are normalized to 0..1. Use a polygon around the visible boundary of one field. Exclude genuinely ambiguous state labels rather than guessing.

## Split policy

- Split by gameplay session / original video, not by individual frames or crops from the same recording.
- Keep near-duplicate frames and crops in the same split.
- Use train for fitting, val for model selection, and test only for final evaluation.
- Include different zoom levels, camera positions, lighting, and UI states.
- Review masks carefully: neighbouring fields must remain separate instances.

## Prepare session-safe splits

The app ZIP is a raw export and is not ready for YOLO training. First extract it, then create a separate prepared dataset directory. The splitter copies annotated image/label pairs and keeps every frame from the same `session_id` in exactly one split.

```bash
python training/create_session_split.py /path/to/extracted-app-export /path/to/prepared-dataset --ratios 0.8 0.1 0.1 --seed 42
```

The output directory must be new or empty. At least three distinct annotated source sessions are required so train, val, and test each receive a complete session. The splitter refuses missing files, invalid paths, duplicate manifest paths, and basenames shared by different sessions. It does not overwrite a non-empty output directory. The ratio is an approximate image-count target; whole sessions are never broken apart, so actual split sizes can differ.

After splitting, validate the manifest and split leakage:

```bash
python training/validate_export_manifest.py /path/to/prepared-dataset
python training/validate_split_leakage.py /path/to/prepared-dataset
```

Then run the YOLO image/label validator described below. These tools check structure and provenance; they do not judge annotation quality or guarantee that the dataset is large or balanced enough to train a reliable model.

## Validate before training

Run:

```bash
python training/validate_dataset.py /absolute/path/to/hayday-field-dataset
```

The validator checks image/label pairing, image readability, known class IDs, polygon coordinate format, and normalized coordinate bounds. It reports instance counts per class. It does not determine whether a polygon follows the true field boundary; human review is still required.

## Review dataset balance and provenance

After preparing the split dataset, generate a count and provenance report:

```bash
python training/dataset_quality_report.py /path/to/prepared-dataset --json dataset-quality-report.json
```

The report counts images and polygon instances per class and split, lists source-session coverage, and flags missing classes, strong count imbalance, missing label pairs, and session leakage. It also checks that manifest image paths are safe and point to existing files, rejects duplicate image-path entries, and flags dataset images missing source-session records. It does not inspect whether polygons follow real field boundaries or whether images are visually diverse. A warning is a review signal, not an automatic instruction to duplicate or synthetically create samples. `training_readiness` intentionally remains `not_assessed`; training must wait for human visual review and a meaningful held-out evaluation plan.

## Visually review polygon annotations

After the structural validator passes, generate an HTML gallery with each image and its labelled polygons drawn over it:

```bash
python training/create_annotation_review.py /path/to/prepared-dataset /path/to/annotation-review
```

Open `annotation-review/index.html` in a browser. The overlay colours are blue for `empty_plot`, green for `growing_wheat`, and orange for `ripe_wheat`. Check every polygon against the actual field boundary, confirm neighbouring plots are separate, and verify the class matches the visible crop state. This tool only renders the existing labels; it does not decide whether they are correct. The output directory must be new or empty, and the source dataset is not modified.

## Analyze visual dataset coverage

Run this after preparing the session-safe dataset:

```bash
python training/dataset_coverage_analyzer.py /path/to/prepared-dataset --hash-distance 4 --json dataset-coverage-report.json
```

The analyzer reports image dimensions, broad aspect-ratio and brightness categories, image counts per split, and source-session coverage. It also compares 64-bit difference hashes to flag possible near-duplicate frames, including pairs that appear in different splits. These are review candidates, not proof of duplication: inspect the original images before removing or moving anything.

The analyzer cannot reliably infer Hay Day's in-game zoom level, camera position, field visibility, or annotation correctness from image statistics. `camera_zoom_assessment` therefore remains `not_inferred`. Use the report to identify possible gaps, then manually review screenshots from different zoom levels, camera positions, UI states, and crop stages. The tool does not modify the source dataset.

## Train

Update the `path` value in `training/dataset.yaml` to the dataset root, keeping `annotations.jsonl` at that root. The trainer requires this provenance manifest and checks that no `session_id` appears in more than one of `train`, `val`, and `test` before starting. If the same live teaching session or source video is split across folders, training stops with the offending session ID. Install a compatible Ultralytics package in a dedicated environment, and review its license before use. Then run:

```bash
python training/train.py --data training/dataset.yaml --model yolo11n-seg.pt --epochs 100 --imgsz 960
```

The canonical entry point is `train.py`. It trains the model, evaluates the best checkpoint on the held-out `test` split, and exports that checkpoint to TFLite by default. Use `--skip-export` to stop after evaluation. The older `train_segmentation.py` name is retained only as a compatibility wrapper. Training output is written under `runs/segment/<name>/`.

## Inspect and integrate the model

Do not ship a model until the held-out test set has been reviewed. Inspect the exact exported TFLite file:

```bash
python training/inspect_tflite_model.py path/to/model.tflite --output tflite-model-inspection.json
```

The inspection report records tensor signatures; it does not infer decoder semantics. Confirm the exact output representation and class order from the exporter and validate them against labelled frames before creating the Android model contract.

The Android app currently supports optional raw TFLite invocation behind a strict model contract. It does not yet decode segmentation outputs into field instances. Model conversion, mask reconstruction, coordinate mapping, and on-device performance must be validated before the decision planner can use live detections.

## Licensing

Ultralytics model/code licensing can impose AGPL-3.0 obligations or require a separate commercial license depending on how it is used and distributed. Review the current license before training with or distributing an Ultralytics-derived model in an app. This repository does not grant rights to third-party model weights or libraries.

## Annotation provenance manifest

Every saved annotation updates `dataset/annotations.jsonl` with one JSON record per image. The record links the image and YOLO label paths, source type, session ID, annotation status, polygon count, per-class instance counts, and update timestamp. Re-annotating the same image replaces its prior manifest record rather than creating a duplicate. Live teaching frame labels include the session ID in their label filename so frames with the same frame index from different demonstrations cannot overwrite one another.

The manifest is provenance and review metadata; it does not claim that the action shown in a frame has been inferred. Keep all frames from one live teaching session or source video in the same train/validation/test split to prevent near-duplicate leakage.
