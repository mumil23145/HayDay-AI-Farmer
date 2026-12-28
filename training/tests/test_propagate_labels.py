from pathlib import Path
import importlib.util

import cv2
import numpy as np
import pytest

MODULE_PATH = Path(__file__).resolve().parents[1] / "propagate_labels.py"
spec = importlib.util.spec_from_file_location("propagate_labels", MODULE_PATH)
propagate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(propagate)


def write_frame(path: Path) -> None:
    image = np.zeros((160, 160), dtype=np.uint8)
    cv2.rectangle(image, (30, 30), (120, 120), 180, thickness=-1)
    cv2.imwrite(str(path), image)


def test_static_frame_generates_reviewable_proposal(tmp_path: Path) -> None:
    frames = tmp_path / "frames"
    output = tmp_path / "proposals"
    frames.mkdir()
    first = frames / "000.jpg"
    second = frames / "001.jpg"
    write_frame(first)
    write_frame(second)
    label = tmp_path / "seed.txt"
    label.write_text("0 0.1875 0.1875 0.7625 0.1875 0.7625 0.7625 0.1875 0.7625\n")

    propagate.main_args = None
    import sys
    old_argv = sys.argv
    try:
        sys.argv = [
            "propagate_labels.py", "--frames", str(frames),
            "--seed-image", str(first), "--seed-label", str(label),
            "--output", str(output), "--max-frames", "1",
        ]
        propagate.main()
    finally:
        sys.argv = old_argv

    assert (output / "000.txt").is_file()
    proposal = output / "001.txt"
    assert proposal.is_file()
    values = proposal.read_text().strip().split()
    assert values[0] == "0"
    assert len(values) >= 7


def test_rejects_unsupported_class(tmp_path: Path) -> None:
    label = tmp_path / "bad.txt"
    label.write_text("7 0.1 0.1 0.8 0.1 0.8 0.8\n")
    with pytest.raises(ValueError, match="unsupported class"):
        propagate.read_yolo_polygons(label, 160, 160)


def test_rejects_out_of_range_coordinates(tmp_path: Path) -> None:
    label = tmp_path / "bad.txt"
    label.write_text("0 0.1 0.1 1.2 0.1 0.8 0.8\n")
    with pytest.raises(ValueError, match="0..1"):
        propagate.read_yolo_polygons(label, 160, 160)
