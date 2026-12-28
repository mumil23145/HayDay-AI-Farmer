"""Analyze visual coverage and near-duplicate gameplay frames in a prepared dataset."""
from __future__ import annotations

import argparse
import json
from collections import Counter, defaultdict
from pathlib import Path

import cv2
import numpy as np

SPLITS = ("train", "val", "test")
IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".bmp"}


def difference_hash(image: np.ndarray) -> int:
    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    resized = cv2.resize(gray, (9, 8), interpolation=cv2.INTER_AREA)
    bits = resized[:, 1:] > resized[:, :-1]
    value = 0
    for bit in bits.flatten():
        value = (value << 1) | int(bit)
    return value


def hamming_distance(first: int, second: int) -> int:
    return (first ^ second).bit_count()


def analyze_coverage(root: Path, duplicate_threshold: int = 4) -> dict:
    root = Path(root)
    if not 0 <= duplicate_threshold <= 64:
        raise ValueError("duplicate_threshold must be between 0 and 64")
    manifest_path = root / "annotations.jsonl"
    if not manifest_path.is_file():
        raise ValueError(f"annotations.jsonl not found: {manifest_path}")

    sessions_by_path: dict[str, str] = {}
    issues: list[str] = []
    for line_no, line in enumerate(manifest_path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            record = json.loads(line)
        except json.JSONDecodeError as exc:
            issues.append(f"manifest line {line_no}: invalid JSON ({exc})")
            continue
        if not isinstance(record, dict):
            issues.append(f"manifest line {line_no}: record must be an object")
            continue
        session = record.get("session_id")
        rel = record.get("image_relative_path")
        if not isinstance(session, str) or not session.strip() or not isinstance(rel, str):
            issues.append(f"manifest line {line_no}: missing session_id or image_relative_path")
            continue
        path = Path(rel)
        if path.is_absolute() or ".." in path.parts or len(path.parts) < 3 or path.parts[0] != "images" or path.parts[1] not in SPLITS:
            issues.append(f"manifest line {line_no}: unsafe or unexpected image path {rel!r}")
            continue
        if rel in sessions_by_path:
            issues.append(f"manifest line {line_no}: duplicate image path {rel!r}")
            continue
        sessions_by_path[rel] = session.strip()

    split_counts = Counter()
    dimensions = Counter()
    aspect_bands = Counter()
    brightness_bands = Counter()
    session_counts: dict[str, Counter] = defaultdict(Counter)
    image_records = []
    for split in SPLITS:
        folder = root / "images" / split
        if not folder.is_dir():
            continue
        for path in sorted(folder.iterdir()):
            if not path.is_file() or path.suffix.lower() not in IMAGE_SUFFIXES:
                continue
            image = cv2.imread(str(path), cv2.IMREAD_COLOR)
            if image is None:
                issues.append(f"{split}/{path.name}: image cannot be decoded")
                continue
            height, width = image.shape[:2]
            aspect = width / height
            brightness = float(cv2.cvtColor(image, cv2.COLOR_BGR2GRAY).mean())
            aspect_band = "portrait" if aspect < 0.9 else "near_square" if aspect <= 1.1 else "landscape"
            brightness_band = "dark" if brightness < 75 else "mid" if brightness < 180 else "bright"
            rel = (Path("images") / split / path.name).as_posix()
            session = sessions_by_path.get(rel, "unknown_session")
            if rel not in sessions_by_path:
                issues.append(f"{rel}: no source-session entry in annotations.jsonl")
            split_counts[split] += 1
            dimensions[f"{width}x{height}"] += 1
            aspect_bands[aspect_band] += 1
            brightness_bands[brightness_band] += 1
            session_counts[session][split] += 1
            image_records.append({
                "path": rel,
                "session_id": session,
                "split": split,
                "hash": difference_hash(image),
            })

    duplicates = []
    for index, first in enumerate(image_records):
        for second in image_records[index + 1:]:
            distance = hamming_distance(first["hash"], second["hash"])
            if distance <= duplicate_threshold:
                duplicates.append({
                    "first": first["path"],
                    "second": second["path"],
                    "hamming_distance": distance,
                    "cross_split": first["split"] != second["split"],
                    "same_session": first["session_id"] == second["session_id"],
                })
    cross_split_duplicates = [item for item in duplicates if item["cross_split"]]
    warnings = []
    if len(aspect_bands) < 2 and sum(split_counts.values()) > 0:
        warnings.append("only one aspect-ratio category observed; check camera/layout variety manually")
    if len(brightness_bands) < 2 and sum(split_counts.values()) > 0:
        warnings.append("only one broad brightness category observed; check lighting/UI variety manually")
    if duplicates:
        warnings.append(f"{len(duplicates)} possible near-duplicate image pair(s) found; visually verify before removing anything")
    if cross_split_duplicates:
        warnings.append(f"{len(cross_split_duplicates)} possible near-duplicate pair(s) cross dataset splits; investigate leakage")
    if "unknown_session" in session_counts:
        warnings.append("some images have no source-session provenance")
    return {
        "images_per_split": {split: split_counts[split] for split in SPLITS},
        "total_images": len(image_records),
        "image_dimensions": dict(sorted(dimensions.items())),
        "aspect_ratio_categories": dict(sorted(aspect_bands.items())),
        "brightness_categories": dict(sorted(brightness_bands.items())),
        "sessions": {session: dict(sorted(counts.items())) for session, counts in sorted(session_counts.items())},
        "session_count": len(session_counts),
        "duplicate_threshold": duplicate_threshold,
        "possible_near_duplicate_pairs": duplicates,
        "cross_split_possible_duplicates": cross_split_duplicates,
        "issues": issues,
        "warnings": warnings,
        "camera_zoom_assessment": "not_inferred",
        "note": "Image dimensions, aspect ratio, brightness, and perceptual hashes are coarse indicators only. They cannot reliably infer in-game zoom, camera position, field visibility, or annotation correctness. Review images manually.",
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path)
    parser.add_argument("--hash-distance", type=int, default=4,
                        help="Maximum 64-bit difference-hash distance treated as a possible near duplicate")
    parser.add_argument("--json", dest="json_path", type=Path)
    args = parser.parse_args()
    report = analyze_coverage(args.dataset, args.hash_distance)
    print(f"Images analyzed: {report['total_images']}")
    print(f"Source sessions: {report['session_count']}")
    print(f"Aspect categories: {report['aspect_ratio_categories']}")
    print(f"Brightness categories: {report['brightness_categories']}")
    print(f"Possible near-duplicate pairs: {len(report['possible_near_duplicate_pairs'])}")
    if report["issues"]:
        print("\nISSUES:")
        for issue in report["issues"]:
            print(f"- {issue}")
    if report["warnings"]:
        print("\nWARNINGS:")
        for warning in report["warnings"]:
            print(f"- {warning}")
    print("\nCamera zoom assessment: NOT INFERRED; manual visual review required.")
    if args.json_path:
        args.json_path.parent.mkdir(parents=True, exist_ok=True)
        args.json_path.write_text(json.dumps(report, indent=2), encoding="utf-8")
        print(f"JSON report saved to {args.json_path}")
    if report["issues"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
