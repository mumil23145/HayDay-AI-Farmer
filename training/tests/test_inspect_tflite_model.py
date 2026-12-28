from __future__ import annotations
import importlib.util
from pathlib import Path

MODULE_PATH = Path(__file__).resolve().parents[1] / "inspect_tflite_model.py"
spec = importlib.util.spec_from_file_location("inspect_tflite_model", MODULE_PATH)
inspector = importlib.util.module_from_spec(spec)
spec.loader.exec_module(inspector)


class FakeArray:
    def tolist(self):
        return [1, 3, 640, 640]


def test_tensor_record_preserves_signature_and_quantization() -> None:
    detail = {
        "index": 2,
        "name": "output_mask",
        "shape": FakeArray(),
        "shape_signature": FakeArray(),
        "dtype": "uint8",
        "quantization_parameters": {
            "scales": [0.25],
            "zero_points": [128],
            "quantized_dimension": 0,
        },
        "quantization": (0.25, 128),
    }
    record = inspector.tensor_record(detail)
    assert record["index"] == 2
    assert record["shape"] == [1, 3, 640, 640]
    assert record["data_type"] == "UINT8"
    assert record["quantization"]["scales"] == [0.25]
    assert record["quantization"]["zero_points"] == [128]


def test_tensor_record_handles_missing_quantization() -> None:
    record = inspector.tensor_record({
        "index": 0,
        "name": "images",
        "shape": [1, 640, 640, 3],
        "shape_signature": [1, 640, 640, 3],
        "dtype": "float32",
    })
    assert record["data_type"] == "FLOAT32"
    assert record["quantization"]["scales"] == []
    assert record["quantization"]["legacy_scale"] == 0.0


def test_canonical_dtype_maps_supported_and_other_types() -> None:
    assert inspector.canonical_dtype("float32") == "FLOAT32"
    assert inspector.canonical_dtype("uint8") == "UINT8"
    assert inspector.canonical_dtype("int8") == "INT8"
    assert inspector.canonical_dtype("int32") == "INT32"
