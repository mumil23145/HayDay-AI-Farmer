# Teach Farm: supervised field annotation

The Android annotation screen is the first human-in-the-loop teaching step.
The user captures a screenshot during screen observation (or imports a gameplay
recording), opens a frame, selects the known state, and traces each individual
field boundary as a polygon.

Class IDs follow the training ontology:
- 0: empty_plot
- 1: growing_wheat
- 2: ripe_wheat (harvest-ready crop)

The app saves YOLO segmentation polygon labels beside the captured frames and
can export the dataset as a ZIP for offline validation and model training.

Important boundaries:
- A user's polygon and selected class are supervised labels, not executable
  tap coordinates. They must never be replayed to operate the game.
- Video import only extracts candidate frames. Unlabelled frames are not
  training examples.
- Annotation does not itself train a model or make live predictions.
- Model training, held-out evaluation, TFLite export, and Android segmentation
  decoding remain separate required steps before automatic field discovery.
- Label one plot per polygon; do not combine adjacent fields.


## Direct access to captured screenshots

The annotation screen includes an **Open captured farm screenshots** action. On Android 10 and newer it lists recent images saved by the screen-capture service from the app's `Pictures/HayDayAIFarmer` MediaStore folder. On older supported Android versions it reads the app-specific pictures folder. Selecting a frame copies it into the private training image directory before annotation. If no captured frame is available, the user can still use the document picker or import a gameplay video.
