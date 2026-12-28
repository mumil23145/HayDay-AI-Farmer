"""Create deterministic YOLO train/val/test splits without separating source sessions."""
from __future__ import annotations

import argparse
import json
import random
import shutil
from collections import defaultdict
from pathlib import Path, PurePosixPath

SPLITS = ("train", "val", "test")
IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".bmp"}


def _safe_relative(value: object, where: str) -> Path:
    if not isinstance(value, str) or not value.strip():
        raise ValueError(f"{where}: path must be a non-empty string")
    posix = PurePosixPath(value)
    path = Path(value)
    if posix.is_absolute() or path.is_absolute() or ".." in posix.parts or "\\" in value:
        raise ValueError(f"{where}: unsafe relative path {value!r}")
    return path


def _load_records(source: Path) -> list[dict]:
    manifest = source / "annotations.jsonl"
    if not manifest.is_file():
        raise ValueError(f"provenance manifest not found: {manifest}")
    records: list[dict] = []
    seen_images: set[str] = set()
    seen_labels: set[str] = set()
    filename_sessions: dict[str, set[str]] = defaultdict(set)

    for line_no, line in enumerate(manifest.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        where = f"annotations.jsonl:{line_no}"
        try:
            record = json.loads(line)
        except json.JSONDecodeError as exc:
            raise ValueError(f"{where}: invalid JSON: {exc}") from exc
        if not isinstance(record, dict):
            raise ValueError(f"{where}: record must be a JSON object")
        session = record.get("session_id")
        if not isinstance(session, str) or not session.strip():
            raise ValueError(f"{where}: session_id must be a non-empty string")
        if record.get("annotation_status") != "annotated":
            raise ValueError(f"{where}: record is not marked annotated")
        image_rel = _safe_relative(record.get("image_relative_path"), where)
        label_rel = _safe_relative(record.get("label_relative_path"), where)
        image_name, label_name = record.get("image_filename"), record.get("label_filename")
        if image_rel.name != image_name or label_rel.name != label_name:
            raise ValueError(f"{where}: filename does not match relative path")
        if image_rel.suffix.lower() not in IMAGE_SUFFIXES:
            raise ValueError(f"{where}: unsupported image extension")
        if image_rel.stem != label_rel.stem:
            raise ValueError(f"{where}: image and label stems do not match")
        image_path, label_path = source / image_rel, source / label_rel
        if not image_path.is_file() or not label_path.is_file():
            raise ValueError(f"{where}: image or label file is missing")
        image_key, label_key = image_rel.as_posix(), label_rel.as_posix()
        if image_key in seen_images or label_key in seen_labels:
            raise ValueError(f"{where}: duplicate image or label path in manifest")
        seen_images.add(image_key)
        seen_labels.add(label_key)
        filename_sessions[image_rel.name].add(session.strip())
        filename_sessions[label_rel.name].add(session.strip())
        records.append({**record, "_session": session.strip(),
                        "_image_rel": image_rel, "_label_rel": label_rel})

    if not records:
        raise ValueError("manifest contains no annotated records")
    ambiguous = sorted(name for name, sessions in filename_sessions.items() if len(sessions) > 1)
    if ambiguous:
        raise ValueError("ambiguous basenames map to multiple sessions: " + ", ".join(ambiguous[:20]))
    return records


def _assign_sessions(records: list[dict], ratios: tuple[float, float, float],
                     seed: int) -> dict[str, str]:
    sessions: dict[str, int] = defaultdict(int)
    for record in records:
        sessions[record["_session"]] += 1
    if len(sessions) < 3:
        raise ValueError("at least 3 distinct source sessions are required to populate train, val, and test")
    names = list(sessions)
    random.Random(seed).shuffle(names)
    names.sort(key=lambda name: sessions[name], reverse=True)
    total = sum(sessions.values())
    targets = [total * ratio for ratio in ratios]
    counts = [0, 0, 0]
    assignment: dict[str, str] = {}
    # Seed each split with one whole session, then greedily minimize target deviation.
    for index, name in enumerate(names):
        empty = [i for i, count in enumerate(counts) if count == 0]
        if index < 3:
            # Guarantee at least one complete source session in every split.
            chosen = index
        else:
            chosen = min(range(3), key=lambda i: ((counts[i] + sessions[name] - targets[i]) ** 2
                                                  - (counts[i] - targets[i]) ** 2, i))
        assignment[name] = SPLITS[chosen]
        counts[chosen] += sessions[name]
    return assignment


def create_session_split(source_root: Path, output_root: Path,
                         ratios: tuple[float, float, float] = (0.8, 0.1, 0.1),
                         seed: int = 42) -> dict[str, int]:
    source, output = Path(source_root), Path(output_root)
    if len(ratios) != 3 or any(r <= 0 for r in ratios) or abs(sum(ratios) - 1.0) > 1e-6:
        raise ValueError("ratios must be three positive values that sum to 1")
    if output.exists() and any(output.iterdir()):
        raise ValueError(f"output directory must not exist or must be empty: {output}")
    records = _load_records(source)
    assignment = _assign_sessions(records, ratios, seed)
    output.mkdir(parents=True, exist_ok=True)
    counts = {split: 0 for split in SPLITS}
    output_records: list[dict] = []

    try:
        for record in records:
            split = assignment[record["_session"]]
            image_name = record["_image_rel"].name
            label_name = record["_label_rel"].name
            image_rel = Path("images") / split / image_name
            label_rel = Path("labels") / split / label_name
            for rel in (image_rel, label_rel):
                destination = output / rel
                destination.parent.mkdir(parents=True, exist_ok=True)
                if destination.exists():
                    raise ValueError(f"output filename collision: {rel}")
            shutil.copy2(source / record["_image_rel"], output / image_rel)
            shutil.copy2(source / record["_label_rel"], output / label_rel)
            clean = {key: value for key, value in record.items() if not key.startswith("_")}
            clean["image_relative_path"] = image_rel.as_posix()
            clean["label_relative_path"] = label_rel.as_posix()
            output_records.append(clean)
            counts[split] += 1

        manifest_text = "".join(json.dumps(item, ensure_ascii=False) + "\n" for item in output_records)
        (output / "annotations.jsonl").write_text(manifest_text, encoding="utf-8")
        return counts
    except Exception:
        shutil.rmtree(output, ignore_errors=True)
        raise


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="Raw app export directory")
    parser.add_argument("output", type=Path, help="New/empty YOLO dataset directory")
    parser.add_argument("--ratios", nargs=3, type=float, default=(0.8, 0.1, 0.1),
                        metavar=("TRAIN", "VAL", "TEST"))
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()
    counts = create_session_split(args.source, args.output, tuple(args.ratios), args.seed)
    print("Created session-safe dataset:")
    for split in SPLITS:
        print(f"  {split}: {counts[split]} images")
    print("Run validate_dataset.py and validate_split_leakage.py before training.")


if __name__ == "__main__":
    main()
