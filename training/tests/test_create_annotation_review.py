"""Tests for visual annotation review export."""
import cv2
import numpy as np
import pytest

from training.create_annotation_review import create_review_overlays, parse_polygons


def test_review_export_writes_overlay_and_html_index(tmp_path):
    dataset = tmp_path / "dataset"
    images = dataset / "images" / "train"
    labels = dataset / "labels" / "train"
    images.mkdir(parents=True)
    labels.mkdir(parents=True)
    image = np.full((100, 120, 3), 180, dtype=np.uint8)
    assert cv2.imwrite(str(images / "field.jpg"), image)
    (labels / "field.txt").write_text(
        "1 0.1 0.1 0.8 0.1 0.8 0.8 0.1 0.8\n", encoding="utf-8"
    )

    output = tmp_path / "review"
    assert create_review_overlays(dataset, output) == 1
    assert (output / "train" / "field_review.jpg").is_file()
    index = (output / "index.html").read_text(encoding="utf-8")
    assert "field.jpg" in index
    assert "Human review required" in index


def test_parse_polygons_rejects_out_of_range_coordinates(tmp_path):
    label = tmp_path / "bad.txt"
    label.write_text("0 -0.1 0.1 0.8 0.1 0.8 0.8\n", encoding="utf-8")
    with pytest.raises(ValueError, match="0..1"):
        parse_polygons(label, 100, 100)


def test_review_export_rejects_missing_label_pair(tmp_path):
    dataset = tmp_path / "dataset"
    images = dataset / "images" / "train"
    images.mkdir(parents=True)
    assert cv2.imwrite(str(images / "orphan.jpg"), np.zeros((20, 20, 3), dtype=np.uint8))
    with pytest.raises(ValueError, match="matching label"):
        create_review_overlays(dataset, tmp_path / "review")
