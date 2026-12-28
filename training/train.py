"""Train an experimental YOLO instance-segmentation field model.

Requires a separately installed Ultralytics package. No dataset or weights are
included in this repository. See training/README.md before running.
"""
from __future__ import annotations

import argparse
from pathlib import Path


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="training/dataset.yaml")
    parser.add_argument("--model", default="yolo11n-seg.pt")
    parser.add_argument("--epochs", type=int, default=100)
    parser.add_argument("--imgsz", type=int, default=960)
    parser.add_argument("--batch", type=int, default=8)
    parser.add_argument("--device", default=None)
    args = parser.parse_args()

    data = Path(args.data)
    if not data.is_file():
        raise SystemExit(f"Dataset YAML not found: {data}")

    try:
        from ultralytics import YOLO
    except ImportError as exc:
        raise SystemExit(
            "Ultralytics is not installed. Install it in a dedicated training "
            "environment after reviewing its license."
        ) from exc

    model = YOLO(args.model)
    model.train(
        task="segment",
        data=str(data),
        epochs=args.epochs,
        imgsz=args.imgsz,
        batch=args.batch,
        device=args.device,
        project="runs/segment",
        name="hayday-field-v1",
        seed=42,
        deterministic=True,
        patience=25,
        plots=True,
    )
    model.val(data=str(data), split="test", plots=True)


if __name__ == "__main__":
    main()
