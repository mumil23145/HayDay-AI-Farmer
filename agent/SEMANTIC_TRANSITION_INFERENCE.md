# Semantic transition inference

## Purpose

The semantic teaching foundation stores scene observations before and after a user demonstration. This component extracts reliable *observed state changes* between those snapshots. It is an evidence-building step between learning from frames and later understanding what the user did.

## Current behavior

- Match entities by a stable tracking ID shared by the two observations.
- Report an entity only when its semantic role changes.
- Ignore entities that are missing from either side, unchanged, unknown, or below the configured confidence threshold.
- Preserve the two observation timestamps and use the lower of the two entity confidences.
- Reject time-reversed snapshots and duplicate IDs, because either condition makes matching ambiguous.

## Important limitation

A detected transition such as `EMPTY_PLOT → GROWING_WHEAT` does **not** by itself prove that a particular touch or action caused it. The user may have performed multiple actions, the scene may have changed for another reason, or the detector may have changed its prediction. The analyzer therefore returns state-change evidence only. It does not invent an action label, causal link, or executable step.

A later inference component must combine repeated demonstrations, temporal evidence, relevant UI state changes, and (when available) user confirmation before creating a reusable skill. Raw touch coordinates must never become the skill's execution plan.

## First teaching target: planting wheat

A future live teaching session should capture a short sequence around the demonstration and seek evidence such as:

1. A plot is confidently identified as `EMPTY_PLOT`.
2. The seed-selection UI becomes visible.
3. A wheat option is identified.
4. A plot is later identified as `GROWING_WHEAT`.

The current analyzer can extract the plot state transition only when upstream vision supplies stable entity IDs and semantic roles. It does not yet recognize these entities from screenshots, and it is not connected to live capture or the dialogue UI.
