#!/usr/bin/env python3
"""Inspect an exported TFLite model and write its exact tensor metadata."""
from __future__ import annotations
import argparse
import json
from pathlib import Path
from typing import Any

def load_interpreter(model_path: Path):
    try:
        from tflite_runtime.interpreter import Interpreter
        return Interpreter(model_path=str(model_path)), "tflite_runtime"
    except ImportError:
        pass
    try:
        import tensorflow as tf
        return tf.lite.Interpreter(model_path=str(model_path)), "tensorflow"
    except ImportError as exc:
        raise SystemExit("Install tflite-runtime or TensorFlow to inspect .tflite files.") from exc

def json_value(value: Any):
    if hasattr(value, "tolist"):
        return value.tolist()
    if isinstance(value, (list, tuple)):
        return [json_value(item) for item in value]
    if isinstance(value, (str, int, float, bool)) or value is None:
        return value
    return str(value)

def canonical_dtype(dtype: Any) -> str:
    """Return the TFLite contract spelling for common interpreter dtypes."""
    raw = getattr(dtype, "__name__", str(dtype))
    aliases = {
        "float32": "FLOAT32",
        "uint8": "UINT8",
        "int8": "INT8",
        "int32": "INT32",
        "int64": "INT64",
        "bool": "BOOL",
    }
    return aliases.get(raw.lower(), raw.upper())


def tensor_record(detail: dict[str, Any]) -> dict[str, Any]:
    quant = detail.get("quantization_parameters") or {}
    legacy = detail.get("quantization", (0.0, 0))
    return {
        "index": int(detail["index"]),
        "name": str(detail.get("name", "")),
        "shape": json_value(detail.get("shape", [])),
        "shape_signature": json_value(detail.get("shape_signature", [])),
        "data_type": canonical_dtype(detail.get("dtype")),
        "quantization": {
            "scales": json_value(quant.get("scales", [])),
            "zero_points": json_value(quant.get("zero_points", [])),
            "quantized_dimension": int(quant.get("quantized_dimension", 0)),
            "legacy_scale": float(legacy[0]),
            "legacy_zero_point": int(legacy[1]),
        },
    }

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path)
    parser.add_argument("--output", type=Path, default=Path("tflite-model-inspection.json"))
    args = parser.parse_args()
    if not args.model.is_file():
        raise SystemExit(f"Model file not found: {args.model}")
    interpreter, runtime_name = load_interpreter(args.model)
    interpreter.allocate_tensors()
    inputs = [tensor_record(x) for x in interpreter.get_input_details()]
    outputs = [tensor_record(x) for x in interpreter.get_output_details()]
    report = {
        "report_type": "tflite_interpreter_signature",
        "model_file": args.model.name,
        "inspection_runtime": runtime_name,
        "inputs": inputs,
        "outputs": outputs,
        "decoder_status": "NOT_SPECIFIED",
        "notes": [
            "Metadata is observed from this exact TFLite file.",
            "Tensor shapes alone do not identify a segmentation decoder.",
            "Confirm output semantics and class ordering before creating the Android contract."
        ]
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Inspection report written to: {args.output}")
    print(f"Inputs: {len(inputs)}; outputs: {len(outputs)}")
    for item in inputs:
        print(f"INPUT {item['index']}: {item['name']} {item['shape']} {item['data_type']}")
    for item in outputs:
        print(f"OUTPUT {item['index']}: {item['name']} {item['shape']} {item['data_type']}")

if __name__ == "__main__":
    main()
