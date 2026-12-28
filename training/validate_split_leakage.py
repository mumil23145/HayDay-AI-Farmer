"""Detect annotation-session leakage across prebuilt train/val/test folders."""
from __future__ import annotations

import json
from pathlib import Path

SPLITS = ("train", "val", "test")
IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".bmp"}


def validate_split_leakage(dataset_root: Path, manifest_path: Path | None = None) -> list[str]:
    """Return errors when one annotated source session appears in multiple splits.

    Manifest filenames are matched by basename because dataset preparation may
    move files from the app's unassigned folders into YOLO split directories.
    """
    root = Path(dataset_root)
    manifest = Path(manifest_path) if manifest_path else root / "annotations.jsonl"
    if not manifest.is_file():
        return [f"provenance manifest not found: {manifest}"]

    filename_sessions: dict[str, set[str]] = {}
    issues: list[str] = []
    for line_number, line in enumerate(manifest.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            record = json.loads(line)
        except json.JSONDecodeError as exc:
            issues.append(f"annotations.jsonl:{line_number}: invalid JSON ({exc})")
            continue
        if not isinstance(record, dict):
            issues.append(f"annotations.jsonl:{line_number}: each manifest record must be a JSON object")
            continue
        raw_session = record.get("session_id")
        raw_image = record.get("image_filename")
        raw_label = record.get("label_filename")
        if not all(isinstance(value, str) for value in (raw_session, raw_image, raw_label)):
            issues.append(
                f"annotations.jsonl:{line_number}: session_id, image_filename, and label_filename must be strings"
            )
            continue
        session_id = raw_session.strip()
        image_name = Path(raw_image).name
        label_name = Path(raw_label).name
        if not session_id or not image_name or not label_name:
            issues.append(
                f"annotations.jsonl:{line_number}: session_id, image_filename, and label_filename are required"
            )
            continue
        for filename in (image_name, label_name):
            previous_sessions = filename_sessions.setdefault(filename, set())
            if previous_sessions and session_id not in previous_sessions:
                issues.append(
                    f"annotations.jsonl:{line_number}: filename {filename} maps to multiple sessions"
                )
            previous_sessions.add(session_id)

    # Never let the last manifest record win when a basename is ambiguous.
    # Doing so could silently attribute a split file to the wrong source session.
    filename_to_session = {
        filename: next(iter(sessions))
        for filename, sessions in filename_sessions.items()
        if len(sessions) == 1
    }

    session_splits: dict[str, set[str]] = {}
    for split in SPLITS:
        image_dir = root / "images" / split
        label_dir = root / "labels" / split
        if image_dir.is_dir():
            for path in image_dir.iterdir():
                if not path.is_file() or path.suffix.lower() not in IMAGE_SUFFIXES:
                    continue
                session_id = filename_to_session.get(path.name)
                if session_id is None:
                    issues.append(f"{split}/images/{path.name}: image is missing from provenance manifest")
                else:
                    session_splits.setdefault(session_id, set()).add(split)
        if label_dir.is_dir():
            for path in label_dir.iterdir():
                if not path.is_file() or path.suffix.lower() != ".txt":
                    continue
                session_id = filename_to_session.get(path.name)
                if session_id is None:
                    issues.append(f"{split}/labels/{path.name}: label is missing from provenance manifest")
                else:
                    session_splits.setdefault(session_id, set()).add(split)

    for session_id, splits in sorted(session_splits.items()):
        if len(splits) > 1:
            issues.append(
                f"session {session_id} is spread across splits: {', '.join(split for split in SPLITS if split in splits)}"
            )
    return issues
