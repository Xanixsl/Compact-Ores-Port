# Changelog

**[![Русская версия](https://img.shields.io/badge/-Русская_версия-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA5IDYiPjxyZWN0IHdpZHRoPSI5IiBoZWlnaHQ9IjIiIGZpbGw9IiNmZmYiLz48cmVjdCB5PSIyIiB3aWR0aD0iOSIgaGVpZ2h0PSIyIiBmaWxsPSIjMDA1MkI0Ii8+PHJlY3QgeT0iNCIgd2lkdGg9IjkiIGhlaWdodD0iMiIgZmlsbD0iI0QwMjAyOCIvPjwvc3ZnPg==)](CHANGELOG_RU.md)**

All notable changes to this project are documented below.

---

## [1.0.0] - 2026-03-08

**Initial Public Release** - A complete port of [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) by DoubleNegation to modern Minecraft versions (1.19.2 - 1.21.11) for both Forge and Fabric.

### Supported Platforms

| Minecraft | Forge | Fabric | Java |
| :-------: | :---: | :----: | :--: |
| 1.19.2 | v1.0.2 | v1.0.0 | 17+ |
| 1.20.1 | v1.0.5 | v1.0.0 | 17+ |
| 1.21.1 | v1.0.2 | v1.0.0 | 21+ |
| 1.21.4 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.8 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.10 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.11 | v1.0.1 | v1.0.0 | 21+ |

### Features

- Compact ore variants that drop 3-5x more resources
- In-game configuration GUI with per-ore settings and tooltips
- Ore Browser - add any block from any mod as a compact ore with one click
- Hot reload via `/compactores reload` command - no restart needed
- Automatic texture generation with shading-aware compositing
- Retro generation - compact ores spawn in already-explored chunks
- Auto-discovery of modded ores from installed mod JARs
- Dedicated Creative Tab with all registered compact ores
- Full Russian and English localization
- Multi-layer model texture resolution (supports mods with non-standard texture paths)
- Parent model chain traversal for accurate ore texture discovery
- Smart rock texture prioritization (deprioritizes known base block textures)
- SHA1 fingerprint-based texture caching for fast startup

### Bug Fixes (vs. original Compact Ores)

#### Textures

- **Textures not generating** - original mod had no fallback system; if texture path guessing failed, ores had missing/pink textures. Implemented 6-layer fallback texture resolution:
  1. Forge ModList union filesystem (`IModFile.findResource()`)
  2. Alternative texture suffixes (`_side`, `_top`, `_front`)
  3. Full blockstate JSON parsing with model chain traversal
  4. `ClassLoader.getResource()` with `URL.openStream()`
  5. `ClassLoader.getResourceAsStream()` fallback
  6. Thread context ClassLoader
- **Multi-layer model textures broken** - mods like Resource Nether Ores had incorrect textures because only direct paths were checked. Fixed by traversing the full blockstate -> model -> parent chain and prioritizing ore-namespace textures over base rock textures
- **Fallback textures** - added shimmer overlay generation when ore layer detection fails, placeholder generation when rock texture is missing, and colored coordinate-based placeholder when both are unavailable

#### Configuration

- **Settings not applying** - `loadGlobalSettings()` was never called, so all config changes (spawn rates, chances, multipliers) were silently ignored after saving
- **Auto-discovered ores ignoring config** - `toCompactOre()` didn't pass global settings for auto-discovered ores, always using hardcoded defaults (minRolls=3, maxRolls=5, spawnProbability=0.1)
- **Three-tier settings pipeline** - implemented proper settings cascade: Global config -> Per-mod config -> Per-ore overrides

#### Creative Tab / UI

- **Ores not disappearing from Creative Menu** - after disabling ores in config, they remained in the Creative Tab because `CreativeModeTab.buildContents()` was only called once at startup and never refreshed
- **Ores not appearing in Creative Menu** - after enabling previously disabled ores, they didn't show up until game restart
- **Creative Tab rebuild system** - implemented `rebuildCreativeTab()` that rebuilds tab contents on every config change, ore toggle, hot-reload, and keybind action
- **Dropdown overlay** - config screen dropdowns didn't dim the background, causing visual clutter
- **Auto-discovery merge logic** - Ore Config screen had issues merging auto-discovered ores with manually configured ores

#### API Migration (per Minecraft version)

- **1.21.10**: Fixed `ServerPlayer.getServer()` removal - changed to `sp.level().getServer()`
- **1.21.10**: Fixed `Screen.hasShiftDown()` removal - updated input handling for shift-click modifiers in config screens
- **1.21.11**: Fixed `ResourceLocation` -> `Identifier` rename across 10+ files
- **1.21.11**: Fixed `Registry.location()` -> `Registry.identifier()` for all registry key lookups

#### Performance

- **Slow startup on every launch** - textures were regenerated from scratch on every game start. Added SHA1 fingerprint-based caching (`_resourcepack_hash.txt`) that skips texture generation when ore list hasn't changed
