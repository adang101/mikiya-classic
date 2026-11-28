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
