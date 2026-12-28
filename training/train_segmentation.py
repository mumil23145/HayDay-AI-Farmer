#!/usr/bin/env python3
"""Train and export the HayDay plot instance-segmentation model.

Expected dataset layout:
  dataset/
    images/{train,val,test}/...
    labels/{train,val,test}/...
and a data.yaml with the three class names in the documented order.
"""
from pathlib import Path
import argparse
import sys

CLASSES = ["empty_plot", "growing_wheat", "ripe_wheat"]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="dataset/data.yaml")
    parser.add_argument("--model", default="yolo11n-seg.pt")
    parser.add_argument("--epochs", type=int, default=100)
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--batch", type=int, default=8)
    parser.add_argument("--device", default="0")
    parser.add_argument("--project", default="runs/hayday")
    args = parser.parse_args()

    data = Path(args.data)
    if not data.is_file():
        sys.exit(f"Dataset config not found: {data}")
    try:
        import yaml
        config = yaml.safe_load(data.read_text(encoding="utf-8"))
    except Exception as exc:
        sys.exit(f"Could not read dataset YAML: {exc}")

    names = config.get("names") if isinstance(config, dict) else None
    if isinstance(names, dict):
        names = [names[k] for k in sorted(names, key=lambda x: int(x))]
    if names != CLASSES:
        sys.exit(f"Class order must be exactly: {CLASSES}; found: {names}")

    from ultralytics import YOLO
    model = YOLO(args.model)
    result = model.train(
        data=str(data), task="segment", epochs=args.epochs,
        imgsz=args.imgsz, batch=args.batch, device=args.device,
        project=args.project, name="hayday-plot-seg", patience=25,
        seed=42, deterministic=True, plots=True
    )
    best = Path(result.save_dir) / "weights" / "best.pt"
    if not best.is_file():
        sys.exit(f"Training finished but best checkpoint is missing: {best}")

    trained = YOLO(str(best))
    metrics = trained.val(data=str(data), split="test", imgsz=args.imgsz)
    print("TEST METRICS")
    print(metrics)
    trained.export(format="tflite", imgsz=args.imgsz, int8=False)
    print(f"Best checkpoint: {best}")
    print("TFLite export requested. Review export logs and validate on-device before use.")

if __name__ == "__main__":
    main()
