# Mikiya Classic — Shabu Rush (design spec)

An Overcooked-style 20-minute co-op mini-game for **Minecraft 1.20.1** that runs on **Fabric, Forge and NeoForge**.
Players are waiters in an all-you-can-eat shabu restaurant. AI villagers are the customers.

This document is the source of truth for every contributor/agent. Keep code consistent with it; if you must deviate, update this file.

---

## 1. Tech stack

| Item | Choice |
|---|---|
| Build | Architectury Loom + Architectury Plugin, Gradle wrapper, Java 17 target |
| Modules | `common` (all game logic), `fabric`, `forge`, `neoforge` (thin entrypoints only) |
| Shared API | **Architectury API** (registries `DeferredRegister`, `EntityRendererRegistry`, `CommandRegistrationEvent`, `TickEvent`, `LifecycleEvent`, `EntityEvent`, `BlockEvent`, `InteractionEvent`) |
| NeoForge 1.20.1 | NeoForge 1.20.1 is `net.neoforged:forge:1.20.1-47.1.x` (a Forge fork). The `neoforge` module builds against it with the Forge platform of Architectury Loom and its own `mods.toml`. |
| Mod id | `mikiya` · package `com.mikiya.shabu` |

**Rule: no loader-specific code outside `fabric/`, `forge/`, `neoforge/`.** Platform modules only call `MikiyaShabu.init()` (common) and `MikiyaShabuClient.init()` (client).

**Avoid custom networking.** GUIs are server-side "chest menus": a `ChestMenu` subclass using vanilla `MenuType.GENERIC_9x3`/`9x6`, filled with icon `ItemStack`s, clicks handled server-side in `clicked(...)`. That renders with the vanilla screen on every loader with no packets. Floating labels use vanilla `Display.TextDisplay` entities, and villager table numbers use the vanilla custom name tag.

## 2. Package layout (`common/src/main/java/com/mikiya/shabu/`)

```
MikiyaShabu.java            init(): registries, events, commands
MikiyaShabuClient.java      client init: entity renderers
registry/  ModBlocks, ModItems, ModBlockEntities, ModEntities, ModCreativeTab, ModSounds(optional)
block/     building + gameplay blocks (see §4)
block/entity/  HotPotBlockEntity, TableBlockEntity, StationBlockEntity, BarBlockEntity
item/      RestaurantDeedItem, MopItem, FoodItem(s)
entity/    CustomerVillager, SeatEntity, ai/ goals
client/    CustomerRenderer, LostMarkerLayer
structure/ RestaurantGenerator, RestaurantLayout, TableInfo
game/      GameManager (per-server singleton), GameSession, CustomerGroup, TableState,
           Order, MenuTier, SoupBase, Satisfaction, Leaderboard, LeaderboardSavedData
menu/      MenuSelectMenu (tier+soup), GameSetupMenu (table count, start/stop/restart)
command/   ShabuCommand
```

## 3. Crafting / building flow

1. Players craft the **building blocks** from vanilla materials (recipes in `data/mikiya/recipes`):
   - `shabu_wall` (black) ← black concrete + coal
   - `cherry_accent` ← cherry planks + red dye
   - `red_seat` ← red wool + any slab
   - `gold_trim` ← gold ingot + black concrete
   - `white_tile` ← white concrete + quartz
   - `iron_hot_pot` ← iron ingots + cauldron
2. **Restaurant Deed** (`restaurant_deed`) is shaped-crafted from all six: wall, cherry, seat, gold, tile, pot (+ center: paper).
3. Right-click the deed on the ground → opens `GameSetupMenu` in "build" mode → choose table count **25–45** (steps of 5, or ±1 buttons) → **Build**. `RestaurantGenerator` builds the restaurant in front of the player (facing direction) and consumes the deed. Building can take a few ticks; spread over ticks if needed (e.g. 4000 blocks/tick).
4. The generated building contains a **Time Clock** block in the Employee Break Room; right-clicking it opens `GameSetupMenu` in "game" mode (start / end early / restart).

## 4. Blocks

Building (decor): `shabu_wall` (black), `cherry_accent`, `gold_trim`, `white_tile`, `red_seat` (stair-like seat), `iron_hot_pot` (block entity, on the middle of each table, steam particles while a group is seated).

Gameplay:
| Block | Purpose |
|---|---|
| `shabu_table` | Table surface, block entity `TableBlockEntity` stores table number. Left-click (attack) or right-click on a table that has an un-ordered seated group → opens `MenuSelectMenu`. Right-click with a food item delivers it. |
| `food_station_<type>` | Kitchen stations, right-click gives 1 item. Types: `raw_beef`, `raw_pork`, `raw_chicken`, `seafood`, `fried_buns`, `sushi`, `soup`, `utensils`, plus `veggie_crate`, `drink_crate` (restock items). |
| `veggie_bar`, `drink_bar` | `BarBlockEntity` with stock 0–100. Customers consume; right-click with crate to restock (+50). |
| `restroom_marker` | Customer destination (invisible-ish floor marker in restroom). |
| `entrance_marker` | Group spawn point. |
| `break_room_marker` | Defines break room (area bounds stored in layout; marker is decor). |
| `time_clock` | Opens game menu. |
| `spill` | Thin (1px) layer, slippery (friction 0.98), breaks instantly. Customers walking on it have +25% chance to spill. |
| `mess_obstacle` | Full-height obstruction (dropped tray/chair pile), takes ~1 s to break by hand, instant with `mop`. |
| `dirty_dishes` | Placed on table when a group leaves; break all of them to clean the table. |

Breaking spill/obstacle/dirty_dishes during a game is credited to the player (Leaderboard: messes cleaned). These blocks drop nothing. All restaurant blocks are unbreakable (`-1` hardness) **except** the mess blocks, so the structure can't be griefed mid-game; deconstruction via `/shabu demolish`.

## 5. Items

Food (deliverables): `raw_beef_plate`, `raw_pork_plate`, `raw_chicken_plate`, `seafood_plate`, `fried_buns`, `sushi_plate`, `soup_refill`, `utensils`. Restock: `veggie_crate`, `drink_crate`. Tools: `mop` (instant-clean messes), `restaurant_deed`. Each item stacks to 16 (deliverables) for one-at-a-time realism? → stack to 4.

## 6. Restaurant layout (`RestaurantGenerator`)

- Footprint scales with table count. Tables on a grid of cells; **each cell 7 (x) × 6 (z)**: table is 3 blocks long (`shabu_table`, `shabu_table`+`iron_hot_pot` on top of middle, `shabu_table`) with seats on both long sides (3+3 = 6 seats; tables needing only 4 seats use 2+2 — decide per table randomly 4–6 seats, all tables physically have 6 seat positions but only N are active `red_seat`s; the others are absent).
- Tables never touch: at least 1 air aisle between cell contents. Short **partition walls** (black wall with cherry/gold/white accents, 2–3 high) between alternating rows/columns so you can't see every table at once; booth-like layout with aisles connected (guarantee pathfinding connectivity — every table reachable from the entrance and kitchen).
- Zones: **Dining hall** (tables) · **Entrance** (front, with `entrance_marker`) · **Kitchen** (back, all food stations) · **Employee Break Room** (back, next to kitchen, with `time_clock`, bounded box) · **Restrooms** (side, `restroom_marker`s) · **Veggie bar** and **Drink bar** (in dining hall, middle).
- Palette: black `shabu_wall` walls, cherry accents (cherry planks/leaves/`cherry_accent`), red seats, gold trim strips, white tile floor, lantern lighting, roof. Floor white tile with gold border.
- Table numbers: `TableBlockEntity.number`; a `TextDisplay` "Table N" floats above each table (tagged `mikiya_label` + table id so it can be updated/removed).
- `RestaurantLayout` (saved in `GameManager` SavedData): origin, facing, bounding box, `List<TableInfo>` (number, table block positions, pot pos, seat positions + their facing, label entity UUID), entrance pos, kitchen bounds, break room AABB, restroom positions, veggie/drink bar positions, time clock pos. One restaurant per world is enough (multiple optional).

## 7. Customers (`CustomerVillager`)

- Custom `PathfinderMob` entity rendered with the vanilla villager model/texture (random villager profession texture for variety). Not tradeable, invulnerable to damage (attacks are intercepted as "hits"), persistent, no despawn.
- Synced data: `tableNumber` (int), `lost` (bool), `upset` (bool), `state` enum.
- Name tag: custom name `"Table N"` always visible (like a player username). Upset villagers show the name in red.
- **Lost marker**: a *tiny* physical marker rendered by `LostMarkerLayer` only when `lost == true` — e.g. a 1×1-pixel red/blue cube on the back of the villager's robe near the belt. Small and hard to spot, but visible.
- States: `ARRIVING` → `WALKING_TO_TABLE` | `LOST_WANDERING` → `ESCORTED` (following the player who hit it) → `SEATED` → `ON_ERRAND(destination: RESTROOM | VEGGIE_BAR | DRINK_BAR)` → `RETURNING` → `SEATED` → … → `LEAVING` (walk to entrance, discard).
- On arrival each villager rolls `LOST_CHANCE = 0.25`: lost villagers wander randomly inside the restaurant instead of going to their table.
- **Hit (player attack)** on a villager:
  - If `lost`: becomes `ESCORTED`, follows that player (stays within ~2 blocks, teleports if >16 away). Player then **hits (attacks) or right-clicks an empty `red_seat` of the villager's table** → villager sits. Wrong table → actionbar "That's not table N!". Ushering time (arrival → seated) recorded for the player (Leaderboard: fastest usher).
  - If **not** lost: villager becomes `upset` (table tip −15% each, villager mess chance ×2), angry particles, chat/actionbar message.
- Seated villagers ride an invisible `SeatEntity` at the seat block.
- While the group is seated and ordered, every 20–40 s each villager may (30%) get up on an **errand** to restroom / veggie bar / drink bar, then return. Veggie/drink bar visits consume 10 stock; empty bar → unhappy (satisfaction −).
- **Spills**: when a villager starts an errand walk, it rolls `SPILL_CHANCE = 0.35` (×2 if upset, +0.25 if it walks over an existing spill) to drop a mess at a random point along its path: 70% `spill` (slippery), 30% `mess_obstacle` (blocks aisle). Only place in air above floor inside the dining area; never block doorways permanently (obstacle must be breakable).
- Messes that stay uncleaned reduce satisfaction of every group whose table is within 10 blocks (per second penalty).

## 8. Groups, orders and tables

- `CustomerGroup`: id, table number, members (UUIDs), size 4–6 (≤ table seats), `desiredTier`, `desiredSoup`, `chosenTier`, `chosenSoup`, `seatedAt` tick, `stayTicks = 4 min (4800 ticks)` counted from when **all** members are first seated, satisfaction accumulator, active orders.
- **Arrival**: when a table is `CLEAN` and empty, after a 5–15 s delay spawn a new group at the entrance targeting it. At game start all tables are clean, so groups arrive staggered (e.g. one group every 3–6 s until full).
- **First seating → order**: once ≥1 member is seated, the table shows a floating "📋 Ready to order" label. A player hits/right-clicks the table → `MenuSelectMenu`: row of tiers **Silver / Gold / Diamond**, row of soups **Sukiyaki / House / Spicy Miso / Tom Yum / Tomato**, and Confirm. The group's wish is shown in the menu title/tooltip line ("Group wants: Gold + Tom Yum") — the players just need to select it correctly; wrong selection = −20% tip. Order taken → pots start steaming.
- **Food orders**: every 25–50 s a seated group requests 1–3 items from its tier's menu:
  - Silver: pork, chicken, fried buns, soup refill, utensils
  - Gold: + beef, seafood
  - Diamond: + sushi (and higher base tip)
  Requests shown on the table label (e.g. "Table 7 · Beef ×1 · Sushi ×2"). Player right-clicks table with the item → fulfilled; delivery time = now − requested; recorded per player (Leaderboard: fastest food run). Requests not filled within 60 s → satisfaction penalty.
- **Leaving**: after stay time, group goes `LEAVING`, members walk to entrance and despawn; table becomes `DIRTY`: place 2–4 `dirty_dishes` blocks on the table tops; label "🧽 Needs cleaning". When all dirty dishes broken → `CLEAN` → next group queued.
- **Tip** (per group, on leave): `base(tier) × size × clamp(satisfaction, 0, 1.5)` where base Silver 10, Gold 15, Diamond 25 coins. Satisfaction starts at 1.0, modified by: correct menu (+0.1)/wrong (−0.2); each order on time (+0.05)/late (−0.1); each upset villager (−0.15); empty bar visit (−0.1); nearby messes (−0.01/s per mess); fast seating (+0.05). Tip is credited to the players who served the table (took the order or delivered food or ushered), split evenly; Leaderboard: tips per table served = total tips / tables served.

## 9. Game session (`GameManager` / `GameSession`)

- One active session per server (per restaurant). Duration **20 min (24000 ticks)**. Boss bar shows remaining time + total tips.
- **Start** (from Time Clock menu or `/shabu start [tables]`): all participating players must be **inside the break room AABB**; participants = players in the break room at start. If the issuer isn't in the break room → error. Table count is fixed when building, start uses the built tables.
- **End early**: `/shabu stop` or menu → ends now, shows results. **Restart**: `/shabu restart` → stop, clean all messes/customers/dishes, reset tables, start again with players currently in break room.
- On end: despawn customers, remove messes & dishes, reset labels, print final leaderboard to participants, save to `LeaderboardSavedData` (all-time best per category).
- Sidebar scoreboard (vanilla `Scoreboard` objective) live during game: tips per player.
- **Leaderboard categories**: Most messes cleaned · Fastest usher (avg seconds per ushered villager) · Fastest food runner (avg seconds per delivery) · Most tips per table served. `/shabu leaderboard` prints current/last game + all-time records.
- Multiplayer-safe: all logic runs server-side on the server tick; nothing client-authoritative. Works in single-player (integrated server).

## 10. Commands (`/shabu`, op level 2 for build/demolish, 0 for leaderboard)

`start [tables]` · `stop` · `restart` · `leaderboard` · `build <tables>` (dev convenience, builds at player) · `demolish` · `status`

## 11. Assets

`assets/mikiya/` blockstates, models, textures (16×16 PNGs, generated programmatically is fine), `lang/en_us.json`. Customer uses vanilla villager textures. Data: recipes, loot tables (decor blocks drop themselves), block tags (`minecraft:mineable/...`).

## 12. Implementation notes (phase 3 deviations / details)

- `TableState`: `CLEAN -> WAITING_FOR_GROUP -> SEATING -> READY_TO_ORDER -> DINING -> DIRTY -> CLEAN`. A group is spawned instantly (WAITING_FOR_GROUP is transient).
- Arrivals: global stagger 3-6 s between groups; a table that became clean waits 5-15 s. All tunables are in `game/GameTuning`.
- The first food request comes 5-15 s after the order is taken, then every 25-50 s. Outstanding requests are capped at 6 units.
- Stay time starts when every member has been seated; if someone is still unseated 60 s after spawning the timer starts anyway with a -0.5 satisfaction penalty.
- Only participants (players in the break room at start) can interact with tables and earn credit. A tip is only split among players who served the table; tables nobody served count as "missed".
- Sessions do not survive server restarts: on server start leftover customers, messes and the `mikiya_tips` objective are cleaned (only in loaded chunks; remaining mess blocks are removed at the next game start/end).
- `/shabu start [tables]` ignores the argument (tables are fixed at build time) and only prints a note when it differs.
- `/shabu build <tables> <pos> <facing>` is the console variant of `/shabu build <tables>`.
- Group members whose entity is missing for 15 s (while the table's chunk is loaded) are dropped from the group; a group with no members left is abandoned (SEATING/READY_TO_ORDER) or leaves normally (DINING), so tables never wait for vanished customers.
- Mess clean credit is verified one tick after `BlockEvent.BREAK` (the event is cancelable) and each tracked mess is credited once.
- `/shabu selftest [tables] [durationSeconds]` is a developer tool (game/SelfTest.java): a participant-less debug session with bot automation and `[selftest]` logging; see README.

---

## 13. v2 — "Overcooked, but Front of House"

Goal: turn the restaurant into a frantic, co-op, Overcooked-style shift where the players are **front-of-house staff** (host, server, runner, busser). The kitchen is run by NPC chefs behind the pass and is never controlled by players. Everything in §1–§12 still applies unless it is overridden here.

### 13.1 Core loop (replaces "grab anything from infinite food stations")
1. **Host stand**: groups arrive and **queue at the Host Stand** (a `host_stand` block near the entrance) with a patience meter. A player hits/right-clicks the host stand → a chest menu lists the queue (group size, tier badge for VIP) and the free CLEAN tables that have enough seats. The player picks a group and a table, and the group walks there. Picking a table too small is impossible; seating fast gives a bonus. If queue patience runs out, the group walks out (missed table, combo reset). The existing "lost villager" mechanic stays: lost members break off on the way.
2. **Take the order** at the table (existing tier + soup menu). This prints an **order ticket**.
3. **Ring it in at the POS** (`pos_terminal` block, 1–2 in the dining hall): the player who took the order carries an `order_slip` item (named "Table N · Gold · Tom Yum"). Using it on a POS sends it to the kitchen. Until it is rung in, the kitchen does nothing for that table.
4. **Kitchen (NPC, automatic)**: each rung-in request is cooked for a few seconds per item (`GameTuning.COOK_TICKS_*`). Cooking needs a **clean plate** from the plate stack. If there are none, the kitchen stalls and the pass shows "NO CLEAN PLATES!".
5. **Pass / "Order up!"**: finished dishes appear on the **Pass** (`pass_counter` blocks along the kitchen window) as plated items tagged for a table, e.g. `plated_dish` with NBT `{table:7, item:"raw_beef_plate"}` named "Table 7 · Beef". They are shown on the counter (BlockEntityRenderer) with a bell "ding". A player picks up a plate by right-clicking the counter.
6. **Run it**: deliver to the right table (right-click the table or pot). The wrong table gets an actionbar error and the plate is kept.
7. **Soup refills, utensils and drinks** are self-serve items from the side station (the existing food stations for `soup_refill` and `utensils`, plus the bars). They are requested like any other item, but don't need the kitchen.
8. **Bussing (dish loop)**: when a group leaves, the dirty dishes on the table must be **picked up** (breaking/hitting a dirty_dishes block gives a `dirty_plate_stack` item instead of destroying it) and **dropped at the Dish Return** (`dish_return` block by the kitchen). Returned plates are washed by the NPC kitchen after a delay and refill the clean plate stack. The table becomes CLEAN once its dishes are gone. Plates are a finite resource (e.g. 6 × tables at start), so a backlog of dirty tables starves the kitchen.

### 13.2 Overcooked-style constraints
- **Hands are full**: a player can carry at most **2** plated dishes / dirty plate stacks at once (counted across the inventory). A **serving tray** (`serving_tray` item, kept in the offhand, from a tray rack in the kitchen) raises that to **4**, but it slows walking slightly (−10% speed attribute modifier while held). Pickups past the limit are refused with the actionbar message "Your hands are full!". Gameplay items can't be stored in chests (no hoarding): plated dishes despawn from containers and are dropped if the player leaves the restaurant bounds.
- **Service counters** (`service_counter` blocks, plenty around the dining hall and the pass): right-click puts the held gameplay item on the counter (1 item, rendered on top), and right-click with an empty hand picks it up. This enables Overcooked-style hand-offs between teammates. Plain dropping with Q also works, but dropped plates "break" after 10 s (they become a mess and the dish counts as lost).
- **Order tickets with patience**: every outstanding request (order taking, ring-in, each food request, cleaning) has a patience timer. Tickets are shown on a **ticket rail HUD** at the top of the screen (client overlay): table number, item icons, and a timer bar going green → yellow → red, with a shake when nearly expired. The table label and the villagers' name tags also show a small patience bar.
- **Tip combo** (as in Overcooked): consecutive on-time deliveries raise a team **combo multiplier ×1 → ×2 → ×3 → ×4** (every 3 on-time deliveries). A late or expired ticket, a walk-out, or an upset hit resets it. Tips are multiplied by the current combo when a group pays. The combo is shown on the HUD.
- **Star rating**: at the end of the shift the team gets **1–3 stars** (plus a hidden 4th) from total tips against thresholds scaled by table count and player count. It's shown with a big title, fireworks for 3 stars, and stored per restaurant + shift as the best stars and score.

### 13.3 Shifts (difficulty presets, chosen at the Time Clock)
| Shift | Arrival rate | Patience | Events |
|---|---|---|---|
| **Lunch** (easy) | slow | long | none |
| **Dinner Rush** (normal, default) | medium | normal | 1–2 rush waves |
| **Weekend Madness** (hard) | fast | short | rush waves, VIP tables, birthday table, health inspector, spill storms |

Every shift is 20 minutes (configurable for selftest).

### 13.4 Chaos events (announced with a title and a sound)
- **Rush Hour!** — 3–5 groups arrive at the host stand within 20 s.
- **VIP table** — a Diamond group with a gold name tag, short patience, and a 2× tip.
- **Birthday!** — the table requests a `birthday_cake` from the pass (the kitchen bakes it 20 s after ring-in) and the server must deliver it within 60 s; delivering it plays music and gives a big tip bonus.
- **Health inspector** — a special villager (no table, clipboard name tag "Inspector") walks the dining hall for 60 s. Every uncleaned mess within 6 blocks of him costs a large team penalty, and a clean pass at the end gives a bonus.
- **Spill storm** — for 30 s every errand walk has a 70% mess chance.

### 13.5 HUD and networking
- Use Architectury `NetworkManager` S2C packets (`net/` package): `TicketRailPacket` (list of tickets: id, table, kind, item ids, remaining/total ticks, flags), `ShiftStatusPacket` (time left, combo, tips, star thresholds, clean plates left, queue length), and `EventBannerPacket`. Send them to participants each second, and immediately on change.
- Client overlay via Architectury `ClientGuiEvent.RENDER_HUD`: a ticket rail across the top (up to 8 cards, most urgent first), with combo/tips/plates/queue in the top-right and the clock. Keep it readable at GUI scale 2–4.
- The boss bar is removed (the HUD has the clock). The sidebar scoreboard stays.

### 13.6 Leaderboard additions
Existing categories, plus: **Most dishes run** (deliveries), **Most tables seated** (host), **Most plates bussed**, and the team's **best stars per shift**.

### 13.7 Layout changes (`RestaurantGenerator`)
- Add a host stand at the entrance with a 2-block-wide queue lane in front of it.
- Add 1–2 POS terminals in the dining hall.
- The kitchen window becomes a run of `pass_counter`s (the players' side faces the dining hall) with the NPC chef area behind it. Players cannot enter the cooking area: there is a counter barrier, but the break room is still reachable through a staff corridor.
- Add a dish return window next to the pass, a tray rack, the side station (soup refill and utensils), and service counters scattered along the aisles (≥1 per 4 tables).
- NPC chefs: 2–4 non-interactive `ChefVillager` entities (villager model with a white overlay/hat tint) shuffle behind the pass for flavour (simple wander in the cook area).

---

## 14. v2 part A implementation notes (server-side front-of-house loop)

- **Queue**: `HostQueue` (slots from `RestaurantLayout.queueSlots()`), parties spawn as `CustomerState.QUEUED` villagers ("Waiting for a table"); `GameSession.hostSeat` assigns table + `walkToTable` (lost roll happens here). Arrival spacing is fast while clean tables exceed the queue length, slow otherwise (`GameTuning.ARRIVAL_*`, scalable with `setArrivalRateScale`). Queue patience `QUEUE_PATIENCE_TICKS`; expiry = walk-out (`onGroupWalkedOut` hook, `groupsWalkedOut()`).
- **Order pipeline**: `confirmOrder` -> `order_slip` -> `handlePosUse` -> `ringIn` (sets `CustomerGroup.isRungIn`, only then requests are generated). Kitchen-made requests are queued in `KitchenRuntime` (`FoodMenu.isKitchenMade`), self-serve ones (`soup_refill`, `utensils`) are fetched from the side station. `GameSession.requestSpecial(table, item, count)` lets events (birthday cake) add a request.
- **Plates**: pool = `PLATES_PER_TABLE x tables`; a plate is taken when a dish starts cooking and counted on the table (`TableRuntime.platesUsed`); when the group leaves, the used plates are shared out over the table's dirty-dish blocks (`dishPlates`) and come back through dirty plate stacks -> dish return -> `WASH_TICKS` -> pool.
- **Tickets**: `GameSession.activeTickets()` derives `Ticket`s (SEAT_GROUP, TAKE_ORDER, RING_IN, FOOD, CLEAN_TABLE) from live state. Other public accessors: `hostQueue()`, `kitchen()`, `queueLength()`, `cleanPlates()`, `groupsQueued/SeatedByHost/WalkedOut()`, `slipsRungIn()`, `deliveries()`, `platesBussed()`, `platesLost()`, `dishesLost()`.
- **Carry rules**: `CarryRules` (limit 2 / 4 with tray in the offhand, -10 % speed modifier, `PICKUP_ITEM_PRE`), dropped service items break after `DROPPED_DISH_BREAK_TICKS`, leaving the restaurant bounds destroys carried dishes, game end clears inventories, counters and floor items. Service items in chests are not removed (harmless).
- **Layout**: pass counters sit in a 1-high window of the kitchen divider (players cannot enter the cooking area); tray rack, dish return and side station are on the same divider; the break room is entered through a staff corridor straight from the dining hall; host stand + queue lane in the foyer; POS terminals and service counters on aisle junctions (>= 1 per 4 tables). `RestaurantBlueprint.verifyReachability` checks all of it.

---

## 14b. v2 integration notes (shifts, combo, stars, events, HUD)

- **Shifts** (`ShiftType`): chosen in the Time Clock menu (slots 11/13/15, remembered in `GameManager.selectedShift`), `/shabu start [lunch|dinner|weekend]`, `/shabu selftest [tables] [seconds] [shift]`. Arrival spacing = base spacing x `ShiftType.arrivalScale()` (90 ticks / shift average: Lunch 0.41, Dinner 0.60, Weekend 1.0, via `setArrivalRateScale`); `GameSession.patience(base)` multiplies the queue, order, ring-in, food (on-time) and clean patience by `patienceMultiplier` (1.5 / 1.0 / 0.7).
- **Combo**: `ComboTracker` in the session. On-time delivery -> `onTime()` (actionbar "Combo xN!" on a step); late food ticket (marked late), queue walk-out, upset hit, missed birthday -> `breakCombo()` ("Combo lost!"). Group tip = `satisfaction tip x (VIP ? 2 : 1) x combo multiplier` at the moment the group leaves.
- **Stars**: `StarRating.stars(totalTips, tables, max(1, participants), shift)` at the end; title, fireworks (>= 3 stars, not for early ends), per-shift best stars and score in `LeaderboardSavedData` (`best_stars_<shift>`, `best_score_<shift>`), `/shabu leaderboard` prints them.
- **Star calibration** (self-test bot, 25 tables, 1 player, full 1200 s runs, combo mostly x4 because the bot never fails): total tips per table Lunch 536, Dinner Rush 738, Weekend Madness 860; the same runs without the combo are about 140 / 203 / 218 per table. `tipsPerTable` = measured / 0.95 (Lunch 565, Dinner 780, Weekend 900), shift multiplier 1.0, thresholds 25 % / 50 % / 80 % / 110 % of `tipsPerTable x tables x (1 + 0.15 (players - 1))`. So the perfect bot gets 3 stars; a perfect team that never builds a combo gets about 1 star; a sloppy team (60-70 % of the tables, combo around x2) lands on 1 star; 2 stars needs a good combo and few walk-outs. (The v1 estimate of 60-110 tips per table was off by a factor of 8-10 because it ignored the combo and group size.)
- **Mess penalty rebalance** (found by the calibration): the v1 penalty of -0.01 per second per mess within 10 blocks made a full 4 minute stay worth nothing (median satisfaction -3 for the bot, 8 tips in a whole 20 minute shift). It is now -0.0025 per second per mess, capped at -0.6 per group (`GameTuning.MESS_PENALTY_CAP`), and multiplied by `STAY_TICKS / stayTicks` in short games so a scaled self-test hurts as much per stay as a full game. The self-test bot now breaks messes after 5 s.
- **Events** (`ShiftEvents`): scheduled once as fractions of the game length (so a 180 s self-test fires the same events). Dinner: 1-2 rush waves; Weekend: 2-4 rush waves, 2 VIPs, birthday (x2 in games >= 300 s), 1 inspector, 1-2 storms. Events that cannot start (full queue, no suitable dining table) retry for 30 s, then count as skipped. Rush: 3-5 `spawnGroupNow()` within 20 s. VIP: Diamond group, half queue patience, gold name tag "VIP - Table N" (`CustomerVillager.setVip`), tip x2. Birthday: a rung-in table with enough stay left gets a `birthday_cake` request (kitchen 20 s); delivered within `patience(60 s)` -> +60 tips, note-block melody and particles; missed or group gone -> -30 tips, combo reset, satisfaction -0.15. Inspector: a `ChefVillager` with the inspector flag (no chef coat, "Inspector" name tag, work area = dining area) for 60 s; each tracked mess within 6 blocks, once per mess: -10 team tips and -0.1 satisfaction for tables within 8 blocks; a pass with no finding gives +50. Spill storm: 30 s, `CustomerHooks.Listener.messChanceMultiplier` returns 2.0 (errand mess chance 0.35 -> 0.7). Birthday, inspector and storm also appear as EVENT cards on the ticket rail. All events are announced with `GameSession.announce` (HUD banner + sound).
- **HUD wiring**: `GameSession.sendHud` sends the ticket rail and `ShiftStatusData` to participants every second and whenever the ticket set / combo / tips change (checked every 5 ticks); `sendClear` at the end. Table labels carry a 5 segment patience bar of the most urgent ticket plus "Cooking..." (`KitchenRuntime.isCookingFor`) / "On the pass!". The HUD itself is client-only and could not be exercised by the headless self-test.
- **Chefs**: 2-4 `ChefVillager`s spawn in `layout.kitchen()` when the session is created, smoke while `kitchen.pendingDishes() > 0`, and are discarded on cleanup and by the stray sweeps (`GameManager.discardStrayChefs`).
- **Forge client safety**: Architectury 9.2.14 `BlockEntityRendererRegistry.register` on Forge simply calls vanilla `BlockEntityRenderers.register(type, provider)` (a static map read when the block entity renderer dispatcher is built on the first resource reload), so calling it from `FMLClientSetupEvent.enqueueWork` is early enough and needs no `EntityRenderersEvent.RegisterRenderers` listener. Client classes are only reached through `MikiyaShabuClient` / `ShabuHud`, which the common `init()` never touches; all dedicated server self-tests ran on all three loaders.
- **Self-test**: logs `SHIFT` (stars, tips, tips without combo, combo max, thresholds), `EVENTS` counters and `EVENT` lines; `END-CHECK` also counts remaining chefs and inspectors. About half of the messes near the inspector are cleaned at once, the rest at the normal bot pace, so both inspector outcomes occur.
- Star thresholds are for full 20 minute shifts: a scaled self-test (e.g. `shabu selftest 35 300 dinner`, 308 tips per table) reports a low star count by design; only the tips-per-table numbers of full-length runs were used for calibration.


## 15. v3 audio/UI

- **Sounds**: `tools/generate_sounds.py` synthesizes every effect (additive partials, ADSR, filtered noise, Schroeder reverb, peak -3 dBFS, fades; the ambience loop is a seamless 12 s crossfade at -14 dBFS) and writes `sounds/*.ogg` plus `sounds.json` (the `EVENTS` table is also imported by `generate_data.py` for the `subtitles.mikiya.*` lang keys). `registry/ModSounds` registers one `SoundEvent` per sounds.json event (variation events such as `plate_pickup`, `check_paid`, `tip` list several files). `Sfx.event(cue)` resolves `Cue.X` to `mikiya:x` by lower-casing the name (so new cues need an enum entry, a sounds.json event and a `ModSounds` entry); the vanilla mapping is only a fallback. Added cues (end of the enum): `UI_CLICK`, `UI_ERROR`, `TENSION_PULSE`. Positional `Sfx.play` uses `SoundSource.BLOCKS`; `playTo` uses PLAYERS for tick/beep/UI cues and MASTER for announcements (`Sfx.uiSource`).
- **Mid-shift star stings are played by the client** (`HudState.setStatus` when a threshold is crossed); the server must not also send `STAR_*` during the shift. The results screen plays `STAR_1/2/3` itself.
- **Packets** (S2C, `ShabuNetwork`): `table_map` (`TableMapData`: restaurant bounds, table number to pot position, kinds HOST/POS/PASS/DISH_RETURN/TRAY_RACK/STATION/VEGGIE_BAR/DRINK_BAR/ENTRANCE) sent at "GO" by `ShabuNetwork.sendTableMap(session)` and re-sent to any participant that has not received it with their next status packet (rejoin); `shift_results` (`ShiftResultsData`: shift, stars, tips, 4 thresholds, tables served/missed, walk-outs, best combo, new-record flag, previous best stars, per-player rows, awards) built by `ShiftResultsBuilder` from the session's public getters and sent by `GameSession.sendResultsToParticipants()` (called last in `finish`). The previous best stars are snapshotted in `sendTableMap` (the leaderboard record is already overwritten when the results are built).
- **Client** (`client/`): `hud/HudState` (all animation state: card anims by ticket id, leaving cards, tip counter and popups, combo gain/loss + shards, star pops, banner queue, table map), `hud/ShabuHud` (rendering and receivers), `hud/HudLayout` (pure layout math with a self-check `main`: GUI scales 1-4, min 427x240; rail never overlaps the panel, hint sits at `h-86` above the action bar and held-item tooltip), `hud/HintLine` (held item NBT -> text, target, distance, arrow), `audio/ClientAudio` (ambience instance with fades, tension pulse, UI stings), `screen/ResultsScreen`. All client classes are only reached from `MikiyaShabuClient`; the common/server code never references them (grep-checked).
- **Menus**: `MenuIcons` builds colored non-italic names/lore, a black glass background, patience bars; clicks play `UI_CLICK` (select), `POS_BEEP` (confirm) or `UI_ERROR` (invalid) to the clicking player only. The click-resync safety is unchanged.
- **Not done / ideas**: sounds were verified numerically (peak, length, build) but not listened to; the HUD could not be exercised in a live client in this environment.
