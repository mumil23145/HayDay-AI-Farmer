"""Validate YOLO instance-segmentation dataset structure and polygon labels."""
from __future__ import annotations
import argparse
import math
from pathlib import Path
import cv2

CLASSES = {"0": "empty_plot", "1": "growing_wheat", "2": "ripe_wheat"}
IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".bmp"}
SPLITS = ("train", "val", "test")


def polygon_area(points: list[tuple[float, float]]) -> float:
    """Return the absolute shoelace area of a normalized polygon."""
    return abs(sum(
        x1 * y2 - x2 * y1
        for (x1, y1), (x2, y2) in zip(points, points[1:] + points[:1])
    )) / 2.0

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path, help="Dataset root containing images/ and labels/")
    parser.add_argument("--allow-empty-splits", action="store_true",
                        help="Do not fail when a split has no images (for staged dataset preparation)")
    args = parser.parse_args()
    root = args.dataset
    errors: list[str] = []
    total_images = 0
    total_instances = 0
    counts = {name: 0 for name in CLASSES.values()}

    for split in SPLITS:
        image_dir = root / "images" / split
        label_dir = root / "labels" / split
        if not image_dir.is_dir() or not label_dir.is_dir():
            if not args.allow_empty_splits:
                errors.append(f"{split}: expected both {image_dir} and {label_dir}")
            continue
        images = {p.stem: p for p in image_dir.iterdir() if p.is_file() and p.suffix.lower() in IMAGE_SUFFIXES}
        labels = {p.stem: p for p in label_dir.glob("*.txt") if p.is_file()}
        for stem in sorted(images.keys() - labels.keys()):
            errors.append(f"{split}/{stem}: image has no matching label file")
        for stem in sorted(labels.keys() - images.keys()):
            errors.append(f"{split}/{stem}: label has no matching image")

        for stem in sorted(images.keys() & labels.keys()):
            image_path = images[stem]
            image = cv2.imread(str(image_path))
            if image is None:
                errors.append(f"{split}/{image_path.name}: image cannot be decoded")
                continue
            total_images += 1
            lines = labels[stem].read_text(encoding="utf-8").splitlines()
            if not lines:
                errors.append(f"{split}/{stem}: empty label file; confirm intentional background-only image")
                continue
            for line_no, line in enumerate(lines, 1):
                parts = line.split()
                where = f"{split}/{stem}:{line_no}"
                if len(parts) < 7 or (len(parts) - 1) % 2:
                    errors.append(f"{where}: segmentation needs class plus at least 3 x/y points")
                    continue
                class_id = parts[0]
                if class_id not in CLASSES:
                    errors.append(f"{where}: unknown class id {class_id}")
                    continue
                try:
                    coords = [float(value) for value in parts[1:]]
                except ValueError:
                    errors.append(f"{where}: non-numeric polygon coordinate")
                    continue
                if any(not math.isfinite(value) or not 0.0 <= value <= 1.0 for value in coords):
                    errors.append(f"{where}: polygon coordinates must be finite and normalized to 0..1")
                    continue
                points = list(zip(coords[0::2], coords[1::2]))
                if len(set(points)) < 3:
                    errors.append(f"{where}: polygon has fewer than 3 unique points")
                    continue
                if polygon_area(points) <= 1e-6:
                    errors.append(f"{where}: polygon area is zero or too small to represent a field")
                    continue
                counts[CLASSES[class_id]] += 1
                total_instances += 1

    print(f"Validated images: {total_images}")
    print(f"Polygon instances: {total_instances}")
    for name, count in counts.items():
        print(f"{name}: {count}")
    if errors:
        print(f"\nFAILED: {len(errors)} issue(s)")
        for issue in errors[:100]:
            print(f"- {issue}")
        if len(errors) > 100:
            print(f"... and {len(errors) - 100} more")
        raise SystemExit(1)
    if total_images == 0 or total_instances == 0:
        raise SystemExit("No labelled images/instances found; dataset is not ready for training.")
    print("\nPASS: dataset structure and polygon labels look valid.")

if __name__ == "__main__":
    main()