# Mikiya Classic: Shabu Rush

An Overcooked-style 20-minute co-op mini-game for **Minecraft 1.20.1** (Fabric, Forge, NeoForge).
Players are waiters in an all-you-can-eat shabu restaurant; AI villagers are the customers.
See [DESIGN.md](DESIGN.md) for the full spec.

## Modules

| Module | Purpose |
|---|---|
| `common` | All game code, registries (Architectury `DeferredRegister`), assets and data |
| `fabric` | Fabric entrypoints (`fabric.mod.json`) |
| `forge` | Forge entrypoint (`@Mod`, `META-INF/mods.toml`) |
| `neoforge` | NeoForge 1.20.1 (`net.neoforged:forge`) built with Loom's Forge platform; reuses the `forge` Java source and has its own `mods.toml` |

Versions: Minecraft 1.20.1 (Mojang mappings), Architectury API 9.2.14, Fabric Loader 0.15.11, Fabric API 0.92.2+1.20.1, Forge 47.3.0, NeoForge 1.20.1-47.1.106, Gradle 8.8, Architectury Loom 1.6, Java 17 target (JDK 17+ to build).

## Build

```
./gradlew build
```

Jars (remapped, ready to use):

| Loader | Jar |
|---|---|
| Fabric | `fabric/build/libs/mikiya-1.0.0.jar` |
| Forge | `forge/build/libs/mikiya-1.0.0.jar` |
| NeoForge 1.20.1 | `neoforge/build/libs/mikiya-1.0.0.jar` |

(Ignore the `*-dev-shadow.jar` and `*-sources.jar` files.) All loaders also need Architectury API 9.2.x; Fabric additionally needs Fabric API.

## Regenerating assets

Textures, models, blockstates, lang, recipes, loot tables and tags are generated (stdlib-only Python) and committed:

```
python3 tools/generate_textures.py
python3 tools/generate_data.py
python3 tools/generate_sounds.py   # needs ffmpeg with libvorbis; writes assets/mikiya/sounds/*.ogg + sounds.json
```

## How to play

1. **Craft** the six building blocks (shabu wall, cherry accent, red seat, gold trim, white tile, iron hot pot) and combine them with paper into a **Restaurant Deed**.
2. **Build:** right-click the deed on the ground, choose 25-45 tables and press *Build here* (ops can also use `/shabu build <tables>`).
3. **Gather** all players in the **Employee Break Room** and right-click the **Time Clock**, pick a **shift** (Lunch, Dinner Rush, Weekend Madness; Dinner Rush is the default) and press *Start* (or run `/shabu start [lunch|dinner|weekend]`). Everyone standing in the break room at that moment is a participant; the table count is fixed at build time.
4. After a 3-2-1 countdown the 20-minute shift begins. The HUD shows the clock, tips, combo, star progress, clean plates and queue length; a sidebar shows tips per player.

### Shifts, combo, stars, events and the HUD

| Shift | Arrivals | Patience | Events |
|---|---|---|---|
| **Lunch** | slow | x1.5 | none |
| **Dinner Rush** | medium | x1.0 | 1-2 rush waves |
| **Weekend Madness** | fast | x0.7 | 2-4 rush waves, VIP parties, birthdays, a health inspector, spill storms |

* **HUD:** a **ticket rail** across the top shows the most urgent jobs (seat a party, take an order, ring it in, a food request, bus a table, plus event cards) as cards with a patience bar that goes green, yellow, red and shakes before it runs out. The top-right panel has the clock, team tips ("you" = your own share), the **combo**, the star progress bar with its three thresholds, clean plates and the queue length. Event banners appear in the middle of the screen. Every table label also shows a small patience bar (five segments) for its most urgent job and a status line ("Cooking..." while the NPC kitchen works on it, "On the pass!" when a dish is ready to be picked up).
* **Combo:** every 3 consecutive on-time deliveries raise the team multiplier (x1, x2, x3, x4). A late food request, a party that walks out of the queue, bumping a customer that was not lost, or a missed event resets it ("Combo lost!"). When a group pays, its tip is multiplied by the current combo.
* **Stars:** at the end of the shift the team tips are compared with thresholds that scale with tables, players and shift. You get 0-3 stars (a hidden 4th for a better-than-perfect shift; a flawless 20 minute run of the automatic test bot is worth 3), a big title, fireworks over the break room for 3 stars or more, and the best stars and score per shift are saved per world (`/shabu leaderboard`).
* **Events** (announced with a banner and a sound):
  * **Rush Hour:** 3-5 parties arrive within 20 seconds.
  * **VIP:** a Diamond party with a gold "VIP" name tag, half the queue patience and a double tip.
  * **Birthday:** a table asks for a **birthday cake** (the NPC kitchen needs 20 s); deliver it from the pass in time for a bonus, a melody and particles, or lose tips and your combo.
  * **Health inspector:** an "Inspector" walks the dining hall for 60 s. Every mess within 6 blocks of him costs the team tips and upsets nearby tables; a clean pass earns a bonus.
  * **Spill storm:** for 30 s every errand walk drops a mess twice as often (70 %).
* **Chefs:** 2-4 NPC chefs (villagers in a chef coat) shuffle around the kitchen and smoke while there are dishes to cook.

During the shift you are **front-of-house staff** (host, server, runner, busser); the kitchen is run by NPC chefs behind the pass:

1. **Host:** parties arrive and **queue at the Host Stand** by the entrance (they walk out when their patience runs out). Right-click (or hit) the **host stand**: pick a waiting party on the left, a free clean table with enough seats on the right, and press *Seat group*. The party walks to the table; about one in four members arrives *lost* (a tiny red marker on the robe): **hit** a lost villager to make it follow you, then **hit or right-click an empty red seat** of its table. Hitting a customer that is *not* lost makes the table upset.
2. **Take the order:** when the label says "Ready to order!", hit or right-click the table (or its pot), pick the tier and soup the group wants and press Confirm. You get an **order slip** (named "Table N - Gold - Tom Yum"; it drops at your feet if your inventory is full).
3. **Ring it in:** right-click a **POS terminal** with the slip. Until then the kitchen does nothing for that table and the group orders no food.
4. **Kitchen and pass:** the NPC kitchen cooks each requested dish (a few seconds each, birthday cakes longer). Every dish needs a **clean plate** from the plate pool (6 x tables at the start); with none left the kitchen stalls ("NO CLEAN PLATES!"). Finished dishes appear as a **plated dish** on the **pass counters** along the kitchen window (bell sound + "Order up! Table N"). Right-click a pass counter to take a dish; the kitchen waits when every pass counter is full.
5. **Run it:** right-click the **right table** (or its pot) with the plated dish. A wrong table keeps the dish and shows an error. **Soup refills and utensils** are self-serve: take them from the **side station** (food stations next to the pass) and deliver them as they are.
6. **Bussing:** when a group leaves, its dirty dishes sit on the table. **Hit/break a dirty dishes block** to pick it up as a **dirty plate stack** (refused if your hands are full), then right-click the **dish return** with it. After a wash delay the plates return to the clean pool. The table is free again once its dishes are gone. A backlog of dirty tables starves the kitchen!
7. **Hands are full:** you can carry **2** service items (plated dishes + dirty plate stacks, counted over the whole inventory), or **4** with a **serving tray** (from the **tray rack**, kept in the **offhand**; it slows you by 10 %). Use **service counters** (right-click with an item to put it down, empty hand to pick it up) to hand things off between teammates. Dropped dishes break after 10 s (a spill appears and the dish is lost), carrying dishes out of the restaurant destroys them, and everything is removed from your inventory when the game ends. (Dishes put into chests are harmless and simply left there.)
8. **Clean:** spills, obstacles and dirty dishes are mess blocks. **Break them** (a mop makes it instant).
9. **Restock:** customers visit the restroom, veggie bar and drink bar. Right-click a bar with the matching crate (from the side station) to restock +50; empty bars upset customers.
10. **Tips:** when a group leaves you earn `base x group size x satisfaction` coins (Silver 10 / Gold 15 / Diamond 25), split among the players who served the table (seated it, took the order, rang it in, delivered food or ushered). Seating a party quickly, ringing orders in fast and on-time deliveries raise satisfaction.

At the end (or on `/shabu stop`) all customers and messes are removed and the results are shown: most messes cleaned, fastest usher, fastest food runner, most tips per table, most dishes run, most tables seated, most plates bussed, team tips. All-time records are saved per world.

### Commands

| Command | Purpose |
|---|---|
| `/shabu start [shift]` | Start a game (you must stand in the break room); `shift` is `lunch`, `dinner` or `weekend` (default: the one last chosen at the Time Clock, otherwise Dinner Rush) |
| `/shabu stop` | End the game early (participants or ops) |
| `/shabu restart` | Stop, clean up and start again with whoever is in the break room |
| `/shabu status` | Running state, time left, table states, total tips |
| `/shabu leaderboard` | Current/last game and all-time records |
| `/shabu build <tables>` | Ops: build in front of you (player only) |
| `/shabu build <tables> <pos> <facing>` | Ops, console usable: build with the front wall centre at `pos` (first air layer) extending towards `facing` (`north`/`south`/`east`/`west`) |
| `/shabu demolish` | Ops: remove the restaurant |
| `/shabu selftest [tables] [durationSeconds] [shift]` | Ops, console usable, developer tool (see below) |

## Developer: automated self-test

`/shabu selftest [tables] [durationSeconds] [shift]` (op level 2, works from the server console; `shift` = lunch / dinner / weekend, default dinner) plays a shortened game with
**no players**: a bot host seats queued parties, confirms orders, rings them in, runs finished dishes from the pass to the tables, fulfils self-serve requests, seats lost customers and breaks messes / dirty dishes through
the normal game code paths, and every step is logged with a `[selftest]` prefix. Use it to verify the game loop on a
dev server without anybody online. Defaults: 25 tables, 300 s (stay time is scaled proportionally, 300 s game = 60 s
stays). It is not available in normal play.

Steps on a dedicated dev server (accept the EULA yourself first):

1. Start the server with the mod (Fabric, Forge or NeoForge jar plus Architectury API; Fabric also needs Fabric API) and wait for `Done`.
2. In the server console run `shabu selftest` (or e.g. `shabu selftest 25 120` for a 2 minute run).
   - If no restaurant exists it is built at world spawn + 40 blocks along +X (surface height), facing east, and the build time is logged. If one exists it is reused (`tables` is ignored). To build one yourself first: `shabu build 25 100 64 0 east`.
   - The restaurant's chunks are force-loaded for the run so it keeps ticking with nobody online; they are released when it ends.
3. Watch the log: `grep '\[selftest\]' logs/latest.log` (or `tail -f`). Automation delays: parties seated 5 s after they queued, orders confirmed 5 s after "Ready to order", rung in 3 s later, dishes picked off the pass 3 s after "Order up", self-serve requests fulfilled 10 s after they appear, lost customers seated after 20 s, messes broken after 5 s, dirty dishes after 10 s. A progress line is logged every 30 s.
4. The run ends by itself after the duration (or earlier with `shabu stop`). The last line is
   `[selftest] SHIFT shift=.. stars=.. totalTips=.. baseTipsNoCombo=.. comboMax=x.. thresholds=[..]`, `[selftest] EVENTS rushWaves=.. vips=.. birthdaysDelivered=.. inspections=.. storms=..` and
   `[selftest] FRONT-OF-HOUSE groupsQueued=.. groupsSeated=.. groupsWalkedOut=.. slipsRungIn=.. dishesCooked=.. plateStalls=.. deliveries=.. platesBussed=.. ...` followed by `[selftest] SUMMARY ... groupsQueued=.. seatedWalked=.. seatedUshered=.. seatedFallback=.. orders=.. requestsFilled=.. messesCreated=.. messesCleaned=.. tablesCycled=.. totalTips=.. exceptions=..`.
   A healthy run has `exceptions=0`, `seatedFallback=0`, `tablesCycled > 0` and `totalTips > 0`.
5. Clean up with `shabu demolish` if you want the restaurant gone. If the server crashed during a run, release leftover forced chunks with `forceload remove all`.


## UI & sound (v3)

* **Custom sounds:** about 45 synthesized effects (service bell, printer chatter, ceramic clinks in 3 variations, cash register, combo arpeggio and "wah", rush-hour klaxon, VIP fanfare, an original birthday jingle, star stings, a 12 s restaurant ambience loop, ...). They are generated by `tools/generate_sounds.py` (stdlib + ffmpeg), registered in `registry/ModSounds`, listed in `sounds.json` with subtitles, and played through the semantic `game/Sfx.Cue` API. Gameplay code never names a sound file; `Sfx.event(cue)` maps `ORDER_UP` to the `mikiya:order_up` event and so on.
* **Ambience and tension:** while a shift is running and you are inside the restaurant bounds, `restaurant_ambience` loops quietly (fades in and out). When three or more tickets are below 25 % patience a soft low pulse plays about once a second (faster with five or more).
* **HUD:** the ticket rail slides cards in, shakes and pulses red below 20 %, flips them away green when completed and drops them red when they expire. Top right: clock (red and pulsing in the last minute, big centre countdown in the last 10 s), animated tips counter with floating "+N", combo meter with flash on gain and shatter on loss, star bar whose stars light up (with a sting) when a threshold is crossed, clean plates ("LOW PLATES" at 3 or fewer) and the queue length. A hint line above the hotbar tells you what to do with the item in your hand and where (arrow and distance from the table map); a faint ring marker points at the most urgent ticket's table when it is behind you.
* **Banners** queue so events never overlap. **Results screen:** after the shift a non-pausing screen counts up the tips, pops the stars in with their stings, then shows the team stats, a per-player table and awards. Close it with the button or Esc.
* **Menus:** the order, host-stand and time-clock chests have glass backgrounds, colored names, lore (wait times with patience bar, VIP badge, seats, distance, best fit), a selection glint and click / error sounds.
