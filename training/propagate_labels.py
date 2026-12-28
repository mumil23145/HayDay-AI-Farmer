#!/usr/bin/env python3
"""Propagate reviewed YOLO-segmentation seed masks to nearby video frames.

This creates *review-required proposals*, not ground-truth labels. It uses dense
optical flow and deliberately stops when tracking confidence falls below a
threshold. Never use the proposals as final labels without visual review.
"""
from __future__ import annotations

import argparse
from pathlib import Path
import cv2
import numpy as np

IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp"}
CLASS_IDS = {0, 1, 2}


def read_yolo_polygons(path: Path, width: int, height: int):
    objects = []
    for line_no, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        p = line.split()
        if len(p) < 7 or (len(p) - 1) % 2:
            raise ValueError(f"{path}:{line_no}: invalid segmentation row")
        cls = int(p[0])
        if cls not in CLASS_IDS:
            raise ValueError(f"{path}:{line_no}: unsupported class {cls}")
        xy = np.asarray([float(x) for x in p[1:]], np.float32).reshape(-1, 2)
        if not np.isfinite(xy).all() or (xy < 0).any() or (xy > 1).any():
            raise ValueError(f"{path}:{line_no}: coordinates must be in 0..1")
        xy[:, 0] *= width - 1
        xy[:, 1] *= height - 1
        mask = np.zeros((height, width), np.uint8)
        cv2.fillPoly(mask, [np.round(xy).astype(np.int32)], 1)
        objects.append((cls, mask))
    return objects


def mask_to_yolo(mask: np.ndarray, cls: int, width: int, height: int):
    contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not contours:
        return None
    contour = max(contours, key=cv2.contourArea)
    contour = cv2.approxPolyDP(contour, 0.0025 * cv2.arcLength(contour, True), True)
    pts = contour.reshape(-1, 2)
    if len(pts) < 3 or cv2.contourArea(contour) < 100:
        return None
    values = [str(cls)]
    for x, y in pts:
        values.extend((f"{x / max(1, width - 1):.6f}", f"{y / max(1, height - 1):.6f}"))
    return " ".join(values)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--frames", type=Path, required=True, help="Ordered frame directory")
    ap.add_argument("--seed-image", type=Path, required=True, help="Reviewed seed frame")
    ap.add_argument("--seed-label", type=Path, required=True, help="YOLO polygon label for seed")
    ap.add_argument("--output", type=Path, required=True, help="Output proposal label directory")
    ap.add_argument("--max-frames", type=int, default=12, help="Maximum frames propagated forward")
    ap.add_argument("--min-valid", type=float, default=0.80, help="Minimum flow-valid pixel fraction")
    ap.add_argument("--max-flow", type=float, default=35.0, help="Reject extreme mean flow magnitude")
    args = ap.parse_args()

    files = sorted(p for p in args.frames.iterdir() if p.suffix.lower() in IMAGE_EXTS)
    try:
        seed_index = files.index(args.seed_image)
    except ValueError:
        raise SystemExit("Seed image must be inside --frames and match its exact filename.")
    if not files:
        raise SystemExit("No frames found.")

    previous = cv2.imread(str(files[seed_index]), cv2.IMREAD_GRAYSCALE)
    if previous is None:
        raise SystemExit("Could not read seed image.")
    h, w = previous.shape
    objects = read_yolo_polygons(args.seed_label, w, h)
    args.output.mkdir(parents=True, exist_ok=True)
    seed_out = args.output / (files[seed_index].stem + ".txt")
    seed_out.write_text(args.seed_label.read_text(encoding="utf-8"), encoding="utf-8")

    made = 0
    for path in files[seed_index + 1: seed_index + 1 + args.max_frames]:
        current = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
        if current is None or current.shape != previous.shape:
            print(f"STOP {path.name}: unreadable frame or resolution changed")
            break
        # remap() needs a backward map: for each destination pixel in the
        # current frame, find its corresponding source pixel in the previous.
        backward = cv2.calcOpticalFlowFarneback(current, previous, None, 0.5, 3, 21, 3, 5, 1.2, 0)
        forward = cv2.calcOpticalFlowFarneback(previous, current, None, 0.5, 3, 21, 3, 5, 1.2, 0)
        magnitude = np.linalg.norm(backward, axis=2)
        if float(np.mean(magnitude)) > args.max_flow:
            print(f"STOP {path.name}: camera/content motion too large")
            break
        yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
        map_x = xx + backward[..., 0]
        map_y = yy + backward[..., 1]
        valid = (map_x >= 0) & (map_x < w - 1) & (map_y >= 0) & (map_y < h - 1)
        valid_fraction = float(valid.mean())
        if valid_fraction < args.min_valid:
            print(f"STOP {path.name}: insufficient valid flow area ({valid_fraction:.2f})")
            break
        sampled_forward_x = cv2.remap(forward[..., 0], map_x, map_y, cv2.INTER_LINEAR,
                                      borderMode=cv2.BORDER_CONSTANT, borderValue=0)
        sampled_forward_y = cv2.remap(forward[..., 1], map_x, map_y, cv2.INTER_LINEAR,
                                      borderMode=cv2.BORDER_CONSTANT, borderValue=0)
        consistency = np.sqrt(
            (backward[..., 0] + sampled_forward_x) ** 2 +
            (backward[..., 1] + sampled_forward_y) ** 2
        )
        reliable = valid & (consistency < 1.5)
        if float(reliable.mean()) < args.min_valid:
            print(f"STOP {path.name}: forward/backward flow consistency is too low")
            break

        next_objects = []
        lines = []
        for cls, mask in objects:
            warped = cv2.remap(mask, map_x, map_y, cv2.INTER_NEAREST,
                               borderMode=cv2.BORDER_CONSTANT, borderValue=0)
            # Do not trust mask pixels where forward/backward flow disagrees.
            warped[~reliable] = 0
            old_area = int(np.count_nonzero(mask))
            new_area = int(np.count_nonzero(warped))
            if old_area == 0 or new_area < max(100, int(old_area * 0.55)) or new_area > int(old_area * 1.8):
                lines = []
                break
            row = mask_to_yolo(warped, cls, w, h)
            if row is None:
                lines = []
                break
            next_objects.append((cls, warped))
            lines.append(row)
        if not lines:
            print(f"STOP {path.name}: a plot mask became invalid")
            break

        (args.output / (path.stem + ".txt")).write_text("\n".join(lines) + "\n", encoding="utf-8")
        objects = next_objects
        previous = current
        made += 1
        print(f"PROPOSAL {path.name}: {len(lines)} plot(s); REVIEW REQUIRED")

    print(f"Seed copied. Generated {made} propagated proposal file(s).")
    print("Review every proposal and correct class changes before training.")


if __name__ == "__main__":
    main()
