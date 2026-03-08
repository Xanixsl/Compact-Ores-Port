# Changelog

All notable changes to this project are documented in this file.

---

## [1.0.0] — 2026-03-08

### Initial Release

First public release of Compact Ores Port — a complete port of the original [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) mod by DoubleNegation to modern Minecraft versions.

### Supported Platforms

| Minecraft | Forge | Fabric |
| :-------: | :---: | :----: |
| 1.19.2    | ✅    | ✅     |
| 1.20.1    | ✅    | ✅     |
| 1.21.1    | ✅    | ✅     |
| 1.21.4    | ✅    | ✅     |
| 1.21.8    | ✅    | ✅     |
| 1.21.10   | ✅    | ✅     |
| 1.21.11   | ✅    | ✅     |

### Features

- Compact ore variants that drop 3–5× more resources
- In-game configuration screen with full settings GUI and tooltips
- Ore Browser — add any block from any mod as a compact ore
- Hot reload via `/compactores reload` command
- Automatic texture generation for all compact ores
- Retro generation — compact ores spawn in already-explored chunks
- Auto-discovery of modded ores from installed mod JARs
- Dedicated Creative Tab with all registered compact ores
- Full Russian and English localization
- Shading-aware texture compositing algorithm
- Multi-layer model texture resolution (supports mods with non-standard texture paths)
- Parent model chain traversal for accurate ore texture discovery
- Smart rock texture prioritization (deprioritizes known base block textures)

### Bug Fixes (vs. earlier dev builds)

- Fixed `loadGlobalSettings()` not being called, causing global defaults to be ignored
- Fixed `toCompactOre()` not passing global settings for auto-discovered ores
- Fixed Creative Tab not rebuilding when config is reloaded
- Fixed auto-discovery merge logic in the Ore Config screen
- Fixed dropdown overlay not dimming the background in config screens
- Fixed multi-layer model texture resolution (e.g. Resource Nether Ores) — now correctly follows blockstate → model → parent chain and prioritizes ore-namespace textures over base rock textures
