"""Report YOLO class balance and source-session coverage without claiming model readiness."""
from __future__ import annotations

import argparse
import json
from collections import Counter, defaultdict
from pathlib import Path

CLASSES = {"0": "empty_plot", "1": "growing_wheat", "2": "ripe_wheat"}
SPLITS = ("train", "val", "test")


def build_quality_report(root: Path) -> dict:
    root = Path(root)
    class_counts = {split: Counter() for split in SPLITS}
    image_counts = {split: 0 for split in SPLITS}
    session_images: dict[str, Counter] = defaultdict(Counter)
    manifest_paths: dict[str, int] = {}
    issues: list[str] = []
    warnings: list[str] = []

    manifest = root / "annotations.jsonl"
    if not manifest.is_file():
        raise ValueError(f"annotations.jsonl not found: {manifest}")
    for line_no, line in enumerate(manifest.read_text(encoding="utf-8").splitlines(), 1):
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
        image_rel = record.get("image_relative_path")
        if not isinstance(session, str) or not session.strip() or not isinstance(image_rel, str):
            issues.append(f"manifest line {line_no}: missing session_id or image_relative_path")
            continue
        relative_path = Path(image_rel)
        parts = relative_path.parts
        if (relative_path.is_absolute() or ".." in parts or len(parts) != 3
                or parts[0] != "images" or parts[1] not in SPLITS
                or relative_path.suffix.lower() not in {".jpg", ".jpeg", ".png", ".bmp"}):
            issues.append(f"manifest line {line_no}: unsafe or unexpected image path {image_rel!r}")
            continue
        normalized_path = relative_path.as_posix()
        if normalized_path in manifest_paths:
            issues.append(f"manifest line {line_no}: duplicate image path {normalized_path!r} (first listed on line {manifest_paths[normalized_path]})")
            continue
        manifest_paths[normalized_path] = line_no
        session_images[session.strip()][parts[1]] += 1

    for relative_path, line_no in manifest_paths.items():
        if not (root / relative_path).is_file():
            issues.append(f"manifest line {line_no}: referenced image does not exist: {relative_path}")

    for split in SPLITS:
        image_dir, label_dir = root / "images" / split, root / "labels" / split
        if not image_dir.is_dir() or not label_dir.is_dir():
            warnings.append(f"{split}: image or label directory is missing")
            continue
        for image_path in sorted(p for p in image_dir.iterdir() if p.is_file()):
            if image_path.suffix.lower() not in {".jpg", ".jpeg", ".png", ".bmp"}:
                continue
            relative_image = (Path("images") / split / image_path.name).as_posix()
            if relative_image not in manifest_paths:
                issues.append(f"{relative_image}: source-session entry is missing from annotations.jsonl")
            label_path = label_dir / f"{image_path.stem}.txt"
            if not label_path.is_file():
                issues.append(f"{split}/{image_path.name}: matching label file is missing")
                continue
            image_counts[split] += 1
            for line_no, line in enumerate(label_path.read_text(encoding="utf-8").splitlines(), 1):
                if not line.strip():
                    continue
                class_id = line.split()[0]
                if class_id not in CLASSES:
                    issues.append(f"{split}/{label_path.name}:{line_no}: unknown class id {class_id}")
                    continue
                class_counts[split][CLASSES[class_id]] += 1

    for session, splits in sorted(session_images.items()):
        if len(splits) > 1:
            issues.append(f"session {session!r} appears in multiple splits: {', '.join(sorted(splits))}")

    total_instances = sum(sum(counts.values()) for counts in class_counts.values())
    totals = {name: sum(class_counts[split][name] for split in SPLITS)
              for name in CLASSES.values()}
    missing = [name for name, count in totals.items() if count == 0]
    if missing:
        warnings.append("classes with zero instances: " + ", ".join(missing))
    present = [count for count in totals.values() if count > 0]
    if len(present) >= 2 and min(present) > 0 and max(present) / min(present) >= 5:
        warnings.append("strong class imbalance: largest class has at least 5x the instances of the smallest")
    if total_instances == 0:
        warnings.append("no polygon instances found")

    return {
        "images_per_split": image_counts,
        "instances_per_class_per_split": {
            split: {name: class_counts[split][name] for name in CLASSES.values()}
            for split in SPLITS
        },
        "total_instances_per_class": totals,
        "total_images": sum(image_counts.values()),
        "total_instances": total_instances,
        "sessions": {
            session: {split: count for split, count in sorted(splits.items())}
            for session, splits in sorted(session_images.items())
        },
        "session_count": len(session_images),
        "issues": issues,
        "warnings": warnings,
        "training_readiness": "not_assessed",
        "note": "This report measures counts and provenance only. It does not assess polygon quality, visual diversity, or model accuracy.",
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path)
    parser.add_argument("--json", dest="json_path", type=Path,
                        help="Also write the report as JSON to this path")
    args = parser.parse_args()
    report = build_quality_report(args.dataset)
    print(f"Images: {report['total_images']} | polygon instances: {report['total_instances']}")
    print(f"Source sessions: {report['session_count']}")
    print("\nInstances per class:")
    for name, count in report["total_instances_per_class"].items():
        print(f"  {name}: {count}")
    print("\nImages per split:")
    for split, count in report["images_per_split"].items():
        print(f"  {split}: {count}")
    if report["issues"]:
        print(f"\nISSUES ({len(report['issues'])}):")
        for issue in report["issues"]:
            print(f"- {issue}")
    if report["warnings"]:
        print(f"\nWARNINGS ({len(report['warnings'])}):")
        for warning in report["warnings"]:
            print(f"- {warning}")
    if args.json_path:
        args.json_path.parent.mkdir(parents=True, exist_ok=True)
        args.json_path.write_text(json.dumps(report, indent=2), encoding="utf-8")
        print(f"\nJSON report saved to {args.json_path}")
    print("\nTraining readiness: NOT ASSESSED (manual visual review and held-out evaluation are still required).")
    if report["issues"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
