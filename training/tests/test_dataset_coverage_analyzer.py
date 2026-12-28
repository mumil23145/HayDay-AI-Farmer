"""Tests for visual dataset coverage analysis."""
import json

import cv2
import numpy as np

from training.dataset_coverage_analyzer import analyze_coverage


def add_image(root, split, session, filename, image):
    image_dir = root / "images" / split
    label_dir = root / "labels" / split
    image_dir.mkdir(parents=True, exist_ok=True)
    label_dir.mkdir(parents=True, exist_ok=True)
    assert cv2.imwrite(str(image_dir / filename), image)
    stem = filename.rsplit(".", 1)[0]
    (label_dir / f"{stem}.txt").write_text(
        "1 0.1 0.1 0.8 0.1 0.8 0.8\n", encoding="utf-8"
    )
    record = {
        "session_id": session,
        "image_filename": filename,
        "label_filename": f"{stem}.txt",
        "image_relative_path": f"images/{split}/{filename}",
        "label_relative_path": f"labels/{split}/{stem}.txt",
        "annotation_status": "annotated",
    }
    with (root / "annotations.jsonl").open("a", encoding="utf-8") as stream:
        stream.write(json.dumps(record) + "\n")


def test_reports_dimensions_sessions_and_visual_categories(tmp_path):
    add_image(tmp_path, "train", "session-a", "a.jpg",
              np.full((80, 120, 3), 40, dtype=np.uint8))
    add_image(tmp_path, "val", "session-b", "b.jpg",
              np.full((120, 80, 3), 210, dtype=np.uint8))
    report = analyze_coverage(tmp_path)

    assert report["total_images"] == 2
    assert report["session_count"] == 2
    assert report["image_dimensions"] == {"120x80": 1, "80x120": 1}
    assert len(report["aspect_ratio_categories"]) == 2
    assert len(report["brightness_categories"]) == 2
    assert report["camera_zoom_assessment"] == "not_inferred"


def test_flags_possible_cross_split_near_duplicates(tmp_path):
    image = np.full((100, 140, 3), 100, dtype=np.uint8)
    add_image(tmp_path, "train", "session-a", "a.jpg", image)
    add_image(tmp_path, "test", "session-b", "b.jpg", image.copy())
    report = analyze_coverage(tmp_path)

    assert len(report["possible_near_duplicate_pairs"]) == 1
    assert len(report["cross_split_possible_duplicates"]) == 1


def test_reports_missing_provenance(tmp_path):
    image_dir = tmp_path / "images" / "train"
    label_dir = tmp_path / "labels" / "train"
    image_dir.mkdir(parents=True)
    label_dir.mkdir(parents=True)
    assert cv2.imwrite(str(image_dir / "orphan.jpg"), np.zeros((20, 20, 3), dtype=np.uint8))
    (label_dir / "orphan.txt").write_text("0 0.1 0.1 0.8 0.1 0.8 0.8\n", encoding="utf-8")
    (tmp_path / "annotations.jsonl").write_text("", encoding="utf-8")

    report = analyze_coverage(tmp_path)
    assert any("no source-session" in issue for issue in report["issues"])


def test_rejects_invalid_hash_threshold(tmp_path):
    (tmp_path / "annotations.jsonl").write_text("", encoding="utf-8")
    import pytest
    with pytest.raises(ValueError, match="between 0 and 64"):
        analyze_coverage(tmp_path, 65)
