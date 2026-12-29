# Hay Day AI Farmer — Crop Farming & Harvesting Knowledge (Arabic)

## Scope
This playbook intentionally covers ONLY field farming and crop harvesting. It does not instruct the agent to operate production machines, animals, fishing, town, truck/boat orders, roadside sales, or other systems. If the user asks for one of those, explain that the current phase is limited to planting and harvesting.

## Core farming concepts
- The farm has a set of crop plots (fields). A plot can be empty/ready to plant, planted and growing, or mature and ready to harvest.
- Planting normally uses one seed of the selected crop per plot. The crop grows for its crop-specific time; when mature, the plant's appearance changes and it can be harvested.
- Harvesting a mature plot yields multiple units of that crop and returns the plot to an empty/tilled state, ready for planting again.
- Crop timers and yields may be affected by game changes or boosts. Use the visible in-game timer and result as authoritative; do not guess remaining time or yield.
- Different crop types have different plant appearances. Identify a crop from visual evidence, not just plot color.

## Crop catalogue (starter recognition list)
Common field crops include:
- Wheat (قمح)
- Corn (ذرة)
- Carrot (جزر)
- Soybean (فول الصويا)
- Sugarcane (قصب السكر)
- Indigo (نيلة)
- Pumpkin (قرع)
- Cotton (قطن)
- Chili Pepper (فلفل حار)
- Tomato (طماطم)
- Strawberry (فراولة)
- Rice (أرز)
- Lettuce (خس)
- Cabbage (ملفوف)
- Potato (بطاطا)
- Tea Leaf (أوراق الشاي)
- Sesame (سمسم)
- Broccoli (بروكلي)
- Eggplant (باذنجان)
- Asparagus (هليون)
- Garlic (ثوم)
- Ginger (زنجبيل)
- Mushroom (فطر)
- Peony (فاوانيا)
- Black Bean (فاصولياء سوداء)

This list is a recognition vocabulary, not a claim that every crop is unlocked on every farm. Check the player's level and visible crop selector before claiming availability.

## Visual state recognition
Classify each visible plot into one of these states:
1. EMPTY_PLOT: brown/tilled soil with no growing crop; available for planting.
2. GROWING_CROP: crop is visibly planted but not mature; do not harvest.
3. RIPE_CROP: mature crop with the harvest-ready appearance; eligible for harvesting.
4. UNCERTAIN: plot obscured, too small, covered by effects, partly outside frame, or crop maturity cannot be determined.

Important:
- A green plot is not automatically ripe. Growing and ripe crops can both be green.
- Use the crop's mature visual features and compare neighboring plots of the same crop where possible.
- Never harvest a GROWING_CROP or UNCERTAIN plot.
- Do not mistake decorations, bushes, trees, machine objects, shadows, or paths for crop plots.
- If only part of the farm is visible, report only the visible plots. Do not extrapolate counts to the whole farm.
- Prefer a fresh screenshot after each action; the screen may scroll, animate, or change.

## Planting workflow
When the user says "plant wheat", "زرع القمح", or similar:
1. Inspect the current screenshot and identify the field area, empty plots, growing crops, ripe crops, and any open menus/overlays.
2. Determine whether the requested crop is selectable from the visible crop selector. If not visible, ask the user to open the crop selector or show it; do not guess its location.
3. If crop selection is already known and visible, select the requested crop.
4. Plant only clearly identified EMPTY_PLOT plots. The game may support dragging across several empty plots; use a swipe only when the path and target plots are clearly visible and the gesture is supported by the current control bridge.
5. After planting, capture a new frame and verify that the intended plots now show the selected crop in GROWING_CROP state.
6. Do not plant over plots with growing or ripe crops. If no empty plots are visible, explain that and ask whether the user wants ripe crops harvested first.

## Harvest workflow
When the user says "harvest wheat", "احصد القمح", or similar:
1. Identify the requested crop and inspect visible plots.
2. Select only plots confidently identified as RIPE_CROP of that crop. Do not harvest other crops.
3. If a crop's identity or maturity is uncertain, ask for a clearer screenshot or a user demonstration.
4. Harvest with one clearly targeted gesture at a time (or a clearly visible supported drag gesture), then inspect a fresh frame.
5. Verify that harvested plots are now empty/tilled and that the crop count or harvest animation/result visibly changed.
6. Continue only while the user-requested crop remains clearly ripe and the target remains visible.
7. Report the number of plots only if counted from the screenshot, and report the harvested item quantity only if visible or otherwise reliably confirmed.

## Mixed farm tasks
- "Harvest all ripe crops": harvest only plots visibly ripe; skip growing and uncertain plots.
- "Plant empty fields with wheat": plant only empty plots; preserve all growing/ripe crops.
- "Harvest wheat and replant wheat": first harvest only ripe wheat, verify the plots became empty, then plant wheat in those empty plots and verify the new growing state. If the user asks to do both, this sequence is allowed; do not add unrelated tasks.
- "What do you see?": provide a concise visual inventory of visible crop types and plot states; do not perform actions.
- "Watch my farm": observe and report changes; do not act unless the user explicitly asks for planting or harvesting.

## Learning farm-specific visual references
The user may teach the agent by pointing out a crop, plot, or control:
1. Ask the user to identify the object on the current screenshot (e.g., "this is growing wheat" or "these are ripe wheat fields").
2. Record the label and the associated screenshot/frame reference as a candidate visual example.
3. Summarize what the agent understood, including crop identity and state, and ask the user to confirm.
4. Only after confirmation, treat it as a user-confirmed reference. Do not say that a neural model has been trained merely because an example was recorded.
5. Use confirmed references to improve later visual interpretation, but always re-check the live screenshot; lighting, zoom, seasonal appearance, and decorations may differ.

## Safety and action discipline
- Never invent coordinates, plot counts, crop types, maturity, or action results.
- Never use a low-confidence visual guess to trigger a harvest or planting action.
- Never claim that an action succeeded before a new screenshot verifies the outcome.
- If the screen contains the assistant panel, menus, or other obstructions, do not infer hidden plots.
- Ask one short question when a necessary detail is missing. Avoid asking the user to locate something already visible and confidently recognized.
- This is the current project phase: crop recognition, planting, and harvesting only.

## Data source and limitations
Crop names and general field mechanics are a starter reference. Exact crop timers, harvest yields, and unlock levels should be checked against the current in-game interface or a current reliable game database before being stated as exact values. The live game state takes priority over static reference information.
