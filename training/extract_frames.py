"""Extract a sparse, de-duplicated frame set from Hay Day gameplay videos.

Frames are written to an unassigned folder. This script does not label images
or create train/validation/test splits; those decisions require session-aware
review to prevent near-duplicate leakage.
"""
from __future__ import annotations

import argparse
import csv
from pathlib import Path

import cv2


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("video", type=Path, help="Input gameplay video")
    parser.add_argument("--output", type=Path, default=Path("dataset/unassigned"))
    parser.add_argument("--interval", type=float, default=1.5,
                        help="Minimum seconds between candidate frames (default: 1.5)")
    parser.add_argument("--difference", type=float, default=3.0,
                        help="Minimum mean grayscale pixel difference (0-255) from last saved frame")
    parser.add_argument("--max-width", type=int, default=1600,
                        help="Downscale wider frames to this width; 0 keeps original size")
    args = parser.parse_args()

    if args.interval <= 0:
        parser.error("--interval must be greater than zero")
    if not 0 <= args.difference <= 255:
        parser.error("--difference must be between 0 and 255")
    if not args.video.is_file():
        raise SystemExit(f"Video not found: {args.video}")

    capture = cv2.VideoCapture(str(args.video))
    if not capture.isOpened():
        raise SystemExit(f"Could not open video: {args.video}")

    fps = capture.get(cv2.CAP_PROP_FPS)
    if fps <= 0:
        capture.release()
        raise SystemExit("Video FPS could not be read.")

    frame_step = max(1, round(fps * args.interval))
    args.output.mkdir(parents=True, exist_ok=True)
    manifest_path = args.output / "frames_manifest.csv"
    saved = 0
    frame_index = 0
    previous_gray = None

    with manifest_path.open("w", newline="", encoding="utf-8") as manifest:
        writer = csv.writer(manifest)
        writer.writerow(["filename", "source_video", "frame_index", "timestamp_seconds",
                         "width", "height", "review_status"])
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
                        frame = cv2.resize(frame, (args.max_width, round(height * scale)),
                                           interpolation=cv2.INTER_AREA)
                    filename = f"{args.video.stem}_f{frame_index:08d}.jpg"
                    destination = args.output / filename
                    if not cv2.imwrite(str(destination), frame,
                                       [cv2.IMWRITE_JPEG_QUALITY, 95]):
                        raise SystemExit(f"Could not write frame: {destination}")
                    saved += 1
                    previous_gray = gray
                    writer.writerow([filename, args.video.name, frame_index,
                                     round(frame_index / fps, 3), frame.shape[1],
                                     frame.shape[0], "needs_annotation"])
            frame_index += 1

    capture.release()
    print(f"Extracted {saved} candidate frames from {frame_index} video frames.")
    print(f"Review images and manifest in: {args.output}")
    print("Do not split frames randomly: keep frames from the same session together.")


if __name__ == "__main__":
    main()
