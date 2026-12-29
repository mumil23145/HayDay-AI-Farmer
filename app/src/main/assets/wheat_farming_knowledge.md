# Wheat field visual and action knowledge

## Supported scope
This knowledge applies only to wheat field observation, planting, and harvesting in Hay Day. It does not authorize actions involving other crops, machines, animals, visitors, shops, selling, or orders.

## Plot states
Each plot must be treated as an individual field tile and assigned one state:

| State | Meaning | Allowed operation |
|---|---|---|
| EMPTY_PLOT | Clearly visible bare field with no crop planted | May plant wheat |
| GROWING_WHEAT | Wheat is planted but has not reached the harvest-ready stage | Leave untouched |
| RIPE_WHEAT | Wheat has visibly reached the mature, harvest-ready stage | May harvest |
| UNCERTAIN | Plot boundary, crop identity, or growth stage is unclear | Leave untouched |

Do not mistake paths, decorations, shadows, buildings, or other ground textures for field plots. Do not classify every green object as wheat. Use crop texture and the visible stage, not colour alone. The user-labelled green planted field is a reference for GROWING_WHEAT; it is not a trained model and does not by itself define every field appearance.

## Observation
When asked “ماذا ترى؟”, inspect the latest screenshot and report the number of confidently identified empty, growing, ripe, and uncertain plots. Do not invent counts. State when a plot cannot be separated or classified reliably.

## Planting
When asked to plant wheat:
1. Identify only EMPTY_PLOT fields.
2. Ignore growing, ripe, and uncertain fields.
3. Confirm the wheat seed/tool selection from the visible UI before using it.
4. Propose at most one grounded gesture at a time.
5. Capture a new screenshot after the gesture and verify that the target plot changed as expected.
6. If verification fails or is ambiguous, stop and report it.

## Harvesting
When asked to harvest wheat:
1. Identify only RIPE_WHEAT fields.
2. Never harvest GROWING_WHEAT.
3. Never act on empty or uncertain fields.
4. Propose at most one grounded gesture at a time, avoiding paths that cross growing or uncertain plots.
5. Capture a new screenshot after the gesture and verify that the harvested plot is now empty.
6. If verification fails or is ambiguous, stop and report it.

## Combined request
For “harvest and plant”:
1. Harvest ripe wheat first.
2. Capture a new screenshot.
3. Re-detect all plots from that new screenshot.
4. Plant wheat only in plots now confidently classified as empty.
5. Never reuse old coordinates after a screen change.

## Confidence and safety
- No action from stale screenshots, unclear field boundaries, or low-confidence classifications.
- Only propose an action for an explicit user request.
- Use one gesture per analysis/verification cycle.
- Never claim an action happened because it was proposed. Only report completion after a new screenshot visibly confirms the expected state transition.
- If the target cannot be identified reliably, ask for a clearer view and do nothing.
