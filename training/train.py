"""Train, evaluate, and export an experimental YOLO field-segmentation model.

Requires a separately installed Ultralytics package. No dataset or weights are
included in this repository. See training/README.md before running.
"""
from __future__ import annotations

import argparse
from pathlib import Path
import yaml

from validate_split_leakage import validate_split_leakage


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="training/dataset.yaml")
    parser.add_argument("--model", default="yolo11n-seg.pt")
    parser.add_argument("--epochs", type=int, default=100)
    parser.add_argument("--imgsz", type=int, default=960)
    parser.add_argument("--batch", type=int, default=8)
    parser.add_argument("--device", default=None)
    parser.add_argument("--project", default="runs/segment")
    parser.add_argument("--name", default="hayday-field-v1")
    parser.add_argument("--skip-export", action="store_true",
                        help="Train and test only; do not export a TFLite file.")
    args = parser.parse_args()

    data = Path(args.data)
    if not data.is_file():
        raise SystemExit(f"Dataset YAML not found: {data}")
    if args.epochs < 1 or args.imgsz < 32 or args.batch < 1:
        raise SystemExit("epochs, batch, and image size must be positive (imgsz >= 32).")

    try:
        from ultralytics import YOLO
    except ImportError as exc:
        raise SystemExit(
            "Ultralytics is not installed. Install it in a dedicated training "
            "environment after reviewing its license."
        ) from exc

    dataset_config = yaml.safe_load(data.read_text(encoding="utf-8")) or {}
    dataset_root_value = dataset_config.get("path")
    if not dataset_root_value:
        raise SystemExit("Dataset YAML must define its dataset root with 'path'.")
    dataset_root = Path(dataset_root_value)
    if not dataset_root.is_absolute():
        dataset_root = data.parent / dataset_root
    manifest = dataset_root / "annotations.jsonl"
    if manifest.is_file():
        issues = validate_split_leakage(dataset_root, manifest)
        if issues:
            raise SystemExit("Dataset session leakage detected:\n" + "\n".join(f"- {issue}" for issue in issues))
        print("Dataset provenance check passed: no session spans multiple splits.")
    else:
        raise SystemExit(
            f"Dataset provenance manifest not found: {manifest}. "
            "Export the annotated dataset with annotations.jsonl so sessions can be kept together."
        )

    model = YOLO(args.model)
    model.train(
        task="segment",
        data=str(data),
        epochs=args.epochs,
        imgsz=args.imgsz,
        batch=args.batch,
        device=args.device,
        project=args.project,
        name=args.name,
        seed=42,
        deterministic=True,
        patience=25,
        plots=True,
    )

    best = Path(args.project) / args.name / "weights" / "best.pt"
    if not best.is_file():
        raise SystemExit(f"Training finished but best checkpoint was not found: {best}")

    trained = YOLO(str(best))
    metrics = trained.val(data=str(data), split="test", imgsz=args.imgsz,
                          device=args.device, plots=True)
    print("Held-out test metrics:")
    print(metrics)
    print(f"Best checkpoint: {best}")

    if not args.skip_export:
        exported = trained.export(format="tflite", imgsz=args.imgsz, int8=False)
        print(f"TFLite export: {exported}")
        print("Inspect the exact export and confirm decoder semantics before Android integration.")


if __name__ == "__main__":
    main()
