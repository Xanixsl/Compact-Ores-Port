<div align="center">
`r`n<img src="https://github.com/user-attachments/assets/97fb6b18-e961-49e5-90b3-ffaf9f0aea2a" alt="Compact Ores Port" width="200">`r`n
# Compact Ores Port

**Rare compact ore variants with ×3–5 drops for Forge and Fabric**

MC 1.19.2 – 1.21.11 · 14 builds · English / Русский

[![GitHub Releases](https://img.shields.io/badge/Download-GitHub%20Releases-181717?style=for-the-badge&logo=github)](https://github.com/Xanixsl/Compact-Ores-Port/releases)
[![CurseForge](https://img.shields.io/badge/CurseForge-Compact%20Ores%20Port-F16436?style=for-the-badge&logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port)
[![License](https://img.shields.io/badge/License-MIT-3DA639?style=for-the-badge)](docs/LICENSE)

[Русская документация](docs/README_RU.md) · [Issues](https://github.com/Xanixsl/Compact-Ores-Port/issues) · [Changelog](docs/CHANGELOG.md)

</div>

---

## Download

JAR files live in **[GitHub Releases](https://github.com/Xanixsl/Compact-Ores-Port/releases)** and on **[CurseForge](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)**.

> The repository contains source code only. Do not download JARs from the repository tree.

**Loaders:** Forge and Fabric. NeoForge is not a separate build.

---

## Features

| | |
|---|---|
| **Compact ores** | Rare variants that drop 3–5× more resources |
| **Auto-discovery** | Finds vanilla and modded ores automatically |
| **In-game GUI** | Configure ores, drops, chance, and retrogen |
| **Ore Browser** | Add any registered block as a compact ore |
| **Retrogen** | Works in existing worlds without resetting them |
| **Auto textures** | Shading-aware compact ore textures |
| **Hot reload** | `/compactores reload` |
| **Creative tab** | All compact ores in one place |
| **Localization** | English and Russian |
| **Safety** | Player-placed compact blocks are never reverted |

---

## Supported Versions

| Minecraft | Forge | Fabric | Java |
| :-------: | :---: | :----: | :---: |
| 1.19.2 | 1.0.3 | 1.0.1 | 17+ |
| 1.20.1 | **1.0.6** | 1.0.1 | 17+ |
| 1.21.1 | 1.0.3 | 1.0.1 | 21+ |
| 1.21.4 | 1.0.2 | 1.0.1 | 21+ |
| 1.21.8 | 1.0.2 | 1.0.1 | 21+ |
| 1.21.10 | 1.0.2 | 1.0.1 | 21+ |
| 1.21.11 | 1.0.2 | 1.0.1 | 21+ |

The latest completed audit is **Forge 1.20.1 1.0.6**. Other builds are versioned separately.

---

## Installation

### Forge

1. Install **Forge** for your Minecraft version.
2. Download the `-forge.jar` from GitHub Releases or CurseForge.
3. Put it in `.minecraft/mods/`.
4. Launch the game.

### Fabric

1. Install **Fabric Loader**.
2. Install **Fabric API**.
3. Optionally install **Mod Menu**.
4. Download the `-fabric.jar` and put it in `.minecraft/mods/`.

---

## Configuration

- Press **K** in-game to open **Ruds**.
- Open the mod config to edit **Settings**.
- Use `/compactores reload` after editing TOML files.
- Retrogen is persisted per world and per dimension.

### 1.20.1 Forge 1.0.6

- New black/white UI with dirt menu background and in-world transparency.
- Compact rows, centered icons, orange multiplier, green spawn chance.
- `useGetDrops` now selects the real `getDrops` or direct loot-table path.
- Per-ore fingerprints: only the changed ore is retrogenned.
- Old worlds migrate without a forced mass retrogen.
- Atomic TOML writes and safer registry snapshots.

[Full 1.0.6 release notes](docs/RELEASE_1.0.6_FORGE.md)

---

## Gallery

<div align="center">

<img src="https://media.forgecdn.net/attachments/1562/842/1-png.png" alt="Compact Ores in world" width="90%">

<img src="https://github.com/user-attachments/assets/89b081f1-364e-466f-aae3-3dbf6cf8d850" alt="Compact Ores close-up" width="90%">

<em>Compact ore variants generate naturally alongside regular ores</em>

<br><br>

<img src="https://media.forgecdn.net/attachments/1568/187/nvidia_overlay_zkbio5wc91-png.png" alt="Compact Ores settings" width="90%">

<em>Settings screen</em>

<br><br>

<img src="https://media.forgecdn.net/attachments/1568/188/nvidia_overlay_btafev0id2-png.png" alt="Compact Ores browser" width="90%">

<em>Ore Browser</em>

</div>
---

## Building

Requirements: JDK 17 for MC 1.19.2–1.20.1, JDK 21 for MC 1.21.x.

```bash
# Forge
cd Forge/1.20.1
./gradlew build

# Fabric
cd Fabric/1.20.1
./gradlew build
```

Build outputs are in `build/libs/`.

---

## Project Structure

```text
Forge/
  1.19.2/ ... 1.21.11/
Fabric/
  1.19.2/ ... 1.21.11/
docs/
  README_RU.md
  CHANGELOG.md
  CHANGELOG_RU.md
  RELEASE_1.0.6_FORGE.md
  ...
```

---

## Compatibility Notes

- Existing TOML configs are preserved.
- Existing worlds are migrated safely.
- Compact blocks placed by players are not converted back.
- Disabled ores stop generating; existing disabled blocks become inert.
- This repository does not ship NeoForge builds.

---

## Credits

Port by **[Xanixsl](https://github.com/Xanixsl)**.
Based on **[Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores)** by **DoubleNegation**.
Licensed under [MIT](docs/LICENSE).
