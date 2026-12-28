#!/usr/bin/env python3
"""Validate that an Android model contract matches an inspected TFLite signature."""
from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Any

EXPECTED_CLASSES = ["empty_plot", "growing_wheat", "ripe_wheat"]
SUPPORTED_TYPES = {"FLOAT32", "UINT8", "INT8"}


def validate_bundle(inspection: dict[str, Any], contract: dict[str, Any]) -> list[str]:
    errors: list[str] = []
    if not isinstance(inspection, dict):
        return ["Inspection report must be a JSON object."]
    if not isinstance(contract, dict):
        return ["Model contract must be a JSON object."]
    if inspection.get("report_type") != "tflite_interpreter_signature":
        errors.append("Inspection report type is missing or unsupported.")
    if inspection.get("decoder_status") != "CONFIRMED":
        errors.append("Inspection report does not confirm decoder semantics.")
    inputs = inspection.get("inputs")
    outputs = inspection.get("outputs")
    if not isinstance(inputs, list) or len(inputs) != 1:
        errors.append("Exactly one inspected input tensor is required.")
        inputs = []
    elif not isinstance(inputs[0], dict):
        errors.append("Inspected input tensor metadata must be an object.")
        inputs = []
    if not isinstance(outputs, list) or not outputs:
        errors.append("At least one inspected output tensor is required.")
        outputs = []
    elif any(not isinstance(item, dict) for item in outputs):
        errors.append("Every inspected output tensor must be an object.")
        outputs = [item for item in outputs if isinstance(item, dict)]

    if contract.get("format_version") != 1:
        errors.append("Contract format_version must be 1.")
    input_contract = contract.get("input")
    if not isinstance(input_contract, dict):
        errors.append("Contract input section is missing.")
        input_contract = {}
    if inputs:
        observed = inputs[0]
        if input_contract.get("shape") != observed.get("shape"):
            errors.append("Contract input shape differs from inspected model.")
        if input_contract.get("data_type") != observed.get("data_type"):
            errors.append("Contract input data type differs from inspected model.")
    if input_contract.get("color_order") != "RGB":
        errors.append("Android preprocessor currently requires RGB input.")
    data_type = input_contract.get("data_type")
    expected_norm = (
        {"FLOAT32": "ZERO_TO_ONE", "INT8": "ZERO_TO_ONE", "UINT8": "ZERO_TO_255"}.get(data_type)
        if isinstance(data_type, str) else None
    )
    if not isinstance(data_type, str) or data_type not in SUPPORTED_TYPES:
        errors.append("Input data type is not supported by Android preprocessor.")
    elif input_contract.get("normalization") != expected_norm:
        errors.append("Input normalization is incompatible with Android preprocessor.")

    contract_outputs = contract.get("outputs")
    if not isinstance(contract_outputs, list) or not contract_outputs:
        errors.append("Contract must define at least one output tensor.")
        contract_outputs = []
    observed_indices: set[int] = set()
    for item in outputs:
        index = item.get("index")
        if isinstance(index, bool) or not isinstance(index, int) or index < 0:
            errors.append("Every inspected output tensor must have a non-negative integer index.")
        elif index in observed_indices:
            errors.append(f"Duplicate inspected output tensor index {index}.")
        else:
            observed_indices.add(index)
    seen: set[int] = set()
    for item in contract_outputs:
        if not isinstance(item, dict):
            errors.append("Each output contract entry must be an object.")
            continue
        index = item.get("tensor_index")
        layout = item.get("layout")
        if isinstance(index, bool) or not isinstance(index, int) or index not in observed_indices:
            errors.append(f"Output tensor index {index!r} is not present in inspection.")
        elif index in seen:
            errors.append(f"Duplicate output tensor index {index}.")
        else:
            seen.add(index)
        if not isinstance(layout, str) or not layout.strip() or "REPLACE" in layout.upper():
            errors.append(f"Output tensor {index!r} has a placeholder or missing layout.")
    if seen != observed_indices:
        errors.append("Contract must describe every inspected output tensor exactly once.")

    if contract.get("class_names") != EXPECTED_CLASSES:
        errors.append("Class names/order must be empty_plot, growing_wheat, ripe_wheat.")
    return errors


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inspection", type=Path)
    parser.add_argument("contract", type=Path)
    args = parser.parse_args()
    try:
        inspection = json.loads(args.inspection.read_text(encoding="utf-8"))
        contract = json.loads(args.contract.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise SystemExit(f"Could not read valid JSON inputs: {exc}") from exc
    errors = validate_bundle(inspection, contract)
    if errors:
        print("MODEL BUNDLE INVALID")
        for error in errors:
            print(f"- {error}")
        raise SystemExit(1)
    print("MODEL BUNDLE SIGNATURE CHECK PASSED")
    print("Note: this checks metadata consistency, not decoder accuracy.")


if __name__ == "__main__":
    main()
