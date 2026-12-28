"""Tests for dataset quality and provenance reporting."""
import json

from training.dataset_quality_report import build_quality_report


def add_image(root, split, session, stem, class_ids):
    image = root / "images" / split / f"{stem}.jpg"
    label = root / "labels" / split / f"{stem}.txt"
    image.parent.mkdir(parents=True, exist_ok=True)
    label.parent.mkdir(parents=True, exist_ok=True)
    image.write_bytes(b"placeholder")
    label.write_text("".join(f"{class_id} 0.1 0.1 0.8 0.1 0.8 0.8\n" for class_id in class_ids),
                     encoding="utf-8")
    record = {
        "session_id": session,
        "image_filename": image.name,
        "label_filename": label.name,
        "image_relative_path": f"images/{split}/{image.name}",
        "label_relative_path": f"labels/{split}/{label.name}",
        "annotation_status": "annotated",
    }
    with (root / "annotations.jsonl").open("a", encoding="utf-8") as stream:
        stream.write(json.dumps(record) + "\n")


def test_reports_class_counts_and_session_coverage(tmp_path):
    add_image(tmp_path, "train", "session-a", "a", ["0", "1"])
    add_image(tmp_path, "val", "session-b", "b", ["1"])
    add_image(tmp_path, "test", "session-c", "c", ["2"])
    report = build_quality_report(tmp_path)

    assert report["total_images"] == 3
    assert report["total_instances"] == 4
    assert report["total_instances_per_class"] == {
        "empty_plot": 1, "growing_wheat": 2, "ripe_wheat": 1
    }
    assert report["session_count"] == 3
    assert report["issues"] == []
    assert report["training_readiness"] == "not_assessed"


def test_warns_when_a_class_is_missing(tmp_path):
    add_image(tmp_path, "train", "session-a", "a", ["0", "1"])
    report = build_quality_report(tmp_path)
    assert any("ripe_wheat" in warning for warning in report["warnings"])


def test_detects_session_leakage_between_splits(tmp_path):
    add_image(tmp_path, "train", "same-session", "a", ["0"])
    add_image(tmp_path, "val", "same-session", "b", ["1"])
    report = build_quality_report(tmp_path)
    assert any("same-session" in issue and "multiple splits" in issue
               for issue in report["issues"])


def test_warns_about_strong_class_imbalance(tmp_path):
    add_image(tmp_path, "train", "session-a", "a", ["0"] * 6 + ["1"])
    report = build_quality_report(tmp_path)
    assert any("class imbalance" in warning for warning in report["warnings"])



def test_rejects_unsafe_manifest_image_paths(tmp_path):
    root = tmp_path
    (root / "annotations.jsonl").write_text(json.dumps({
        "session_id": "session-a",
        "image_relative_path": "images/train/../../outside.jpg",
    }) + "\n", encoding="utf-8")
    report = build_quality_report(root)
    assert any("unsafe or unexpected image path" in issue for issue in report["issues"])


def test_detects_duplicate_manifest_image_paths(tmp_path):
    add_image(tmp_path, "train", "session-a", "a", ["0"])
    record = {
        "session_id": "session-b",
        "image_relative_path": "images/train/a.jpg",
    }
    with (tmp_path / "annotations.jsonl").open("a", encoding="utf-8") as stream:
        stream.write(json.dumps(record) + "\n")
    report = build_quality_report(tmp_path)
    assert any("duplicate image path" in issue for issue in report["issues"])


def test_detects_dataset_images_missing_from_manifest(tmp_path):
    add_image(tmp_path, "train", "session-a", "a", ["0"])
    image = tmp_path / "images" / "train" / "untracked.jpg"
    image.write_bytes(b"placeholder")
    label = tmp_path / "labels" / "train" / "untracked.txt"
    label.write_text("1 0.1 0.1 0.8 0.1 0.8 0.8\n", encoding="utf-8")
    report = build_quality_report(tmp_path)
    assert any("source-session entry is missing" in issue for issue in report["issues"])


def test_detects_manifest_references_to_missing_images(tmp_path):
    (tmp_path / "annotations.jsonl").write_text(json.dumps({
        "session_id": "session-a",
        "image_relative_path": "images/train/missing.jpg",
    }) + "\n", encoding="utf-8")
    report = build_quality_report(tmp_path)
    assert any("referenced image does not exist" in issue for issue in report["issues"])
