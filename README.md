# HayDay AI Farmer

Android-native foundation for an observation-first Hay Day farming assistant.

## Implemented

- Kotlin Android application scaffold and GitHub Actions debug APK build.
- User-approved MediaProjection screen capture in a foreground service.
- Live frame diagnostics, including dimensions, frame count, brightness sampling, and visual scene-registration estimates.
- Optional TensorFlow Lite model loading with an explicit JSON model contract.
- A tested adapter that maps externally decoded field polygons into normalized semantic scene observations, ready for identity tracking and before/after transition analysis. This adapter is not a detector and is not yet wired to live capture because no validated segmentation decoder/model is available.
- Raw TFLite inference is attempted on sampled frames only when a matching model and contract are installed.
- Explicit user-requested screenshot saving for dataset collection; ordinary diagnostic frames remain in memory and are released.
- A training screenshot/video annotation workflow and dataset export.
- Pure-Kotlin goal parsing and decision-planning components with freshness and geometry checks.
- A conversational teaching entry point in the floating panel: free-form explanations are saved against the current teaching frame, field-state descriptions are recorded as reviewable notes, and supported wheat goals receive transparent, non-executable task plans. The dialogue recognizes explicit “did you understand?” and “repeat the process” requests, while clearly distinguishing captured evidence from a verified executable skill. The `review` command summarizes the active or most recently finished session, shows which saved frames each note refers to, and lists the user-marked START/END action boundaries with elapsed time and frame count. Matching labels are paired in start order to show the observed duration and frame delta; unmatched boundaries remain visible as raw markers. These measurements are temporal evidence only; they do not establish causality or create a verified skill.
- Explicit clarification for unsupported shop/selling requests instead of silently accepting or partially executing them.

## Important current limitations

The repository does **not** currently contain a trained Hay Day model, an Android segmentation decoder, or verified field-detection accuracy. The live capture path can load a compatible TFLite model and run raw inference, but it cannot yet convert model outputs into field instances. Therefore the displayed plot count is not a real field count and must not be used to drive game actions.

No taps, swipes, planting, harvesting, or shop actions are performed. The app remains observation-only. A task plan is an explanation of intended stages, not proof that the live screen has been interpreted or that a learned skill is executable.

## Model and dataset workflow

1. Keep the live game visible while the user starts a teaching session and demonstrates a task. The assistant captures periodic visual frames; the user can narrate steps and mark action boundaries.
2. Review the demonstration evidence and manually label individual fields as `empty_plot`, `growing_wheat`, or `ripe_wheat`. Ask the assistant what it understood and correct its interpretation before treating any skill as learned.
3. The dataset workflow below is an optional vision-improvement path, not a prerequisite for starting interactive teaching. Split complete gameplay sessions into train, validation, and test sets when model training is needed.
4. Run `python training/validate_dataset.py /path/to/dataset`.
5. Train using `python training/train.py --data training/dataset.yaml` after updating the dataset YAML path.
6. Inspect the exact exported TFLite file and confirm its tensor semantics.
7. Implement and test a decoder for that exact export, then validate on held-out gameplay sessions and supported Android devices.

A single reference screenshot or a successful APK build is not sufficient to establish model accuracy. Do not enable automatic game interaction until detection and coordinate mapping have passed independent validation.

## Build

GitHub Actions builds the debug APK on pushes to `main`. Download the `hayday-ai-farmer-debug` artifact from a successful workflow run.

## Platform note

Screen capture requires explicit Android user consent. Review the game's current terms before using any automation features; third-party automation may be restricted by the game operator.

## Local-first AI agent direction

The product is designed to **learn a skill once, store it locally, and reuse it without a cloud AI call every time**. The intended loop is: observe a demonstration → infer semantic steps → ask the user to confirm → verify and save the skill → retrieve it locally on future requests → perceive the current screen locally → act one step at a time → verify each result.

The app already contains semantic skill models, a deterministic versioned codec, a private app-storage repository, and a teaching lifecycle that persists a skill only after successful postcondition verification. These components are foundations; they are not yet connected to a validated live Hay Day detector or an action service.

The default workflow must not depend on a paid AI API, VPS, or hosted backend. A remote AI model may only be an optional teaching aid if a supported no-additional-cost access route is available and the user opts in. A ChatGPT subscription is not an API key and does not automatically grant API access to a third-party Android app.

See [docs/AGENT_ARCHITECTURE.md](docs/AGENT_ARCHITECTURE.md) for the local-first architecture, skill-memory design, safety rules, and delivery phases. Routine skill retrieval and execution are intended to work on-device and offline once local perception and action capabilities are implemented and validated.
