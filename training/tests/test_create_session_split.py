"""Tests for deterministic session-safe dataset splitting."""
import json

import pytest

from training.create_session_split import create_session_split
from training.validate_split_leakage import validate_split_leakage


def add_record(root, session, stem):
    image = root / "images" / "unassigned" / f"{stem}.jpg"
    label = root / "labels" / "unassigned" / f"{stem}.txt"
    image.parent.mkdir(parents=True, exist_ok=True)
    label.parent.mkdir(parents=True, exist_ok=True)
    image.write_bytes(b"image")
    label.write_text("1 0.1 0.1 0.8 0.1 0.8 0.8\n", encoding="utf-8")
    record = {
        "session_id": session,
        "image_filename": image.name,
        "label_filename": label.name,
        "image_relative_path": f"images/unassigned/{image.name}",
        "label_relative_path": f"labels/unassigned/{label.name}",
        "annotation_status": "annotated",
        "polygon_count": 1,
    }
    with (root / "annotations.jsonl").open("a", encoding="utf-8") as stream:
        stream.write(json.dumps(record) + "\n")


def test_creates_session_safe_split_and_rewrites_manifest(tmp_path):
    source, output = tmp_path / "raw", tmp_path / "prepared"
    source.mkdir()
    for session in ("s1", "s2", "s3", "s4", "s5"):
        add_record(source, session, f"{session}_frame")
    counts = create_session_split(source, output, seed=17)

    assert sum(counts.values()) == 5
    assert all(counts[split] >= 1 for split in ("train", "val", "test"))
    assert validate_split_leakage(output) == []
    records = [json.loads(line) for line in (output / "annotations.jsonl").read_text().splitlines()]
    assert all(record["image_relative_path"].startswith(("images/train/", "images/val/", "images/test/"))
               for record in records)
    assert all((output / record["image_relative_path"]).is_file() for record in records)
    assert all((output / record["label_relative_path"]).is_file() for record in records)


def test_is_deterministic_for_same_seed(tmp_path):
    source = tmp_path / "raw"
    source.mkdir()
    for session in ("s1", "s2", "s3", "s4"):
        add_record(source, session, f"{session}_frame")
    first, second = tmp_path / "one", tmp_path / "two"
    create_session_split(source, first, seed=99)
    create_session_split(source, second, seed=99)
    first_map = {json.loads(line)["session_id"]: json.loads(line)["image_relative_path"].split("/")[1]
                 for line in (first / "annotations.jsonl").read_text().splitlines()}
    second_map = {json.loads(line)["session_id"]: json.loads(line)["image_relative_path"].split("/")[1]
                  for line in (second / "annotations.jsonl").read_text().splitlines()}
    assert first_map == second_map


def test_rejects_ambiguous_basename_across_sessions(tmp_path):
    source = tmp_path / "raw"
    source.mkdir()
    add_record(source, "s1", "frame_000")
    add_record(source, "s2", "frame_001")
    manifest = source / "annotations.jsonl"
    records = [json.loads(line) for line in manifest.read_text().splitlines()]
    # Keep distinct paths and matching stems, but reuse the same basenames
    # from a different directory and source session.
    image_rel = "images/other/frame_000.jpg"
    label_rel = "labels/other/frame_000.txt"
    (source / image_rel).parent.mkdir(parents=True, exist_ok=True)
    (source / label_rel).parent.mkdir(parents=True, exist_ok=True)
    (source / image_rel).write_bytes(b"second image")
    (source / label_rel).write_text("1 0.1 0.1 0.8 0.1 0.8 0.8\n", encoding="utf-8")
    records[1]["image_filename"] = "frame_000.jpg"
    records[1]["label_filename"] = "frame_000.txt"
    records[1]["image_relative_path"] = image_rel
    records[1]["label_relative_path"] = label_rel
    manifest.write_text("".join(json.dumps(item) + "\n" for item in records))
    with pytest.raises(ValueError, match="ambiguous basenames"):
        create_session_split(source, tmp_path / "out")


def test_requires_three_distinct_sessions(tmp_path):
    source = tmp_path / "raw"
    source.mkdir()
    add_record(source, "s1", "a")
    add_record(source, "s2", "b")
    with pytest.raises(ValueError, match="at least 3 distinct"):
        create_session_split(source, tmp_path / "out")


def test_refuses_nonempty_output_directory(tmp_path):
    source, output = tmp_path / "raw", tmp_path / "out"
    source.mkdir()
    output.mkdir()
    (output / "keep.txt").write_text("untouched")
    for session in ("s1", "s2", "s3"):
        add_record(source, session, f"{session}_frame")
    with pytest.raises(ValueError, match="must not exist or must be empty"):
        create_session_split(source, output)
    assert (output / "keep.txt").read_text() == "untouched"
