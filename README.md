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
```

## How to play

1. **Craft** the six building blocks (shabu wall, cherry accent, red seat, gold trim, white tile, iron hot pot) and combine them with paper into a **Restaurant Deed**.
2. **Build:** right-click the deed on the ground, choose 25-45 tables and press *Build here* (ops can also use `/shabu build <tables>`).
3. **Gather** all players in the **Employee Break Room** and right-click the **Time Clock**, then press *Start* (or run `/shabu start`). Everyone standing in the break room at that moment is a participant; the table count is fixed at build time.
4. After a 3-2-1 countdown the 20-minute shift begins. A boss bar shows the time left and team tips; a sidebar shows tips per player.

During the shift:

- **Usher:** most customers walk to their table by themselves, but about one in four arrives *lost* (a tiny red marker on the robe). **Hit** a lost villager to make it follow you, then **hit or right-click an empty red seat** of its table. Hitting a customer that is *not* lost makes the table upset (lower tip).
- **Order:** when the label says "Ready to order!", hit or right-click the table (or its pot). Pick the tier and soup the group wants (shown in the menu title and the paper icon) and press Confirm.
- **Serve:** groups request dishes (label above the table). Pick the items up at the kitchen stations and **right-click the table with the matching item**. Faster deliveries keep satisfaction up; requests unfilled after 60 s hurt it. Right-click with an empty hand to see what a table still wants.
- **Clean:** spills, obstacles and (after a group leaves) dirty dishes are mess blocks. **Break them** (a mop makes it instant). Break all dirty dishes to free the table for the next group.
- **Restock:** customers visit the restroom, veggie bar and drink bar. Right-click a bar with the matching crate (from the kitchen) to restock +50; empty bars upset customers.
- **Tips:** when a group leaves you earn `base x group size x satisfaction` coins (Silver 10 / Gold 15 / Diamond 25), split among the players who served the table (took the order, delivered food or ushered).

At the end (or on `/shabu stop`) all customers and messes are removed and the results are shown: most messes cleaned, fastest usher, fastest food runner, most tips per table, team tips. All-time records are saved per world.

### Commands

| Command | Purpose |
|---|---|
| `/shabu start [tables]` | Start a game (you must stand in the break room; `tables` is only validated, it is fixed at build time) |
| `/shabu stop` | End the game early (participants or ops) |
| `/shabu restart` | Stop, clean up and start again with whoever is in the break room |
| `/shabu status` | Running state, time left, table states, total tips |
| `/shabu leaderboard` | Current/last game and all-time records |
| `/shabu build <tables>` / `/shabu demolish` | Ops: build or remove the restaurant |
