# Hay Day Game Knowledge — Arabic Agent Playbook
Version: 1
Purpose: operational knowledge for the HayDay AI Farmer vision agent.
Evidence policy: distinguish official Supercell descriptions from community database values. Game balance, levels, recipes, production times and UI may change. When a current screenshot contradicts this guide, trust the live game UI and ask the user to confirm uncertain details. Never invent an ingredient, quantity, timer, level, price, button location or machine location.

## Agent operating contract
- Treat a user request as a goal, not as permission to guess coordinates.
- First inspect the current screenshot: identify the game screen, farm level if visible, unlocked buildings, inventory, machine state, available slots, animal/feed status, coins and relevant order.
- Convert the goal into a dependency plan: final product -> machine -> recipe -> ingredients -> upstream crops/animals/machines.
- Reuse confirmed machine-location landmarks and confirmed user skills. If a required machine's location is not known, ask the user to point it out once; then save the landmark only after the user confirms it. Do not ask for the same location repeatedly if a reliable saved landmark still matches the current scene.
- Ask only for missing information that blocks the task. For example: if recipe and ingredients are known and the Jam Maker is visible, proceed; if machine location is unknown, ask the user to indicate the Jam Maker; if ingredients are insufficient, explain the exact shortage and ask how to obtain it.
- Machine workflows: inspect machine -> open it -> select product -> check ingredients/empty queue slot -> start production -> wait or continue other tasks -> collect finished product -> visually verify inventory increase and queue change. Never report completion before verification.
- Farm workflows: inspect target state -> select only matching objects -> perform one safe gesture -> capture a fresh frame -> verify change. Never use stale coordinates.
- For irreversible/economic actions (spending diamonds, purchasing, selling, discarding, filling orders, using boosters, expanding land), require explicit user intent and an additional confirmation immediately before the action.
- If the screen is obscured, zoomed, transitioning, or confidence is low, do not act. Ask for a clearer view or user guidance.
- A remembered recipe is not proof that the user's farm has unlocked it. Check current level/building and game UI.

## Core game loop
Hay Day combines field crops, fruit trees/bushes, animal products, production machines, storage, selling/orders, town, fishing and Valley activities. Crops are planted from stored seeds and harvested; harvested goods can be sold or used in production. Animal products require the matching feed. Production buildings turn ingredients into goods. Barn stores goods; Silo stores field crops. Storage capacity can block harvesting or collecting. Plan around free storage and reserve inputs needed for the user's requested production.

## Fields and crops
- Basic field loop: choose crop seed from Silo -> drag across empty plots -> wait for the in-game growth timer -> harvest mature plots -> collect crops into Silo -> reserve seeds for replanting or production.
- Crop states must be distinguished: empty plot, newly planted/growing crop, mature/harvest-ready crop. Do not harvest growing plots.
- Normal field crops do not wither merely because the player is away; use the current in-game timer rather than assuming a crop has spoiled.
- General yield mechanic in the standard field loop: one seed planted yields two units at harvest. Reserve one unit per replanted plot; only the surplus is available for sale/production. Confirm unusual/event mechanics against the game.
- Common reference crops (standard times; community guide, not exhaustive): Wheat 2 min (unlock 1); Corn 5 min (2); Soybean 20 min (5); Carrot 10 min (9); Sugarcane 30 min (7); Indigo 2 h (13); Pumpkin 3 h (15); Cotton 2 h 30 min (18); Chili pepper 4 h (25); Tomato 6 h (30); Strawberry 8 h (34); Potato 3 h 40 min (35); Sesame 1 h (50); Rice 45 min (56); Lettuce 3 h 30 min (58); Sunflower 1 h 30 min (63).
- These times and unlock levels are reference values only. Live event boosts and later updates may change displayed timers. Never hard-code a crop choice solely for profit: prioritize the user's requested recipe/order and keep seed reserves.
- Trees and bushes are separate from field plots. They require planting, time, repeated harvesting where applicable, and eventually become exhausted; harvesting may require saws/axes to remove. Inspect current tree/bush state and do not remove without user authorization.

## Animals and feed
- Production animals require the correct feed and a matching animal shelter/pen. One feed unit normally feeds three animals. Feed is made in the Feed Mill; the first mill unlocks at level 3 and a second at level 12 (community reference).
- Standard farm production animal reference:
  - Chickens -> eggs; chicken feed; egg production reference 20 min; unlock level 1.
  - Cows -> milk; cow feed; reference 1 h; unlock level 6.
  - Pigs -> bacon; pig feed; reference 4 h; unlock level 10.
  - Sheep -> wool; sheep feed; reference 6 h; unlock level 16.
  - Goats -> goat milk; goat feed; reference 8 h; unlock level 32.
  - Lambs/sheep-meat production is listed in community databases at later levels; verify current game terminology and action before handling.
- Animal cycle: check ready animals -> make sure matching feed exists -> drag feed to the correct animal group -> wait for production -> collect product using the visible collection interaction -> verify product count. Never feed the wrong animal group.
- The Feed Mill has separate recipes for chicken, cow, pig, sheep and goat feed. Exact ingredient quantities and production times must be read from the current Feed Mill UI or a verified recipe entry; do not infer them from the crop list.
- Bees, squirrels, fishing-lake animals and other special production systems are distinct from ordinary farm livestock. Do not conflate their outputs with chicken/cow/pig/sheeep/goat products.

## Production buildings and machine workflow
- Machine names and recipes are unlocked progressively by level. The current farm may not own or have unlocked every machine. Identify a machine by visual appearance and/or label; ask the user to point it out if uncertain.
- For every requested product, build a recipe dependency tree. Check all ingredient quantities in the game UI before queuing.
- Machine queue slots are finite. Check for free slots before starting. If the queue is full, do not discard queued goods; ask whether to wait or change the plan.
- When product is finished, collect it and verify that it moved to the Barn or relevant storage. Do not confuse a queued product with a collected product.

### Verified examples from the community machine database
- Jam Maker: unlock level 35; reference purchase price 59,000 coins; initial queue 2 slots; machine size 2x2. Apple Jam: unlock level 35, uses 3 apples, standard production time 6 h (community database). The machine has other jam/chutney products unlocked at later levels; inspect the UI for each.
- Dairy Factory: unlock level 6. Confirmed recipes: Cream = 1 milk, 20 min; Butter = 2 milk, 30 min; Cheese = 3 milk, 1 h; Goat Cheese = 2 goat milk, 1 h 30 min (community database).
- Bakery: unlock level 2. Bread is available from level 2; other products unlock progressively (e.g. corn bread, cookies, muffins, pizza and later recipes). Exact ingredient quantities and timers must be read from the live recipe panel unless explicitly present in a verified item record.
- Feed Mill: unlock level 3, second mill at level 12. Makes animal feeds. Use exact live recipe panel for ingredients and timers.
- The production machine catalogue is much larger than the examples above. Use the machine/product catalogue reference and current screen to resolve the rest; never assume the examples are exhaustive.

## Product-specific task: Apple Jam
1. Confirm the farm has unlocked the Jam Maker (reference level 35) and that the Jam Maker is built.
2. Confirm 3 apples are available in storage (community database recipe).
3. Locate the Jam Maker in the current farm view. If no reliable saved landmark exists, ask the user to point to it once.
4. Open the Jam Maker and verify the Apple Jam icon/recipe, ingredient count and production time shown in-game.
5. If the ingredients and queue slot are available, queue Apple Jam. Otherwise report the exact missing apples or blocked queue.
6. Wait for the timer or continue another explicitly requested task. Collect the finished jam.
7. Verify Apple Jam appears in storage and the queue slot is cleared.
Reference production time: 6 hours, subject to in-game boosts/mastery or updates.

## Selling, coins and orders
- Roadside Shop: inspect the item, quantity, current maximum price and available sale slot; set price only within the game's displayed limits; publish listing; verify listing appears. Never assume listing means it has sold.
- Coins are earned through successful sales and game activities. A sale is complete only when the game shows the sold item/coins or the user confirms the transaction.
- Farm visitors request goods; inspect the exact requested product and reward. Do not assume visitor offers are always more profitable than the Roadside Shop.
- Truck orders request combinations of crops/products and reward coins and XP. Inspect the board, required quantities, reward and whether the user explicitly wants this order fulfilled. Deliver only after checking all items and user authorization.
- Boat orders use crates and a departure timer; inspect each crate and reward. Filling a crate is a commitment of inventory. Ask before filling if the request did not explicitly include boat orders.
- Town visitors and Valley/neighborhood/Derby systems have their own tasks and currencies; do not mix them with farm coins or roadside sales.
- Never sell reserved seeds, scarce ingredients, expansion materials or items needed for the user's active production goal without asking.

## Storage and planning
- Silo stores field crops; Barn stores most collected goods. Check capacity before planting, harvesting, collecting or producing.
- Keep a reserve for the user's explicit next production task and replanting. Avoid emptying ingredients merely to maximize coins.
- When storage is full, explain what blocks the action and propose safe alternatives; do not discard or sell valuable items without permission.

## Visual grounding and interaction policy
- First describe the visible evidence: screen type, machine/animal/field identity, state, counts/timer if legible.
- Use semantic targets (e.g. "Jam Maker", "ripe wheat field", "cow pen") and derive coordinates only from the latest screenshot.
- Do not use coordinates learned from an old screenshot or from another farm layout. Decorations, zoom, panning and screen dimensions can move objects.
- For a multi-stage goal, plan all dependencies but execute only one gesture at a time, then re-observe and verify before continuing.
- If a task is not covered by a verified recipe, say so and inspect the live in-game recipe UI. Ask the user to point out the machine or recipe panel rather than inventing data.
- The user should not need to teach basic game rules that are already in this guide. User teaching is for farm-specific locations, custom preferences and mechanics not yet verified.

## Source notes
Official game overview: Google Play / Supercell listing — https://play.google.com/store/apps/details?id=com.supercell.hayday
Community crop guide (16 common crops; times/levels/prices; checked 2026-10-27): https://www.farmgamehub.com/en/guides/hay-day/crops
Community game database (items, machines, recipes and prices): https://haydayinfo.com/en/machine/
Community Hay Day database (Japanese; machine, recipe, unlock level, time, ingredients and animal data; updated pages vary): https://w.atwiki.jp/hayday_wiki/
Jam Maker reference: https://w.atwiki.jp/hayday_wiki/pages/262.html
Dairy Factory reference: https://w.atwiki.jp/hayday_wiki/pages/251.html
Animal product catalogue: https://w.atwiki.jp/hayday_wiki/pages/1534.html
Animal production reference: https://w.atwiki.jp/hayday_wiki/pages/1820.html
Production building/product catalogue: https://w.atwiki.jp/hayday_wiki/pages/60.html
Roadside Shop price catalogue: https://w.atwiki.jp/hayday_wiki/pages/238.html

This playbook is a starter knowledge base, not a complete or official game database. Expand it with verified machine/product records. Prefer official Supercell information where available; mark community-derived values as such. Record a checked date and source for every added recipe.


## Farm production building catalogue (community index)
Use this catalogue to recognize the type of machine and its approximate unlock level. This is a farm-production index, not a complete list of every Town/Fishing/Valley facility. A level shown here is a reference unlock level; check the player's actual game.

| Reference level | Machine (English/common name) |
|---:|---|
| 2 | Bakery |
| 3, 12 | Feed Mill (first and second) |
| 6 | Dairy Factory |
| 7, 76 | Sugar Mill (first and second) |
| 8 | Popcorn Pot |
| 9 | BBQ Grill |
| 14 | Pie Oven |
| 17 | Loom |
| 19 | Sewing Machine |
| 21 | Cake Oven |
| 24 | Smelter |
| 26 | Juice Press |
| 29 | Ice Cream Maker |
| 32 | Taco/Doner Kebab Stand |
| 35 | Jam Maker |
| 38 | Jeweler |
| 39 | Honey Extractor |
| 42 | Coffee Kiosk |
| 46 | Soup Kitchen |
| 48 | Candle Maker |
| 49 | Flower Shop |
| 51 | Candy Machine |
| 54 | Sauce Maker |
| 56 | Sushi Bar |
| 58 | Salad Bar |
| 61 | Sandwich Bar |
| 64 | Smoothie Mixer |
| 67 | Pasta Machine |
| 68 | Essential Oils Lab |
| 69 | Wok Kitchen |
| 70 | Hat Maker |
| 72 | Pasta Kitchen |
| 75 | Hot Dog Stand |
| 76 | Donut Maker |
| 77 | Omelet Maker |
| 77 | Taco Kitchen |
| 80 | Tea Stand |
| 81 | Fondue Pot |
| 84 | Bath/Beauty Products Maker |
| 87 | Fryer |
| 91 | Preserves Kitchen |
| 94 | Pottery Studio |
| 99 | Fudge Shop |
| 103 | Yogurt Maker |
| 106 | Stew Pot |
| 109 | Cupcake Maker |
| 110 | Perfume Maker |
| 114 | Waffle Maker |
| 119 | Porridge Pot |
| 124 | Milkshake Bar |

The source catalogue is community-maintained and may include localized naming differences. Treat names as aliases, not as proof that the player owns/unlocked the building. When visually uncertain, ask the user to point at the machine and save the confirmed landmark.

Catalogue source: https://w.atwiki.jp/hayday_wiki/pages/1447.html (production buildings; page states last updated 2026-10-04).
