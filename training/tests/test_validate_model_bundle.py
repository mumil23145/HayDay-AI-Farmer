from __future__ import annotations
import importlib.util
from pathlib import Path

MODULE_PATH = Path(__file__).resolve().parents[1] / "validate_model_bundle.py"
spec = importlib.util.spec_from_file_location("validate_model_bundle", MODULE_PATH)
validator = importlib.util.module_from_spec(spec)
spec.loader.exec_module(validator)


def valid_pair():
    inspection = {
        "report_type": "tflite_interpreter_signature",
        "decoder_status": "CONFIRMED",
        "inputs": [{"shape": [1, 320, 320, 3], "data_type": "FLOAT32"}],
        "outputs": [{"index": 0}, {"index": 1}],
    }
    contract = {
        "format_version": 1,
        "input": {
            "shape": [1, 320, 320, 3],
            "data_type": "FLOAT32",
            "color_order": "RGB",
            "normalization": "ZERO_TO_ONE",
        },
        "outputs": [
            {"tensor_index": 0, "layout": "documented_detection_tensor"},
            {"tensor_index": 1, "layout": "documented_prototype_masks"},
        ],
        "class_names": ["empty_plot", "growing_wheat", "ripe_wheat"],
    }
    return inspection, contract


def test_matching_model_signature_passes():
    inspection, contract = valid_pair()
    assert validator.validate_bundle(inspection, contract) == []


def test_unconfirmed_decoder_is_rejected():
    inspection, contract = valid_pair()
    inspection["decoder_status"] = "NOT_SPECIFIED"
    assert any("does not confirm decoder" in item for item in validator.validate_bundle(inspection, contract))


def test_shape_mismatch_and_placeholder_layout_are_rejected():
    inspection, contract = valid_pair()
    contract["input"]["shape"] = [1, 640, 640, 3]
    contract["outputs"][1]["layout"] = "REPLACE_WITH_REAL_LAYOUT"
    errors = validator.validate_bundle(inspection, contract)
    assert any("input shape differs" in item for item in errors)
    assert any("placeholder or missing layout" in item for item in errors)


def test_missing_output_tensor_is_rejected():
    inspection, contract = valid_pair()
    contract["outputs"].pop()
    assert any("every inspected output tensor" in item for item in validator.validate_bundle(inspection, contract))



def test_non_object_inputs_return_validation_errors():
    assert validator.validate_bundle([], {}) == ["Inspection report must be a JSON object."]
    assert validator.validate_bundle({}, []) == ["Model contract must be a JSON object."]


def test_malformed_data_type_does_not_crash():
    inspection, contract = valid_pair()
    contract["input"]["data_type"] = ["FLOAT32"]
    errors = validator.validate_bundle(inspection, contract)
    assert any("data type is not supported" in item for item in errors)


def test_invalid_and_duplicate_inspected_output_indices_are_rejected():
    inspection, contract = valid_pair()
    inspection["outputs"] = [{"index": "0"}, {"index": 0}, {"index": 0}]
    errors = validator.validate_bundle(inspection, contract)
    assert any("non-negative integer index" in item for item in errors)
    assert any("Duplicate inspected output tensor index 0" in item for item in errors)


def test_non_object_output_metadata_is_rejected():
    inspection, contract = valid_pair()
    inspection["outputs"] = [{"index": 0}, None]
    errors = validator.validate_bundle(inspection, contract)
    assert any("Every inspected output tensor must be an object" in item for item in errors)
