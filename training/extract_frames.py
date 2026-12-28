"""Extract a reviewable, time-indexed frame dataset from a gameplay video.

This script creates candidate images only. It never labels frames or assigns
train/validation/test splits; those require session-aware human review.
"""
from __future__ import annotations

import argparse
import csv
import json
import re
from datetime import datetime, timezone
from pathlib import Path

import cv2


def safe_session_id(value: str) -> str:
    cleaned = re.sub(r"[^A-Za-z0-9_-]+", "_", value).strip("_")
    if not cleaned:
        raise SystemExit("Session ID must contain at least one letter or number.")
    return cleaned[:80]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("video", type=Path, help="Input gameplay video")
    parser.add_argument("--output", type=Path, default=Path("dataset/unassigned"))
    parser.add_argument("--interval", type=float, default=1.5,
                        help="Seconds between candidate frame checks (default: 1.5)")
    parser.add_argument("--difference", type=float, default=3.0,
                        help="Minimum mean grayscale pixel difference from last saved frame")
    parser.add_argument("--max-width", type=int, default=1600,
                        help="Downscale wider frames to this width; 0 keeps original size")
    parser.add_argument("--session-id", default=None,
                        help="Stable ID shared by all videos from the same gameplay session")
    args = parser.parse_args()

    if args.interval <= 0:
        parser.error("--interval must be greater than zero")
    if not 0 <= args.difference <= 255:
        parser.error("--difference must be between 0 and 255")
    if args.max_width < 0:
        parser.error("--max-width cannot be negative")
    if not args.video.is_file():
        raise SystemExit(f"Video not found: {args.video}")

    capture = cv2.VideoCapture(str(args.video))
    if not capture.isOpened():
        raise SystemExit(f"Could not open video: {args.video}")

    fps = capture.get(cv2.CAP_PROP_FPS)
    frame_count_reported = int(capture.get(cv2.CAP_PROP_FRAME_COUNT))
    width_reported = int(capture.get(cv2.CAP_PROP_FRAME_WIDTH))
    height_reported = int(capture.get(cv2.CAP_PROP_FRAME_HEIGHT))
    if fps <= 0:
        capture.release()
        raise SystemExit("Video FPS could not be read.")

    session_id = safe_session_id(args.session_id or args.video.stem)
    frame_step = max(1, round(fps * args.interval))
    args.output.mkdir(parents=True, exist_ok=True)
    manifest_path = args.output / f"{session_id}_frames.csv"
    saved = 0
    frame_index = 0
    previous_gray = None

    try:
        with manifest_path.open("w", newline="", encoding="utf-8") as manifest:
            writer = csv.writer(manifest)
            writer.writerow(["session_id", "filename", "source_video", "frame_index",
                             "timestamp_seconds", "source_fps", "width", "height",
                             "review_status"])
            while True:
                ok, frame = capture.read()
                if not ok:
                    break
                if frame_index % frame_step == 0:
                    gray = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
                    changed = (previous_gray is None or
                               cv2.absdiff(gray, previous_gray).mean() >= args.difference)
                    if changed:
                        height, width = frame.shape[:2]
                        if args.max_width > 0 and width > args.max_width:
                            scale = args.max_width / width
                            frame = cv2.resize(
                                frame, (args.max_width, round(height * scale)),
                                interpolation=cv2.INTER_AREA
                            )
                        filename = f"{session_id}_f{frame_index:08d}.jpg"
                        destination = args.output / filename
                        if destination.exists():
                            raise SystemExit(
                                f"Refusing to overwrite existing frame: {destination}. "
                                "Use a different session ID or output folder."
                            )
                        if not cv2.imwrite(
                            str(destination), frame,
                            [cv2.IMWRITE_JPEG_QUALITY, 95]
                        ):
                            raise SystemExit(f"Could not write frame: {destination}")
                        saved += 1
                        previous_gray = gray
                        writer.writerow([
                            session_id, filename, args.video.name, frame_index,
                            round(frame_index / fps, 3), round(fps, 4),
                            frame.shape[1], frame.shape[0], "needs_annotation"
                        ])
                frame_index += 1
    finally:
        capture.release()

    metadata = {
        "session_id": session_id,
        "source_video": args.video.name,
        "created_utc": datetime.now(timezone.utc).isoformat(),
        "source_fps": round(fps, 4),
        "reported_frame_count": frame_count_reported,
        "processed_frame_count": frame_index,
        "reported_width": width_reported,
        "reported_height": height_reported,
        "sample_interval_seconds": args.interval,
        "minimum_mean_gray_difference": args.difference,
        "saved_candidate_frames": saved,
        "labels_status": "needs_annotation",
        "split_status": "unassigned"
    }
    metadata_path = args.output / f"{session_id}_session.json"
    metadata_path.write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")

    print(f"Extracted {saved} candidate frames from {frame_index} video frames.")
    print(f"Session ID: {session_id}")
    print(f"Frame manifest: {manifest_path}")
    print(f"Session metadata: {metadata_path}")
    print("Keep this session together when creating train/val/test splits.")


if __name__ == "__main__":
    main()
