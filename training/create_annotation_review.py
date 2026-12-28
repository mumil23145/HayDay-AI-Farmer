"""Create human-review overlays for YOLO segmentation annotations."""
from __future__ import annotations

import argparse
import html
from pathlib import Path

import cv2
import numpy as np

CLASSES = {"0": "empty_plot", "1": "growing_wheat", "2": "ripe_wheat"}
COLORS = {"0": (255, 120, 40), "1": (60, 210, 70), "2": (40, 150, 255)}
IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".bmp"}
SPLITS = ("train", "val", "test")


def parse_polygons(label_path: Path, width: int, height: int):
    polygons = []
    for line_no, line in enumerate(label_path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        parts = line.split()
        if len(parts) < 7 or (len(parts) - 1) % 2:
            raise ValueError(f"{label_path.name}:{line_no}: invalid segmentation row")
        class_id = parts[0]
        if class_id not in CLASSES:
            raise ValueError(f"{label_path.name}:{line_no}: unknown class id {class_id}")
        try:
            coords = np.asarray([float(value) for value in parts[1:]], dtype=np.float64)
        except ValueError as exc:
            raise ValueError(f"{label_path.name}:{line_no}: non-numeric coordinate") from exc
        if not np.isfinite(coords).all() or (coords < 0).any() or (coords > 1).any():
            raise ValueError(f"{label_path.name}:{line_no}: coordinates must be finite and in 0..1")
        points = coords.reshape(-1, 2)
        if len(points) < 3:
            raise ValueError(f"{label_path.name}:{line_no}: polygon needs at least 3 points")
        pixels = np.rint(points * np.asarray([width - 1, height - 1])).astype(np.int32)
        polygons.append((class_id, pixels))
    return polygons


def create_review_overlays(dataset_root: Path, output_root: Path) -> int:
    dataset_root, output_root = Path(dataset_root), Path(output_root)
    if output_root.exists() and any(output_root.iterdir()):
        raise ValueError(f"review output directory must be new or empty: {output_root}")
    output_root.mkdir(parents=True, exist_ok=True)
    cards = []
    count = 0
    for split in SPLITS:
        image_dir = dataset_root / "images" / split
        label_dir = dataset_root / "labels" / split
        if not image_dir.is_dir():
            continue
        if not label_dir.is_dir():
            candidates = [p for p in image_dir.iterdir()
                          if p.is_file() and p.suffix.lower() in IMAGE_SUFFIXES]
            if candidates:
                raise ValueError(f"{split}: matching label directory is missing for {len(candidates)} image(s)")
            continue
        for image_path in sorted(image_dir.iterdir()):
            if not image_path.is_file() or image_path.suffix.lower() not in IMAGE_SUFFIXES:
                continue
            label_path = label_dir / f"{image_path.stem}.txt"
            if not label_path.is_file():
                raise ValueError(f"{split}/{image_path.name}: matching label file not found")
            image = cv2.imread(str(image_path), cv2.IMREAD_COLOR)
            if image is None:
                raise ValueError(f"{split}/{image_path.name}: image cannot be decoded")
            polygons = parse_polygons(label_path, image.shape[1], image.shape[0])
            overlay = image.copy()
            for class_id, points in polygons:
                cv2.fillPoly(overlay, [points], COLORS[class_id])
            rendered = cv2.addWeighted(overlay, 0.28, image, 0.72, 0)
            for class_id, points in polygons:
                cv2.polylines(rendered, [points], True, COLORS[class_id], 2, cv2.LINE_AA)
                x, y = points[0]
                cv2.putText(rendered, CLASSES[class_id], (int(x), max(18, int(y) - 6)),
                            cv2.FONT_HERSHEY_SIMPLEX, 0.45, COLORS[class_id], 1, cv2.LINE_AA)
            relative_output = Path(split) / f"{image_path.stem}_review.jpg"
            destination = output_root / relative_output
            destination.parent.mkdir(parents=True, exist_ok=True)
            if not cv2.imwrite(str(destination), rendered):
                raise ValueError(f"could not write review image: {destination}")
            cards.append((split, image_path.name, relative_output.as_posix(), len(polygons)))
            count += 1

    items = []
    for split, filename, rendered_path, polygon_count in cards:
        items.append(
            "<article><h2>" + html.escape(split + " / " + filename) + "</h2>"
            + '<p>Polygon instances: ' + str(polygon_count) + '</p>'
            + '<a href="' + html.escape(rendered_path, quote=True) + '">'
            + '<img loading="lazy" src="' + html.escape(rendered_path, quote=True)
            + '" alt="Annotation overlay for ' + html.escape(filename, quote=True) + '"></a></article>'
        )
    document = """<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Hay Day annotation review</title>
<style>body{font:16px sans-serif;margin:1.5rem;background:#f5f5f5}
main{display:grid;grid-template-columns:repeat(auto-fit,minmax(320px,1fr));gap:1rem}
article{background:white;padding:1rem;border:1px solid #ddd;border-radius:8px}
img{width:100%;height:auto}h1{font-size:1.5rem}p{color:#444}</style></head>
<body><h1>Human review required</h1>
<p>Check each coloured polygon against the actual field boundary and class. This page does not score or certify annotation correctness.</p>
<main>""" + "".join(items) + "</main></body></html>"
    (output_root / "index.html").write_text(document, encoding="utf-8")
    return count


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    count = create_review_overlays(args.dataset, args.output)
    print(f"Created {count} annotation review image(s) in {args.output}")
    print("Open index.html and manually compare every polygon with the underlying field boundary.")


if __name__ == "__main__":
    main()
