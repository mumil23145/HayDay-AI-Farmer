# HayDay AI Farmer

An Android project for computer-vision-assisted Hay Day farming workflows.

## Initial scope

The first development phase focuses on:
- Detecting field plots from the live game screen.
- Classifying plots as empty, growing, or ready to harvest.
- Building an observation-only vision pipeline before enabling any interaction.
- Planning wheat planting, harvesting, and roadside-shop workflows.

## Planned Android architecture

- Kotlin Android application.
- MediaProjection for screen capture, with the required user consent.
- OpenCV for image processing and camera/scene alignment.
- An instance-segmentation model for plot boundaries and crop-state recognition.
- A task-driven decision layer that follows user-defined instructions.
- Accessibility-based interaction only after validation and where permitted.

## Development milestones

1. Create the Android application foundation and screen-capture flow.
2. Prepare and label gameplay screenshots for training and evaluation.
3. Train and validate plot segmentation and crop-state recognition.
4. Run observation-only tests and review detection overlays.
5. Consider controlled actions only after the vision system meets agreed accuracy targets.

## Current status

Project setup. The dataset and trained vision model are not yet available, and automated gameplay actions are not implemented.

## Safety and compatibility

Automated interaction may be restricted by the game's terms and could put an account at risk. This project does not attempt to bypass game protections. Model runtime compatibility and licensing must be reviewed before distribution.
