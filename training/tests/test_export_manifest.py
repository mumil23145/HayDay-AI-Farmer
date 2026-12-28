"""Tests for exported dataset manifest consistency."""
import json

from training.validate_export_manifest import validate_export


def write_pair(root):
    image = root / "images" / "unassigned" / "frame_a.jpg"
    label = root / "labels" / "unassigned" / "frame_a.txt"
    image.parent.mkdir(parents=True)
    label.parent.mkdir(parents=True)
    image.write_bytes(b"image")
    label.write_text("1 0.1 0.1 0.8 0.1 0.8 0.8\n", encoding="utf-8")
    record = {
        "session_id": "demo_1",
        "image_filename": image.name,
        "label_filename": label.name,
        "image_relative_path": "images/unassigned/frame_a.jpg",
        "label_relative_path": "labels/unassigned/frame_a.txt",
        "annotation_status": "annotated",
    }
    (root / "annotations.jsonl").write_text(json.dumps(record) + "\n", encoding="utf-8")


def test_accepts_consistent_export(tmp_path):
    write_pair(tmp_path)
    assert validate_export(tmp_path) == []


def test_rejects_missing_label_file(tmp_path):
    write_pair(tmp_path)
    (tmp_path / "labels/unassigned/frame_a.txt").unlink()
    assert any("label file is missing" in issue for issue in validate_export(tmp_path))


def test_rejects_path_traversal(tmp_path):
    write_pair(tmp_path)
    record = json.loads((tmp_path / "annotations.jsonl").read_text())
    record["image_relative_path"] = "../outside.jpg"
    (tmp_path / "annotations.jsonl").write_text(json.dumps(record) + "\n")
    assert any("stay inside" in issue for issue in validate_export(tmp_path))


def test_rejects_unannotated_record(tmp_path):
    write_pair(tmp_path)
    record = json.loads((tmp_path / "annotations.jsonl").read_text())
    record["annotation_status"] = "needs_review"
    (tmp_path / "annotations.jsonl").write_text(json.dumps(record) + "\n")
    assert any("not marked annotated" in issue for issue in validate_export(tmp_path))
