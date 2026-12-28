"""Tests for session-level dataset split validation."""
import json

from training.validate_split_leakage import validate_split_leakage


def write_record(root, session, image, label):
    manifest = root / "annotations.jsonl"
    record = {
        "session_id": session,
        "image_filename": image,
        "label_filename": label,
    }
    with manifest.open("a", encoding="utf-8") as stream:
        stream.write(json.dumps(record) + "\n")


def put_pair(root, split, image, label):
    (root / "images" / split).mkdir(parents=True, exist_ok=True)
    (root / "labels" / split).mkdir(parents=True, exist_ok=True)
    (root / "images" / split / image).write_bytes(b"image")
    (root / "labels" / split / label).write_text("0 0 0 1 0 1 1\n", encoding="utf-8")


def test_accepts_session_kept_in_one_split(tmp_path):
    put_pair(tmp_path, "train", "frame_a.jpg", "frame_a.txt")
    put_pair(tmp_path, "val", "frame_b.jpg", "frame_b.txt")
    write_record(tmp_path, "demo_1", "frame_a.jpg", "frame_a.txt")
    write_record(tmp_path, "demo_2", "frame_b.jpg", "frame_b.txt")

    assert validate_split_leakage(tmp_path) == []


def test_rejects_one_session_across_two_splits(tmp_path):
    put_pair(tmp_path, "train", "frame_a.jpg", "frame_a.txt")
    put_pair(tmp_path, "test", "frame_b.jpg", "frame_b.txt")
    write_record(tmp_path, "same_demo", "frame_a.jpg", "frame_a.txt")
    write_record(tmp_path, "same_demo", "frame_b.jpg", "frame_b.txt")

    issues = validate_split_leakage(tmp_path)

    assert any("same_demo" in issue and "train, test" in issue for issue in issues)


def test_reports_malformed_manifest_line(tmp_path):
    (tmp_path / "annotations.jsonl").write_text("{not-json}\n", encoding="utf-8")

    issues = validate_split_leakage(tmp_path)

    assert any("invalid JSON" in issue for issue in issues)


def test_requires_manifest(tmp_path):
    issues = validate_split_leakage(tmp_path)

    assert any("manifest not found" in issue for issue in issues)

 
def test_rejects_split_files_missing_from_manifest(tmp_path):
    put_pair(tmp_path, "train", "untracked.jpg", "untracked.txt")
    (tmp_path / "annotations.jsonl").write_text("", encoding="utf-8")

    issues = validate_split_leakage(tmp_path)

    assert any("untracked.jpg" in issue and "missing from provenance" in issue for issue in issues)
    assert any("untracked.txt" in issue and "missing from provenance" in issue for issue in issues)


def test_accepts_extra_unassigned_manifest_records(tmp_path):
    put_pair(tmp_path, "train", "frame_a.jpg", "frame_a.txt")
    write_record(tmp_path, "demo_1", "frame_a.jpg", "frame_a.txt")
    write_record(tmp_path, "not_yet_split", "frame_b.jpg", "frame_b.txt")

    assert validate_split_leakage(tmp_path) == []


def test_rejects_non_object_manifest_record(tmp_path):
    (tmp_path / "annotations.jsonl").write_text('["not", "an", "object"]\n', encoding="utf-8")

    issues = validate_split_leakage(tmp_path)

    assert any("must be a JSON object" in issue for issue in issues)


def test_rejects_non_string_manifest_fields(tmp_path):
    (tmp_path / "annotations.jsonl").write_text(
        json.dumps({"session_id": 123, "image_filename": "frame.jpg", "label_filename": "frame.txt"}) + "\n",
        encoding="utf-8",
    )

    issues = validate_split_leakage(tmp_path)

    assert any("must be strings" in issue for issue in issues)

def test_ambiguous_filename_is_not_assigned_to_last_manifest_session(tmp_path):
    put_pair(tmp_path, "train", "frame_a.jpg", "frame_a.txt")
    write_record(tmp_path, "session_one", "frame_a.jpg", "frame_a.txt")
    write_record(tmp_path, "session_two", "frame_a.jpg", "frame_a.txt")

    issues = validate_split_leakage(tmp_path)

    assert any("frame_a.jpg maps to multiple sessions" in issue for issue in issues)
    assert any("frame_a.txt maps to multiple sessions" in issue for issue in issues)
    assert any("frame_a.jpg" in issue and "missing from provenance" in issue for issue in issues)
    assert any("frame_a.txt" in issue and "missing from provenance" in issue for issue in issues)
