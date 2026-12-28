# Reference sample: growing wheat field

- Sample ID: `hayday-user-ref-001`
- Source: user-provided Hay Day gameplay screenshot in the project conversation.
- Image dimensions: 1536 × 691 pixels.
- Primary confirmed visual class: `growing_wheat`.
- Annotation status: **reference only — polygon masks not yet created**.

## Visual observations

- The central planted area contains many small green wheat plants on cultivated soil. The user explicitly identified this appearance as growing wheat.
- Adjacent brown, furrowed cultivated plots are visible and are candidate `empty_plot` examples, but each plot boundary must be traced separately before labeling.
- Roads, grass, buildings, decorations, animals, and interface controls are background and must not be labeled as field instances.

## Annotation cautions

Do not draw one large polygon around the entire central planted region if it contains multiple separate plots. Create one polygon per actual field instance, using visible field boundaries. Do not infer hidden boundaries beneath UI elements or scenery. If a field boundary cannot be distinguished confidently, leave it unannotated.

## Dataset status

This sample has not been copied into the repository and is not part of the training dataset yet. It is a documented visual reference only. Before training, create a properly licensed/local dataset image and matching YOLO segmentation labels, then assign the source screenshot to exactly one of train, validation, or test.
