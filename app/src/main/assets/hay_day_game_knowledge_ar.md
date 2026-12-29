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
- Jam Maker: unlock level 35; reference purchase price 59,000 coins; initial queue 2 slots; machine size 2x2. Apple Jam: unlock level 35; OG Dashboard reference production time 5 h 6 min. Ingredient quantities must be checked in the live recipe panel. The machine has other jam/chutney products unlocked at later levels; inspect the UI for each.
- Dairy Factory: unlock level 6. Confirmed recipes: Cream: reference 17 min; Butter: 25 min; Cheese: 51 min; Goat Cheese: 1 h 16 min (OG Dashboard, checked 2026-12-29). Ingredient quantities must be checked in the live recipe panel.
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
Reference production time: 5 h 6 min in OG Dashboard (checked 2026-12-29); live game timer takes priority.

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


## Expanded product catalogue: unlock level and reference production time
Source: OG Dashboard Hay Day Buildings, community data checked 2026-12-29. Times are baseline reference times, not guaranteed live timers; building mastery, events, boosts and updates can change them. The number after the time is the listed roadside maximum price in coins in that database, not a promise of sale. Recipes' ingredient quantities are intentionally not inferred here: inspect the in-game product recipe preview before queuing. A product listed below is not necessarily unlocked on the player's farm.

### Bakery (building unlock Lv 2)
- Bread — product Lv 2; 4m; 21 coins.
- Corn Bread — Lv 7; 25m; 72.
- Cookie — Lv 10; 51m; 104.
- Raspberry Muffin — Lv 19; 38m; 140.
- Blackberry Muffin — Lv 26; 38m; 226.
- Blueberry Muffin — Lv 33; 38m; 230.
- Pizza — Lv 33; 12m; 190.
- Spicy Pizza — Lv 37; 12m; 226.
- Potato Bread — Lv 39; 38m; 284.
- Frutti di Mare Pizza — Lv 45; 12m; 403.
- Gingerbread Cookie — Lv 86; 25m; 273.
- Banana Bread — Lv 91; 25m; 424.
- Macaroon — Lv 101; 25m; 421.
- Pineapple Coconut Bars — Lv 120; 34m; 284.

### Feed Mill (building unlock Lv 3; second mill Lv 12)
- Chicken Feed — product Lv 3; 4m; 7 coins.
- Cow Feed — Lv 6; 8m; 14.
- Pig Feed — Lv 10; 17m; 14.
- Sheep Feed — Lv 16; 25m; 14.
- Lamb Feed — Lv 25; 8m; 18.
- Goat Feed — Lv 32; 34m; 14.
- Meat Bucket — Lv 34; 38m; 72.
- Wheat Bundle — Lv 34; 1h 16m; 50.

### Dairy (building unlock Lv 6)
- Cream — product Lv 6; 17m; 50 coins.
- Butter — Lv 9; 25m; 82.
- Cheese — Lv 12; 51m; 122.
- Goat Cheese — Lv 33; 1h 16m; 162.

### Sugar Mill (building unlock Lv 7; second mill Lv 76)
- Brown Sugar — product Lv 7; 17m; 32 coins.
- White Sugar — Lv 13; 34m; 50.
- Syrup — Lv 18; 1h 16m; 90.

### Popcorn Pot (building unlock Lv 8)
- Popcorn — product Lv 8; 25m; 32 coins.
- Buttered Popcorn — Lv 16; 51m; 126.
- Chili Popcorn — Lv 25; 1h 42m; 122.
- Honey Popcorn — Lv 40; 1h 16m; 360.
- Chocolate Popcorn — Lv 44; 2h 7m; 248.
- Snack Mix — Lv 64; 38m; 309.

### BBQ Grill (building unlock Lv 9)
- Pancake — product Lv 9; 25m; 108 coins.
- Bacon and Eggs — Lv 11; 51m; 201.
- Hamburger — Lv 18; 1h 42m; 180.
- Grilled Lamb Skewer — Lv 25; 17m; 90.
- Fish Burger — Lv 27; 1h 42m; 226.
- Steamed Mussels — Lv 27; 12m; 284.
- Roasted Tomatoes — Lv 30; 1h 16m; 118.
- Grilled Mussels — Lv 32; 1h 8m; 370.
- Baked Potato — Lv 35; 29m; 298.
- Fish and Chips — Lv 41; 1h 16m; 244.
- Lobster Skewer — Lv 48; 34m; 417.
- Garlic Bread — Lv 60; 12m; 198.
- Grilled Asparagus — Lv 67; 1h 3m; 486.
- Grilled Onion — Lv 68; 51m; 190.
- Winter Veggies — Lv 72; 21m; 198.
- Stuffed Peppers — Lv 80; 17m; 352.
- Grilled Eggplant — Lv 90; 34m; 324.
- Banana Pancakes — Lv 94; 51m; 352.
- Fish Skewer — Lv 96; 25m; 176.

### Pie Oven (building unlock Lv 14)
- Carrot Pie — product Lv 14; 51m; 82 coins.
- Pumpkin Pie — Lv 15; 1h 42m; 158.
- Bacon Pie — Lv 18; 2h 33m; 219.
- Apple Pie — Lv 28; 2h 7m; 270.
- Fish Pie — Lv 28; 1h 42m; 226.
- Feta Pie — Lv 34; 1h 16m; 223.
- Casserole — Lv 36; 1h 42m; 367.
- Shepherd's Pie — Lv 39; 1h 25m; 280.
- Asparagus Quiche — Lv 49; 1h 42m; 302.
- Chocolate Pie — Lv 65; 1h 3m; 514.
- Lemon Pie — Lv 67; 1h 54m; 446.
- Peach Tart — Lv 76; 2h 7m; 435.
- Passion Fruit Pie — Lv 92; 42m; 111.
- Mushroom Pot Pie — Lv 97; 51m; 162.
- Eggplant Parmesan — Lv 99; 38m; 442.

### Loom (building unlock Lv 17)
- Sweater — product Lv 17; 1h 42m; 151 coins.
- Cotton Fabric — Lv 18; 25m; 108.
- Blue Woolly Hat — Lv 19; 51m; 111.
- Blue Sweater — Lv 20; 2h 33m; 208.
- Red Scarf — Lv 48; 2h 7m; 288.
- Flower Shawl — Lv 71; 1h 16m; 295.

### Sewing Machine (building unlock Lv 19)
- Cotton Shirt — product Lv 19; 38m; 241 coins.
- Wooly Chaps — Lv 21; 1h 16m; 309.
- Violet Dress — Lv 25; 1h 54m; 327.
- Soothing Pad — Lv 45; 51m; 324.
- Pillow — Lv 51; 2h 33m; 676.
- Blanket — Lv 59; 2h 58m; 1,098.

### Cake Oven (building unlock Lv 21)
- Carrot Cake — product Lv 21; 1h 16m; 165 coins.
- Cream Cake — Lv 23; 2h 33m; 219.
- Red Berry Cake — Lv 23; 51m; 255.
- Cheesecake — Lv 24; 3h 24m; 284.
- Blueberry Cheesecake — Lv 31; 3h 24m; 500.
- Strawberry Cake — Lv 35; 2h 33m; 316.
- Chocolate Cake — Lv 36; 1h 42m; 320.
- Potato Feta Cake — Lv 38; 1h 42m; 309.
- Honey Apple Cake — Lv 42; 2h 50m; 482.
- Fancy Cake — Lv 54; 12m; 450.
- Pineapple Cake — Lv 65; 1h 3m; 259.
- Lemon Cake — Lv 68; 2h 7m; 896.
- Fruit Cake — Lv 89; 2h 33m; 450.
- Chocolate Roll — Lv 95; 1h 16m; 604.
- Pomegranate Cake — Lv 108; 2h 16m; 316.

### Mine and Smelter (building unlock Lv 24)
Mine outputs: Gold Ore (Lv 24), Platinum Ore (Lv 24), Silver Ore (Lv 24), Coal (Lv 33), Iron Ore (Lv 34). Mining is an action, not timed machine production; inspect available tools and require user confirmation before spending tools/diamonds.
- Silver Bar — product Lv 24; 6h 48m; 147 coins.
- Gold Bar — Lv 25; 10h 12m; 180.
- Platinum Bar — Lv 25; 13h 36m; 205.
- Refined Coal — Lv 33; 5h 6m; 108.
- Iron Bar — Lv 34; 5h 57m; 129.

### Juice Press (building unlock Lv 26)
- Carrot Juice — product Lv 26; 25m; 46 coins.
- Apple Juice — Lv 28; 1h 42m; 129.
- Cherry Juice — Lv 30; 2h 7m; 216.
- Berry Juice — Lv 31; 2h 33m; 205.
- Tomato Juice — Lv 31; 1h 16m; 162.
- Pineapple Juice — Lv 52; 38m; 68.
- Orange Juice — Lv 71; 1h 42m; 234.
- Grape Juice — Lv 84; 2h 7m; 104.
- Passion Fruit Juice — Lv 88; 38m; 64.
- Watermelon Juice — Lv 92; 51m; 108.
- Mango Juice — Lv 97; 42m; 230.
- Guava Juice — Lv 104; 46m; 252.

### Ice Cream Maker (building unlock Lv 29)
- Vanilla Ice Cream — product Lv 29; 1h 42m; 172 coins.
- Cherry Popsicle — Lv 33; 2h 33m; 352.
- Strawberry Ice Cream — Lv 34; 3h 24m; 331.
- Chocolate Ice Cream — Lv 39; 2h 7m; 342.
- Sesame Ice Cream — Lv 50; 1h 42m; 176.
- Peanut Butter Milkshake — Lv 68; 1h 25m; 619.
- Affogato — Lv 78; 17m; 435.
- Orange Sorbet — Lv 78; 2h 58m; 399.
- Peach Ice Cream — Lv 83; 2h 33m; 450.
- Mint Ice Cream — Lv 85; 1h 54m; 288.
- Banana Split — Lv 96; 2h 58m; 403.
- Coconut Ice Cream — Lv 102; 12m; 320.
- Fruit Sorbet — Lv 106; 51m; 518.

### Net Maker (building unlock Lv 30)
- Fishing Net — product Lv 30; 3h 24m.
- Mystery Net — Lv 30; 2h 33m.
- Lobster Trap — Lv 44; 1h 42m.
- Duck Trap — Lv 50; 51m.

### Doner Kebab Stand (building unlock Lv 32)
- Lamb Doner Wrap — product Lv 32; 17m; 172 coins.
- Spicy Bean Doner — Lv 32; 25m; 471.
- Tower Doner Supreme — Lv 58; 34m; 356.

### Jam Maker (building unlock Lv 35)
- Apple Jam — product Lv 35; 5h 6m; 219 coins.
- Raspberry Jam — Lv 36; 5h 57m; 252.
- Blackberry Jam — Lv 37; 6h 48m; 388.
- Cherry Jam — Lv 38; 5h 57m; 334.
- Strawberry Jam — Lv 50; 6h 22m; 270.
- Blueberry Chutney — Lv 70; 3h 24m; 579.
- Marmalade — Lv 74; 7h 13m; 457.
- Peach Jam — Lv 79; 6h 48m; 464.
- Grape Jam — Lv 85; 5h 31m; 162.
- Plum Jam — Lv 94; 4h 15m; 385.
- Passion Fruit Jam — Lv 96; 4h 32m; 118.

### Jeweler (building unlock Lv 38)
- Bracelet — product Lv 38; 1h 42m; 514 coins.
- Necklace — Lv 39; 2h 33m; 727.
- Diamond Ring — Lv 40; 3h 24m; 824.
- Iron Bracelet — Lv 41; 1h 16m; 658.
- Flower Pendant — Lv 98; 51m; 698.

### Honey Extractor (building unlock Lv 39)
- Honey — product Lv 39; 17m; 154 coins.
- Beeswax — Lv 48; 38m; 234.

### Coffee Kiosk (building unlock Lv 42)
- Espresso — product Lv 42; 4m; 248 coins.
- Caffe Latte — Lv 43; 8m; 219.
- Caffe Mocha — Lv 45; 12m; 291.
- Raspberry Mocha — Lv 46; 25m; 259.
- Hot Chocolate — Lv 47; 21m; 316.
- Caramel Latte — Lv 62; 12m; 345.
- Iced Banana Latte — Lv 88; 17m; 277.

### Lobster Pool (building unlock Lv 44)
- Lobster Tail — product Lv 44; 6h; 201 coins.

### Soup Kitchen (building unlock Lv 46)
- Lamb Soup — product Lv 46; 1h 42m; 180 coins.
- Lobster Soup — Lv 46; 2h 7m; 612.
- Mussel Chowder — Lv 47; 2h 33m; 626.
- Tomato Soup — Lv 47; 1h 16m; 478.
- Pumpkin Soup — Lv 49; 1h 42m; 392.
- Asparagus Soup — Lv 51; 51m; 255.
- Fish Soup — Lv 53; 2h 33m; 298.
- Cabbage Soup — Lv 65; 1h 16m; 270.
- Onion Soup — Lv 72; 2h 7m; 327.
- Noodle Soup — Lv 73; 1h 42m; 432.
- Potato Soup — Lv 78; 2h 7m; 255.
- Bell Pepper Soup — Lv 81; 51m; 439.
- Broccoli Soup — Lv 87; 1h 3m; 237.
- Mushroom Soup — Lv 104; 1h 8m; 176.

### Candle Maker (building unlock Lv 48)
- Strawberry Candle — product Lv 48; 1h 42m; 370 coins.
- Raspberry Candle — Lv 52; 1h 29m; 360.
- Lemon Candle — Lv 72; 1h 54m; 457.
- Colorful Candles — Lv 84; 1h 33m; 324.
- Floral Candle — Lv 95; 1h 42m; 442.

### Flower Shop (building unlock Lv 49)
- Rustic Bouquet — product Lv 49; 38m; 208 coins.
- Bright Bouquet — Lv 65; 17m; 338.
- Gracious Bouquet — Lv 73; 34m; 500.
- Candy Bouquet — Lv 90; 17m; 554.
- Birthday Bouquet — Lv 92; 17m; 349.
- Soft Bouquet — Lv 93; 25m; 298.
- Veggie Bouquet — Lv 106; 12m; 352.

### Duck Salon (building unlock Lv 50)
- Duck Feather — product Lv 50; 3h; 140 coins.

### Candy Machine (building unlock Lv 51)
- Caramel Apple — product Lv 51; 1h 42m; 255 coins.
- Toffee — Lv 52; 1h 16m; 176.
- Chocolate — Lv 54; 17h; 460.
- Lollipop — Lv 57; 10h 12m; 342.
- Jelly Beans — Lv 60; 20h 24m; 684.
- Honey Peanuts — Lv 63; 34m; 468.
- Cotton Candy — Lv 75; 25m; 226.
- Sesame Brittle — Lv 78; 51m; 270.

### Sauce Maker (building unlock Lv 54)
- Bean Dip — product Lv 54; 34m; 126 coins.
- Soy Sauce — Lv 54; 2h 33m; 154.
- Olive Oil — Lv 60; 38m; 277.
- Mayonnaise — Lv 62; 12m; 367.
- Lemon Curd — Lv 66; 21m; 378.
- Olive Dip — Lv 66; 38m; 468.
- Tomato Sauce — Lv 69; 25m; 230.
- Salsa — Lv 77; 17m; 252.
- Hummus — Lv 95; 25m; 277.
- Tart Dressing — Lv 100; 25m; 288.

### Sushi Bar (building unlock Lv 56)
- Mussel Nigiri — product Lv 56; 1h 16m; 543 coins.
- Sushi Roll — Lv 56; 51m; 489.
- Lobster Sushi — Lv 59; 51m; 637.
- Egg Sushi — Lv 63; 1h 42m; 550.
- Big Sushi Roll — Lv 76; 1h 16m; 648.
- Rice Ball — Lv 110; 38m; 464.

### Salad Bar (building unlock Lv 58)
- Bean Salad — product Lv 58; 51m; 169 coins.
- Feta Salad — Lv 58; 1h 16m; 745.
- BLT Salad — Lv 62; 1h 29m; 723.
- Seafood Salad — Lv 64; 1h 42m; 763.
- Pasta Salad — Lv 67; 2h 7m; 759.
- Veggie Platter — Lv 74; 1h 42m; 266.
- Coleslaw — Lv 75; 1h 3m; 468.
- Beetroot Salad — Lv 76; 38m; 234.
- Summer Rolls — Lv 78; 51m; 316.
- Fruit Salad — Lv 82; 1h 42m; 597.
- Summer Salad — Lv 84; 2h 33m; 554.
- Mushroom Salad — Lv 89; 51m; 216.
- Orange Salad — Lv 117; 38m; 558.

### Sandwich Bar (building unlock Lv 61)
- Veggie Bagel — product Lv 61; 34m; 532 coins.
- Bacon Toast — Lv 65; 1h 25m; 648.
- Egg Sandwich — Lv 66; 1h 8m; 583.
- Honey Toast — Lv 69; 51m; 255.
- Peanut Butter and Jelly Sandwich — Lv 71; 21m; 601.
- Cucumber Sandwich — Lv 79; 29m; 464.
- Onion Melt — Lv 84; 1h 16m; 417.
- Goat Cheese Toast — Lv 92; 42m; 302.
- Hummus Wrap — Lv 109; 25m; 374.

### Smoothie Mixer (building unlock Lv 64)
- Berry Smoothie — product Lv 64; 1h 3m; 547 coins.
- Green Smoothie — Lv 66; 38m; 320.
- Cucumber Smoothie — Lv 70; 34m; 266.
- Yogurt Smoothie — Lv 70; 51m; 349.
- Mixed Smoothie — Lv 88; 25m; 504.
- Black Sesame Smoothie — Lv 93; 38m; 313.
- Cocoa Smoothie — Lv 100; 34m; 511.
- Plum Smoothie — Lv 102; 29m; 522.
- Tropical Smoothie — Lv 104; 34m; 475.

### Pasta Maker (building unlock Lv 67)
- Fresh Pasta — product Lv 67; 12m; 43 coins.
- Rice Noodles — Lv 73; 17m; 100.

### Essential Oils Lab (building unlock Lv 68)
- Lemon Essential Oil — product Lv 68; 8m; 288 coins.
- Chamomile Essential Oil — Lv 74; 8m; 72.
- Ginger Essential Oil — Lv 80; 17m; 162.
- Mint Essential Oil — Lv 85; 12m; 172.

### Wok Kitchen (building unlock Lv 69)
- Fried Rice — product Lv 69; 51m; 205 coins.
- Lamb Stir Fry — Lv 69; 1h 42m; 270.
- Spicy Fish — Lv 79; 1h 16m; 543.
- Peanut Noodles — Lv 86; 38m; 597.
- Tofu Stir Fry — Lv 89; 1h 3m; 306.

### Hat Maker (building unlock Lv 70)
- Cloche Hat — product Lv 70; 1h 42m; 468 coins.
- Top Hat — Lv 72; 2h 58m; 619.
- Sun Hat — Lv 74; 2h 7m; 558.
- Flower Crown — Lv 86; 1h 42m; 331.

### Pasta Kitchen (building unlock Lv 72)
- Gnocchi — product Lv 72; 1h 8m; 475 coins.
- Mussel Linguine — Lv 73; 1h 16m; 583.
- Veggie Lasagna — Lv 74; 1h 25m; 532.
- Lobster Pasta — Lv 79; 1h 42m; 637.
- Broccoli Pasta — Lv 83; 51m; 345.
- Pasta Carbonara — Lv 83; 2h 7m; 410.
- Spicy Pasta — Lv 87; 1h 16m; 576.
- Mushroom Pasta — Lv 101; 1h 3m; 280.

### Hot Dog Stand (building unlock Lv 75)
- Hot Dog — product Lv 75; 25m; 370 coins.
- Tofu Dog — Lv 76; 38m; 367.
- Corn Dog — Lv 78; 51m; 529.
- Onion Dog — Lv 80; 1h 3m; 306.

### Donut Maker (building unlock Lv 76)
- Plain Donut — product Lv 76; 12m; 129 coins.
- Sprinkled Donut — Lv 79; 17m; 313.
- Crunchy Donut — Lv 82; 25m; 594.
- Cream Donut — Lv 86; 21m; 230.
- Bacon Donut — Lv 88; 25m; 388.
- Filled Donut — Lv 93; 29m; 403.

### Omelet Station (building unlock Lv 77)
- Colorful Omelet — product Lv 77; 51m; 136 coins.
- Spring Omelet — Lv 77; 34m; 230.
- Cheese Omelet — Lv 79; 1h 16m; 464.
- Rice Omelet — Lv 83; 1h 42m; 572.
- Potato Omelet — Lv 87; 1h 3m; 270.

### Taco Kitchen (building unlock Lv 77)
- Spicy Bean Taco — product Lv 77; 1h 42m; 453 coins.
- Taco — Lv 77; 38m; 396.
- Fish Taco — Lv 79; 1h 16m; 392.
- Quesadilla — Lv 82; 51m; 241.
- Nachos — Lv 87; 1h 3m; 432.

### Tea Stand (building unlock Lv 80)
- Green Tea — product Lv 80; 25m; 241 coins.
- Milk Tea — Lv 81; 38m; 190.
- Honey Tea — Lv 83; 34m; 313.
- Lemon Tea — Lv 86; 17m; 241.
- Apple Ginger Tea — Lv 88; 25m; 169.
- Orange Tea — Lv 89; 34m; 255.
- Iced Tea — Lv 92; 25m; 252.
- Mint Tea — Lv 97; 29m; 255.
- Chamomile Tea — Lv 100; 17m; 144.
- Pomegranate Tea — Lv 107; 29m; 313.

### Fondue Pot (building unlock Lv 81)
- Chocolate Fondue — product Lv 81; 21m; 626 coins.
- Bacon Fondue — Lv 86; 25m; 507.
- Cheese Fondue — Lv 91; 17m; 493.
- Tropical Fondue — Lv 100; 29m; 417.

### Bath Kiosk (building unlock Lv 84)
- Honey Soap — product Lv 84; 51m; 327 coins.
- Lemon Lotion — Lv 84; 1h 3m; 403.
- Exfoliating Soap — Lv 93; 51m; 363.
- Honey Face Mask — Lv 99; 1h 16m; 320.
- Rich Soap — Lv 121; 59m; 266.

### Deep Fryer (building unlock Lv 87)
- Bacon Fries — product Lv 87; 21m; 302 coins.
- Hand Pies — Lv 91; 17m; 295.
- Chili Poppers — Lv 98; 34m; 406.
- Falafel — Lv 98; 46m; 226.
- Fried Candy Bar — Lv 100; 12m; 658.
- Samosa — Lv 103; 1h 3m; 223.

### Preservation Station (building unlock Lv 91)
- Pickles — product Lv 91; 3h 24m; 270 coins.
- Canned Fish — Lv 95; 3h 7m; 471.
- Kimchi — Lv 98; 4h 15m; 219.
- Dried Fruit — Lv 102; 2h 33m; 266.
- Guava Compote — Lv 104; 3h 41m; 421.

### Pottery Studio (building unlock Lv 94)
- Tea Pot — product Lv 94; 3h 7m; 219 coins.
- Potted Plant — Lv 96; 3h 7m; 151.
- Clay Mug — Lv 99; 2h 50m; 212.

### Fudge Shop (building unlock Lv 99)
- Rich Fudge — product Lv 99; 1h 42m; 644 coins.
- Mint Fudge — Lv 102; 2h 7m; 522.
- Chili Fudge — Lv 104; 2h 25m; 540.
- Lemon Fudge — Lv 108; 1h 33m; 590.
- Peanut Fudge — Lv 111; 1h 16m; 1,141.

### Yogurt Maker (building unlock Lv 103)
- Plain Yogurt — product Lv 103; 1h 42m; 234 coins.
- Strawberry Yogurt — Lv 105; 34m; 529.
- Tropical Yogurt — Lv 109; 51m; 457.

### Stew Pot (building unlock Lv 106)
- Chickpea Stew — product Lv 106; 1h 16m; 284 coins.
- Chili Stew — Lv 109; 1h 42m; 370.
- Winter Stew — Lv 112; 1h 59m; 295.

### Cupcake Maker (building unlock Lv 109)
- Guava Cupcake — product Lv 109; 59m; 583 coins.
- Plain Cupcake — Lv 109; 34m; 280.
- Tropical Cupcake — Lv 112; 1h 16m; 572.
- Cookie Cupcake — Lv 114; 1h 42m; 712.

### Perfumerie (building unlock Lv 110)
- Fresh Diffuser — product Lv 110; 17m; 349 coins.
- Zesty Perfume — Lv 113; 12m; 388.
- Calming Diffuser — Lv 116; 21m; 169.

### Waffle Maker (building unlock Lv 114)
- Berry Waffle — product Lv 114; 29m; 604 coins.
- Plain Waffle — Lv 114; 21m; 198.
- Chocolate Waffle — Lv 117; 34m; 637.
- Blueberry Waffle — Lv 118; 35m; 669.
- Breakfast Waffle — Lv 119; 38m; 424.

### Porridge Bar (building unlock Lv 119)
- Apple Porridge — product Lv 119; 17m; 522 coins.
- Breakfast Bowl — Lv 119; 42m; 604.
- Sweet Porridge — Lv 120; 38m; 466.
- Fresh Porridge — Lv 122; 29m; 435.

### Milkshake Bar (building unlock Lv 124)
- Vanilla Milkshake — product Lv 124; 38m; 673 coins.
- Mocha Milkshake — Lv 125; 25m; 856.
- Fruity Milkshake — Lv 126; 29m; 759.

## Official production rules (Supercell Support)
- Each production building makes one item at a time; players can queue products in available slots. The product starts when ingredients are available and it is placed in the queue.
- Buildings start with 1–3 unlocked slots; up to 9 slots can be unlocked with Diamonds. Farm Pass may temporarily add 2 slots to one of three selected buildings.
- A machine may say the queue is full even when its visible production slots seem empty if too many finished products are waiting to be collected on the machine's product desk. Collect ready goods into the Barn first.
- If the Barn is full, goods cannot be moved from the machine desk to storage; free space or upgrade storage before continuing.
- Tap a product icon to preview the required ingredient quantities before queuing.
- Products not yet started may be cancelled; the game may charge 2 Diamonds or offer an ad, and returns the ingredients. Never cancel automatically.
- Machine mastery progresses by production hours; stars may provide time, coin or XP bonuses. Always use the live displayed timer, not the baseline reference time.
Official source: https://support.supercell.com/hay-day/en/articles/products.html

## Critical data correction policy
Earlier quick notes in this file included approximate recipe counts/times. Where they conflict with this expanded catalogue or the live game UI, use the live game UI first, then the latest checked source. This catalogue lists product names, unlock levels, baseline times and reference sale values; it does NOT contain complete ingredient quantities. The agent must not claim an exact ingredient recipe unless it has been separately verified. Keep recipe quantities as a separate structured dataset as they are collected from reliable sources or observed in-game.

## Sources for this catalogue
- OG Dashboard, "Hay Day Production Buildings — unlock level & cost", community database checked 2026-12-29: https://ogdashboard.com/hayday/buildings
- Supercell Support, "Products" (official machine queue, slots, ingredients preview, Barn/collection and mastery rules): https://support.supercell.com/hay-day/en/articles/products.html


## Exact ingredient recipes verified from the goods database
Source: OG Dashboard Goods catalogue, 439 entries, checked 2026-12-29: https://ogdashboard.com/hayday/goods . The listed recipe quantity is for one production batch unless the live UI indicates otherwise. Always compare with the in-game ingredient preview before starting.

### Core animal/feed and dairy chain
- Egg: 1 Chicken Feed; chicken production time 20m.
- Chicken Feed: 1 Corn + 2 Wheat; Feed Mill 4m.
- Cow Feed: 1 Corn + 2 Soybean; Feed Mill 8m.
- Milk: 1 Cow Feed; cow production 1h.
- Cream: 1 Milk; Dairy 17m.
- Butter: 2 Milk; Dairy 25m.
- Cheese: 3 Milk; Dairy 51m.
- Pig Feed: 2 Carrot + 1 Soybean; Feed Mill 17m.
- Bacon: 1 Pig Feed; pig production 4h.
- Sheep Feed: 1 Soybean + 3 Wheat; Feed Mill 25m.
- Wool: 1 Sheep Feed; sheep production 6h.
- Lamb Feed: 4 Black Bean + 2 Soybean; Feed Mill 8m.
- Lamb Chop: 1 Lamb Feed; lamb production 30m.
- Goat Feed: 2 Carrot + 1 Corn + 1 Wheat; Feed Mill 34m.
- Goat Milk: 1 Goat Feed; goat production 8h.
- Goat Cheese: 2 Goat Milk; Dairy 1h 16m.
- Meat Bucket: 3 Fish Fillet + 5 Carrot; Feed Mill 38m.
- Wheat Bundle: 75 Wheat; Feed Mill 1h 16m.
- Honeycomb: produced by Beehive Tree; Honey: 2 Honeycomb in Honey Extractor, 17m; Beeswax: 3 Honeycomb, 38m.

### Core bakery and sugar chain
- Bread: 3 Wheat; Bakery 4m.
- Corn Bread: 2 Corn + 2 Egg; Bakery 25m.
- Cookie: 1 Brown Sugar + 2 Egg + 2 Wheat; Bakery 51m.
- Raspberry Muffin: 1 Egg + 2 Raspberry + 2 Wheat; Bakery 38m.
- Blackberry Muffin: 2 Blackberry + 2 Egg + 1 Wheat; Bakery 38m.
- Blueberry Muffin: 2 Blueberry + 2 Egg + 1 Wheat; Bakery 38m.
- Pizza: 1 Cheese + 1 Tomato + 2 Wheat; Bakery 12m.
- Spicy Pizza: 1 Cheese + 1 Chili Pepper + 1 Tomato + 2 Wheat; Bakery 12m.
- Potato Bread: 1 Butter + 3 Egg + 2 Potato + 1 White Sugar; Bakery 38m.
- Frutti di Mare Pizza: 1 Cheese + 1 Fish Fillet + 1 Lobster Tail + 2 Wheat; Bakery 12m.
- Brown Sugar: 1 Sugarcane; Sugar Mill 17m.
- White Sugar: 2 Sugarcane; Sugar Mill 34m.
- Syrup: 4 Sugarcane; Sugar Mill 1h 16m.

### Jam and fruit products
- Apple Jam: 3 Apple; Jam Maker 5h 6m.
- Raspberry Jam: 3 Raspberry; Jam Maker 5h 57m.
- Blackberry Jam: 3 Blackberry; Jam Maker 6h 48m.
- Cherry Jam: 3 Cherry; Jam Maker 5h 57m.
- Strawberry Jam: 3 Strawberry; Jam Maker 6h 22m.
- Blueberry Chutney: 1 Brown Sugar + 3 Blueberry + 1 Onion + 1 Lemon; Jam Maker 3h 24m.
- Apple Juice: 2 Apple; Juice Press 1h 42m.
- Cherry Juice: 2 Cherry; Juice Press 2h 7m.
- Berry Juice: 1 Blackberry + 1 Raspberry; Juice Press 2h 33m.
- Tomato Juice: 3 Tomato; Juice Press 1h 16m.
- Carrot Juice: 3 Carrot; Juice Press 25m.
- Pineapple Juice: 3 Pineapple; Juice Press 38m.
- Orange Juice: 2 Orange; Juice Press 1h 42m.

### Selected machine recipe chains
- Popcorn: 2 Corn; Popcorn Pot 25m.
- Buttered Popcorn: 1 Butter + 2 Corn; Popcorn Pot 51m.
- Chili Popcorn: 2 Chili Pepper + 2 Corn; Popcorn Pot 1h 42m.
- Pancake: 1 Brown Sugar + 3 Egg; BBQ Grill 25m.
- Bacon and Eggs: 2 Bacon + 4 Egg; BBQ Grill 51m.
- Hamburger: 2 Bacon + 2 Bread; BBQ Grill 1h 42m.
- Carrot Pie: 3 Carrot + 1 Egg + 2 Wheat; Pie Oven 51m.
- Pumpkin Pie: 1 Egg + 3 Pumpkin + 2 Wheat; Pie Oven 1h 42m.
- Apple Pie: 3 Apple + 1 Egg + 1 Syrup + 2 Wheat; Pie Oven 2h 7m.
- Cheesecake: 1 Cheese + 1 Cookie; Cake Oven 3h 24m.
- Chocolate Cake: 1 Butter + 2 Cacao + 1 Brown Sugar; Cake Oven 1h 42m.
- Strawberry Cake: 1 Cream + 2 Strawberry + 3 Wheat + 1 White Sugar; Cake Oven 2h 33m.
- Vanilla Ice Cream: 1 Cream + 1 Milk + 1 White Sugar; Ice Cream Maker 1h 42m.
- Strawberry Ice Cream: 1 Cream + 1 Milk + 3 Strawberry + 1 White Sugar; Ice Cream Maker 3h 24m.
- Chocolate Ice Cream: 1 Cream + 2 Cacao + 1 Milk + 1 White Sugar; Ice Cream Maker 2h 7m.
- Espresso: 3 Coffee Bean + 1 White Sugar; Coffee Kiosk 4m.
- Caffe Latte: 2 Coffee Bean + 1 Milk + 1 White Sugar; Coffee Kiosk 8m.
- Caffe Mocha: 1 Coffee Bean + 1 Cream + 2 Cacao; Coffee Kiosk 12m.
- Tomato Soup: 1 Chili Pepper + 1 Goat Cheese + 1 Tomato Juice + 2 Tomato; Soup Kitchen 1h 16m.
- Asparagus Soup: 3 Asparagus + 2 Cream; Soup Kitchen 51m.
- Soy Sauce: 9 Soybean + 1 Wheat; Sauce Maker 2h 33m.
- Mayonnaise: 4 Egg + 1 Olive Oil; Sauce Maker 12m.
- Olive Oil: 3 Olive; Sauce Maker 38m.
- Fresh Pasta: 1 Egg + 2 Wheat; Pasta Maker 12m.
- Fried Rice: 5 Rice + 5 Egg; Wok Kitchen 51m.
- Lemon Essential Oil: 3 Lemon; Essential Oils Lab 8m.
- Strawberry Candle: 1 Beeswax + 2 Strawberry; Candle Maker 1h 42m.
- Honey Popcorn: 2 Corn + 2 Honey; Popcorn Pot 1h 16m.

### Farm harvesting reference
- Field crops are produced by planting one seed per plot and harvesting the mature crop. The OG goods database lists field timers and XP; the most common examples include Wheat 2m, Corn 5m, Carrot 10m, Soybean 20m, Sugarcane 30m, Rice 45m, Cotton 2h 30m, Tomato 6h, Strawberry 8h.
- Fruit tree/bush timers vary: Apple Tree 16h, Raspberry Bush 18h, Cherry Tree 1d 3h, Blackberry Bush 1d 8h, Blueberry Bush 1d 10h, Cacao Tree 1d 10h, Coffee Bean Bush 1d 1h, Lemon Tree 1d 5h, Orange Tree 1d 7h. Treat these as reference values and inspect the actual tree's remaining harvests/health.
- Trees and bushes can be harvested multiple times before they become exhausted. Their final stage may require a saw or axe to remove. Do not cut down trees/bushes unless the user explicitly asks.

### Agent recipe-planning example: "Produce Apple Jam"
1. Check farm level/unlock and visually locate the Jam Maker.
2. Exact recipe: 3 Apples, one batch; reference timer 5h 6m.
3. Check that 3 apples are in the Silo/Barn as applicable and that a machine queue slot is available. Check the machine desk for finished jars waiting to be collected.
4. If location is unknown, ask the user to point to the Jam Maker; save a confirmed screen landmark, not a stale absolute coordinate.
5. Open the machine and visually confirm Apple Jam plus the ingredient count. If live UI differs from this database, trust live UI and ask before using unexpected ingredients.
6. Drag Apple Jam to an available queue slot; capture a fresh frame and verify it appears in the queue and the timer starts.
7. When finished, collect it; verify it appears in storage and the machine queue/desk state changes.
8. Report only verified progress. Do not claim the jam is ready before the timer finishes.

## Data reliability and update discipline
- OG Dashboard is an unofficial community database, not Supercell. It currently lists 439 goods. Use it as a reference for recipes, machine names, baseline timers, unlock levels and max prices.
- Official Supercell help remains authoritative for interaction rules (queue slots, ready products on machine desk, Barn capacity, recipe ingredient preview, mastery).
- Never auto-sell goods simply because a max price is known. A maximum price is a listing cap, not a guaranteed buyer or completed sale.
- The current screen and the player's own unlocked products are authoritative for availability and live timers.
