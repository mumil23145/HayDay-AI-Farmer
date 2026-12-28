# HayDay AI Farmer

Android-native foundation for an observation-first Hay Day farming assistant.

## Implemented

- Kotlin Android application scaffold.
- GitHub Actions debug APK build.
- User-approved MediaProjection screen capture in a foreground service.
- Live capture diagnostics: frame count, frame dimensions, and sparse average-brightness sampling.
- Diagnostic sampling is performed in memory; frames are immediately released and are not saved or uploaded.
- Start/stop controls and an ongoing Android notification.
- No taps, swipes, planting, harvesting, or shop actions are performed.

## Planned architecture

1. Verify capture behavior on supported Android devices.
2. Integrate a field instance-segmentation model.
3. Classify plots as empty, growing wheat, ripe wheat, or non-plot.
4. Validate detections on held-out gameplay screenshots and review overlays.
5. Keep any later interaction workflow separately gated by validation and explicit user direction.

The current plot detector is an interface placeholder. There is no trained model or verified field-detection accuracy yet.

## Build

GitHub Actions builds the debug APK on pushes to `main`. Download the `hayday-ai-farmer-debug` artifact from a successful workflow run.

## Platform note

Screen capture requires explicit Android user consent. This prototype does not automate game input. Review the game's current terms before using any automation features; third-party automation may be restricted by the game operator.


## Goal-driven decision planning

A first pure-Kotlin decision layer has been added under `app/.../agent`. It accepts model detections plus a user-selected goal, rejects stale or malformed observations, and creates an explainable plan for ripe, empty, and growing plots. It is not yet connected to the live capture screen because the trained detector is not available. No game input is sent.
