# Semi-automatic label propagation (review required)

`propagate_labels.py` reduces repeated polygon drawing by propagating one
reviewed seed frame's plot masks to nearby frames using dense optical flow.

It is a proposal generator, **not an AI field detector** and not a source of
verified labels. It does not discover new plots outside the seed masks, and it
keeps the seed class unchanged. Therefore:

- Start with a carefully reviewed seed image and YOLO segmentation labels.
- Use frames from the same short, mostly stationary camera sequence.
- The script stops on large motion, resolution changes, invalid masks, or
  insufficient valid flow coverage.
- Inspect every generated label against its image. Correct boundaries and
  class changes (especially growing to ripe) manually.
- Do not propagate across zoom/pan transitions or use proposals as final
  training labels without review.
- Split train/validation/test by original recording session to prevent leakage.

Example:

```bash
python training/propagate_labels.py \
  --frames dataset/session01/frames \
  --seed-image dataset/session01/frames/frame_0001.jpg \
  --seed-label dataset/session01/labels/frame_0001.txt \
  --output dataset/session01/proposals \
  --max-frames 12
```

The script requires OpenCV and NumPy. Review proposals before merging them into
the training dataset. A failed or stopped propagation is preferable to silently
creating unreliable labels.
