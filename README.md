# Compact Ores Port

[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](docs/LICENSE)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.19.2--1.21.11-brightgreen)](https://github.com/Xanixsl/Compact-Ores-Port/releases)
[![Forge](https://img.shields.io/badge/Forge-✔-orange)](https://github.com/Xanixsl/Compact-Ores-Port/releases)
[![Fabric](https://img.shields.io/badge/Fabric-✔-blue)](https://github.com/Xanixsl/Compact-Ores-Port/releases)
[![Java](https://img.shields.io/badge/Java-17%20%7C%2021-red)](https://adoptium.net/)

**🌐 [Русская версия / Russian version](docs/README_RU.md)**

> Port of the [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) mod by DoubleNegation for modern Minecraft versions (1.19.2 – 1.21.11).

<p align="center">
  <img src="https://cdn.modrinth.com/data/cached_images/5ab2b9de25136c92f4b9c60f9f556435b9ca7dc7.png" alt="Compact Ores Preview" width="700">
</p>

---

## 📖 Description

Compact Ores Port adds **compact ores** to Minecraft — rare variants of regular ores that drop **3–5× more resources** when mined. They generate naturally alongside their base ores and are visually distinct thanks to auto-generated textures.

The mod faithfully recreates the original's functionality and is compatible with **any modded ores** through configuration files. Both **Forge** and **Fabric** versions are available for 7 Minecraft versions.

### How It Works

1. On world load, the mod scans all registered ores (vanilla + modded)
2. Each ore gets a **compact variant** with an auto-generated overlay texture
3. During chunk generation, a percentage of ores are replaced with compact variants
4. When mined, compact ores run the base ore's loot table **multiple times** (3–5×)
5. Silk Touch returns a compact ore block; Fortune affects each roll individually

---

## ✨ Features

| Feature | Description |
| :--- | :--- |
| 🪨 **Compact Ores** | Rare ore variants that drop ×3–5 more resources |
| ⚙️ **In-Game Config** | Full settings GUI with tooltips — no manual file editing needed |
| 🔍 **Ore Browser** | Browse and add any block from any mod as a compact ore in the game |
| 🔄 **Hot Reload** | `/compactores reload` — changes apply instantly, no restart |
| 🎨 **Auto Textures** | Shading-aware texture compositing for all compact ores |
| 🌍 **Retro Generation** | Compact ores appear in already-explored chunks |
| 📦 **Modded Support** | Auto-discovers ores from any installed mod's JAR |
| 🏷️ **Creative Tab** | Dedicated tab with all registered compact ores |
| 🌐 **Localization** | Full Russian and English language support |

### Modded Ore Compatibility

The mod automatically discovers and supports ores from popular mod packs including:

- **Thermal Foundation** — copper, tin, lead, silver, nickel, etc.
- **Mekanism** — osmium, tin, lead, uranium, fluorite
- **Create** — zinc
- **Immersive Engineering** — aluminum, uranium, silver, etc.
- **Resource Nether Ores** — nether variants of all ores (with correct texture resolution)
- **BYG / Biomes O' Plenty** — ores in custom biomes
- Any other mod that registers blocks as ores via tags or blockstate models

---

## 📂 Supported Versions

| Minecraft | Forge | Fabric | Java | Mod Loader |
| :-------: | :---: | :----: | :---: | :--- |
| 1.19.2    | ✅    | ✅     | 17+ | MinecraftForge / Fabric Loader |
| 1.20.1    | ✅    | ✅     | 17+ | MinecraftForge / Fabric Loader |
| 1.21.1    | ✅    | ✅     | 21+ | NeoForge / Fabric Loader |
| 1.21.4    | ✅    | ✅     | 21+ | NeoForge / Fabric Loader |
| 1.21.8    | ✅    | ✅     | 21+ | NeoForge / Fabric Loader |
| 1.21.10   | ✅    | ✅     | 21+ | NeoForge / Fabric Loader |
| 1.21.11   | ✅    | ✅     | 21+ | NeoForge / Fabric Loader |

> **14 builds** in total — one Forge + one Fabric JAR per Minecraft version.

---

## 📥 Installation

### Forge / NeoForge

1. Install **Forge** (1.19.2–1.20.1) or **NeoForge** (1.21.1+) for your Minecraft version
2. Download the matching `-forge.jar` from [Releases](https://github.com/Xanixsl/Compact-Ores-Port/releases)
3. Place the JAR in `.minecraft/mods/`
4. Launch the game

### Fabric

1. Install [Fabric Loader](https://fabricmc.net/) (0.15+) for your Minecraft version
2. Install [Fabric API](https://modrinth.com/mod/fabric-api)
3. *(Optional)* Install [Mod Menu](https://modrinth.com/mod/modmenu) for the in-game config screen
4. Download the matching `-fabric.jar` from [Releases](https://github.com/Xanixsl/Compact-Ores-Port/releases)
5. Place the JAR in `.minecraft/mods/`
6. Launch the game

> Compact ores generate automatically — no extra setup required.

---

## 🔧 Configuration

All settings are accessible through the in-game config screen (**Mods → Compact Ores Port → Config**):

| Setting | Description | Default | Range |
| :--- | :--- | :---: | :---: |
| Min Rolls | Minimum drop multiplier | 3 | 1–100 |
| Max Rolls | Maximum drop multiplier | 5 | 1–100 |
| Spawn Probability | Chance to replace an ore with compact variant | 0.1 (10%) | 0.0–1.0 |
| Generate Textures | Auto-create compact ore textures on startup | ON | — |
| Retro Generation | Generate compact ores in existing chunks | ON | — |
| Color Difference Mode | Shading-aware texture compositing algorithm | ON | — |
| Late Generation | For ores added after the standard worldgen phase | OFF | — |
| Use GetDrops | Alternative drop calculation method | OFF | — |

### Per-Ore Configuration

Each ore can be individually configured through the **Ore Config** screen:

- **Enable/Disable** — toggle specific compact ores
- **Custom multiplier** — override global min/max rolls per ore
- **Spawn rate** — set individual spawn probability
- **Base block** — the block this compact ore replaces during generation

### Config Files

Config files are stored in `.minecraft/config/compactores/`:

```
config/compactores/
├── compactores-common.toml    # Global settings
└── ores/                      # Per-ore TOML files (auto-generated)
```

These files use TOML format and can be edited by hand. Use `/compactores reload` to apply changes.

---

## 💡 Tips & Tricks

- **Hot Reload**: Use `/compactores reload` to apply any config change without restarting
- **Ore Browser**: Click any block in the list to instantly register it as a compact ore
- **Silk Touch**: Returns the compact ore block itself — useful for decoration or moving
- **Fortune**: Each drop roll is affected by Fortune independently, making Fortune even more powerful on compact ores
- **Retro Gen**: Enable "Retro Generation" to populate already-explored chunks with compact ores on next load
- **Late Gen**: Enable "Late Generation" if some modded ores aren't being replaced (e.g., ores added by custom worldgen)
- **Manual Config**: Edit TOML files in `.minecraft/config/compactores/` for batch changes

---

## ❓ FAQ

**Q: Do compact ores work with modded ores?**
A: Yes. The mod auto-discovers ores from all installed mods. You can also add any block manually via the Ore Browser.

**Q: Can I change the drop multiplier?**
A: Yes — both globally (Min/Max Rolls) and per-ore through the config screen.

**Q: Do compact ores appear in the Nether / End?**
A: Yes, any ore that generates in any dimension will have compact variants. This includes ores from mods like Resource Nether Ores.

**Q: Is it server-side only?**
A: No. The mod must be installed on **both client and server** because it registers new blocks and generates textures client-side.

**Q: Does it work with ore-doubling mods (Mekanism, Thermal, etc.)?**
A: Yes. Compact ores drop more of the same items, and those items can then be processed by any mod. The multipliers stack.

**Q: Why do some textures look wrong?**
A: Try toggling "Color Difference Mode" in the config. Some mods use non-standard texture layouts that may need the alternative algorithm. If the issue persists, report it.

**Q: Can I use just Forge or just Fabric?**
A: Yes. Each release JAR is either Forge or Fabric — download the one matching your mod loader.

---

## 🏗️ Building from Source

Each Minecraft version is a standalone Gradle project. See the full [Building Guide](docs/BUILDING.md) for detailed instructions.

### Quick Start

```bash
# Clone the repo
git clone https://github.com/Xanixsl/Compact-Ores-Port.git
cd Compact-Ores-Port

# Build a specific Fabric version
cd Fabric/1.21.10
./gradlew build

# Or a Forge version
cd ../../Forge/1.21.10
./gradlew build
```

The output JAR will be in `build/libs/`.

### Java Requirements

| Minecraft | Java | Download |
| :--- | :--- | :--- |
| 1.19.2 – 1.20.1 | Java 17+ | [Adoptium JDK 17](https://adoptium.net/) |
| 1.21.1+ | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |

> Make sure `JAVA_HOME` is set to the correct JDK version before building.

---

## 📁 Project Structure

```
Compact-Ores-Port/
│
├── README.md                # Documentation (English)
├── .gitignore               # Git ignore rules
│
├── docs/                    # Additional documentation
│   ├── README_RU.md         # Документация (русский)
│   ├── CHANGELOG.md         # Version history
│   ├── BUILDING.md          # Detailed build instructions
│   ├── CONTRIBUTING.md      # Contribution guidelines
│   └── LICENSE              # MIT License
│
├── Forge/                   # All Forge / NeoForge versions
│   ├── 1.19.2/              # MinecraftForge 1.19.2
│   ├── 1.20.1/              # MinecraftForge 1.20.1
│   ├── 1.21.1/              # NeoForge 1.21.1
│   ├── 1.21.4/              # NeoForge 1.21.4
│   ├── 1.21.8/              # NeoForge 1.21.8
│   ├── 1.21.10/             # NeoForge 1.21.10
│   └── 1.21.11/             # NeoForge 1.21.11
│
├── Fabric/                  # All Fabric versions
│   ├── 1.19.2/              # Fabric 1.19.2
│   ├── 1.20.1/              # Fabric 1.20.1
│   ├── 1.21.1/              # Fabric 1.21.1
│   ├── 1.21.4/              # Fabric 1.21.4
│   ├── 1.21.8/              # Fabric 1.21.8
│   ├── 1.21.10/             # Fabric 1.21.10
│   └── 1.21.11/             # Fabric 1.21.11
│
└── releases/                # Pre-built JAR files (14 total)
```

Each version directory contains:

```
Forge/1.21.10/    (or Fabric/1.21.10/)
├── build.gradle             # Build configuration
├── gradle.properties        # Mod metadata & versions  
├── settings.gradle          # Gradle settings
├── gradlew / gradlew.bat   # Gradle wrapper scripts
├── gradle/wrapper/          # Gradle wrapper JAR
└── src/main/
    ├── java/                # Java source code
    └── resources/           # Assets, configs, mod metadata
```

---

## 🔗 Links

| Platform | URL |
| :--- | :--- |
| **CurseForge** | [curseforge.com/minecraft/mc-mods/compact-ores-port](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port) |
| **Modrinth** | [modrinth.com/mod/compact-ores-port](https://modrinth.com/mod/compact-ores-port) |
| **GitHub** | [github.com/Xanixsl/Compact-Ores-Port](https://github.com/Xanixsl/Compact-Ores-Port) |
| **Original Mod** | [Compact Ores by DoubleNegation](https://www.curseforge.com/minecraft/mc-mods/compact-ores) |

---

## 📜 License

This project is licensed under the [MIT License](docs/LICENSE).

---

## 🙏 Credits

- **DoubleNegation** — original [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) mod and the core concept
- **saylont** — porting to modern versions, maintenance, bug fixes, and new features

---

## 📚 Documentation

| Document | Description |
| :--- | :--- |
| [README (Russian)](docs/README_RU.md) | Full documentation in Russian |
| [Changelog](docs/CHANGELOG.md) | Version history and release notes |
| [Building Guide](docs/BUILDING.md) | Detailed build instructions per version |
| [Contributing](docs/CONTRIBUTING.md) | How to contribute to the project |
| [License](docs/LICENSE) | MIT License |
