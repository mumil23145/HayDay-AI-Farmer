"""Regression tests for segmentation polygon geometry validation."""
import sys

import cv2
import numpy as np
import pytest

from training import validate_dataset


def make_dataset(root, label_line):
    for split in ("train", "val", "test"):
        (root / "images" / split).mkdir(parents=True)
        (root / "labels" / split).mkdir(parents=True)
    image = np.zeros((32, 32, 3), dtype=np.uint8)
    assert cv2.imwrite(str(root / "images" / "train" / "sample.jpg"), image)
    (root / "labels" / "train" / "sample.txt").write_text(label_line, encoding="utf-8")


def run_validator(monkeypatch, root):
    monkeypatch.setattr(sys, "argv", ["validate_dataset.py", str(root)])
    validate_dataset.main()


def test_valid_non_degenerate_polygon_passes(tmp_path, monkeypatch):
    make_dataset(tmp_path, "0 0.1 0.1 0.8 0.1 0.8 0.8 0.1 0.8\n")
    run_validator(monkeypatch, tmp_path)


def test_collinear_polygon_is_rejected(tmp_path, monkeypatch, capsys):
    make_dataset(tmp_path, "0 0.1 0.1 0.4 0.4 0.8 0.8\n")
    with pytest.raises(SystemExit) as error:
        run_validator(monkeypatch, tmp_path)
    assert error.value.code == 1
    assert "FAILED:" in capsys.readouterr().out


def test_non_finite_coordinate_is_rejected(tmp_path, monkeypatch, capsys):
    make_dataset(tmp_path, "0 0.1 0.1 nan 0.4 0.8 0.8\n")
    with pytest.raises(SystemExit) as error:
        run_validator(monkeypatch, tmp_path)
    assert error.value.code == 1
    assert "FAILED:" in capsys.readouterr().out


def test_self_intersecting_polygon_is_rejected(tmp_path, monkeypatch, capsys):
    # A crossed five-vertex polygon with non-zero shoelace area.
    make_dataset(
        tmp_path,
        "0 0.1 0.1 0.8 0.8 0.1 0.9 0.9 0.1 0.4 0.9\n",
    )
    with pytest.raises(SystemExit) as error:
        run_validator(monkeypatch, tmp_path)
    assert error.value.code == 1
    assert "self-intersect or touch" in capsys.readouterr().out


def test_concave_polygon_without_intersections_passes(tmp_path, monkeypatch):
    make_dataset(
        tmp_path,
        "1 0.1 0.1 0.8 0.1 0.8 0.4 0.4 0.4 0.4 0.8 0.1 0.8\n",
    )
    run_validator(monkeypatch, tmp_path)


def test_duplicate_image_stems_are_rejected(tmp_path, monkeypatch, capsys):
    make_dataset(tmp_path, "0 0.1 0.1 0.8 0.1 0.8 0.8 0.1 0.8\\n")
    image = np.zeros((32, 32, 3), dtype=np.uint8)
    assert cv2.imwrite(str(tmp_path / "images" / "train" / "sample.png"), image)

    with pytest.raises(SystemExit) as error:
        run_validator(monkeypatch, tmp_path)

    assert error.value.code == 1
    assert "multiple image files share the same stem" in capsys.readouterr().out


def test_consecutive_duplicate_polygon_vertex_is_rejected(tmp_path, monkeypatch, capsys):
    make_dataset(tmp_path, "0 0.1 0.1 0.8 0.1 0.8 0.1 0.8 0.8 0.1 0.8\\n")

    with pytest.raises(SystemExit) as error:
        run_validator(monkeypatch, tmp_path)

    assert error.value.code == 1
    assert "consecutive duplicate vertices" in capsys.readouterr().out
