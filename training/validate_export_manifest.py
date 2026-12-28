"""Validate image/label pairs and provenance records in an exported app dataset."""
from __future__ import annotations

import argparse
import json
from pathlib import Path

IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".bmp"}


def validate_export(root: Path) -> list[str]:
    root = Path(root)
    manifest = root / "annotations.jsonl"
    if not manifest.is_file():
        return [f"provenance manifest not found: {manifest}"]

    issues: list[str] = []
    seen_images: set[str] = set()
    seen_labels: set[str] = set()
    for line_number, line in enumerate(manifest.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        where = f"annotations.jsonl:{line_number}"
        try:
            record = json.loads(line)
        except json.JSONDecodeError as exc:
            issues.append(f"{where}: invalid JSON ({exc})")
            continue
        if not isinstance(record, dict):
            issues.append(f"{where}: record must be a JSON object")
            continue

        required = ("session_id", "image_filename", "label_filename",
                    "image_relative_path", "label_relative_path")
        if any(not isinstance(record.get(key), str) or not record[key].strip()
               for key in required):
            issues.append(f"{where}: session, filenames, and relative paths must be non-empty strings")
            continue

        image_rel = Path(record["image_relative_path"])
        label_rel = Path(record["label_relative_path"])
        if image_rel.is_absolute() or label_rel.is_absolute() or ".." in image_rel.parts or ".." in label_rel.parts:
            issues.append(f"{where}: relative paths must stay inside the dataset root")
            continue
        image_path, label_path = root / image_rel, root / label_rel
        if image_path.name != record["image_filename"] or label_path.name != record["label_filename"]:
            issues.append(f"{where}: filename does not match its relative path")
        if image_path.suffix.lower() not in IMAGE_SUFFIXES:
            issues.append(f"{where}: image path has an unsupported image extension")
        if image_rel.as_posix() in seen_images:
            issues.append(f"{where}: duplicate image path in manifest: {image_rel}")
        if label_rel.as_posix() in seen_labels:
            issues.append(f"{where}: duplicate label path in manifest: {label_rel}")
        seen_images.add(image_rel.as_posix())
        seen_labels.add(label_rel.as_posix())

        if not image_path.is_file():
            issues.append(f"{where}: image file is missing: {image_rel}")
        if not label_path.is_file():
            issues.append(f"{where}: label file is missing: {label_rel}")
        if image_path.stem != label_path.stem:
            issues.append(f"{where}: image and label stems do not match")
        if record.get("annotation_status") != "annotated":
            issues.append(f"{where}: record is not marked annotated")

    return issues


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path, help="Exported dataset root")
    args = parser.parse_args()
    issues = validate_export(args.dataset)
    if issues:
        print(f"FAILED: {len(issues)} issue(s)")
        for issue in issues[:100]:
            print(f"- {issue}")
        if len(issues) > 100:
            print(f"... and {len(issues) - 100} more")
        raise SystemExit(1)
    print("PASS: manifest image/label paths and files are consistent.")


if __name__ == "__main__":
    main()
