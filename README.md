<div align="center">

<img src="https://github.com/user-attachments/assets/97fb6b18-e961-49e5-90b3-ffaf9f0aea2a" alt="Compact Ores Port" width="200">

# Compact Ores Port

**Rare ores with ×3–5 drops — for Forge & Fabric, MC 1.19.2 – 1.21.11**

Port of [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) by DoubleNegation

<br>

[![CurseForge Downloads](https://img.shields.io/curseforge/dt/1475176?style=for-the-badge&logo=curseforge&logoColor=white&label=CurseForge&color=F16436)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port)
[![GitHub Stars](https://img.shields.io/github/stars/Xanixsl/Compact-Ores-Port?style=for-the-badge&logo=github&color=181717)](https://github.com/Xanixsl/Compact-Ores-Port)

[![Minecraft](https://img.shields.io/badge/Minecraft-1.19.2--1.21.11-62B47A?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAyNCAyNCI+PHBhdGggZD0iTTQgMmgxNnYyMEg0eiIgZmlsbD0iIzVkOGEzMCIvPjwvc3ZnPg==)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)
[![Forge](https://img.shields.io/badge/Forge-Supported-E04E14?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAyNCAyNCI+PHBhdGggZD0iTTQgNGgxNnYxNkg0eiIgZmlsbD0iI0UwNEUxNCIvPjwvc3ZnPg==)](https://files.minecraftforge.net/)
[![Fabric](https://img.shields.io/badge/Fabric-Supported-DBD0B4?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAyNCAyNCI+PHBhdGggZD0iTTQgNGgxNnYxNkg0eiIgZmlsbD0iI0RCRDBCNCIvPjwvc3ZnPg==)](https://fabricmc.net/use/installer/)
[![License](https://img.shields.io/badge/License-MIT-3DA639?style=for-the-badge)](docs/LICENSE)

[![Profile Views](https://komarev.com/ghpvc/?username=Xanixsl-Compact-Ores-Port&label=Repo+Views&color=0969da&style=flat-square)](https://github.com/Xanixsl/Compact-Ores-Port)

[![Русская версия](https://img.shields.io/badge/-Русская_версия-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA5IDYiPjxyZWN0IHdpZHRoPSI5IiBoZWlnaHQ9IjIiIGZpbGw9IiNmZmYiLz48cmVjdCB5PSIyIiB3aWR0aD0iOSIgaGVpZ2h0PSIyIiBmaWxsPSIjMDA1MkI0Ii8+PHJlY3QgeT0iNCIgd2lkdGg9IjkiIGhlaWdodD0iMiIgZmlsbD0iI0QwMjAyOCIvPjwvc3ZnPg==)](docs/README_RU.md)
[![Download](https://img.shields.io/badge/📥_Download-F16436?style=flat-square)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)
[![Report Bug](https://img.shields.io/badge/🐛_Report_Bug-D32F2F?style=flat-square)](https://github.com/Xanixsl/Compact-Ores-Port/issues)

</div>

---

## 📑 Table of Contents

- [📖 Description](#-description)
- [✨ Features](#-features)
- [📂 Supported Versions](#-supported-versions)
- [📥 Installation](#-installation)
- [🖼️ Gallery](#%EF%B8%8F-gallery)
- [🔧 Configuration](#-configuration)
- [💡 Tips](#-tips)
- [❓ FAQ](#-faq)
- [🏗️ Building from Source](#%EF%B8%8F-building-from-source)
- [📁 Project Structure](#-project-structure)
- [📚 Documentation](#-documentation)
- [💖 Support the Project](#-support-the-project)

---

## 📖 Description

**Compact Ores Port** adds rare **compact ore** variants that drop **3–5× more resources** when mined. They generate naturally alongside normal ores and have unique auto-generated textures with a visible overlay pattern.

Works with **vanilla and modded ores** from any mod — the mod auto-discovers them. Available for both **Forge** and **Fabric** on **7 Minecraft versions** (14 builds total).

> 🔜 **Coming soon**: NeoForge support is being planned — the port author may begin NeoForge development in the near future.

<details>
<summary><b>🔬 How It Works</b></summary>

<br>

1. On world load, the mod scans **all registered ores** (vanilla + modded)  
2. Each ore gets a **compact variant** with an auto-generated overlay texture  
3. During chunk generation, **~10% of ores** are replaced with compact variants  
4. When mined, compact ores run the base ore's loot table **multiple times** (3–5×)  
5. **Silk Touch** returns the compact ore block; **Fortune** affects each roll individually  

</details>

---

## ✨ Features

<table>
<tr><td>🪨</td><td><b>Compact Ores</b></td><td>Rare variants that drop ×3–5 more resources</td></tr>
<tr><td>⚙️</td><td><b>In-Game Config</b></td><td>Full GUI with tooltips — no file editing needed</td></tr>
<tr><td>🔍</td><td><b>Ore Browser</b></td><td>Add any block from any mod as a compact ore</td></tr>
<tr><td>🔄</td><td><b>Hot Reload</b></td><td><code>/compactores reload</code> — instant changes</td></tr>
<tr><td>🎨</td><td><b>Auto Textures</b></td><td>Shading-aware compositing for all ores</td></tr>
<tr><td>🌍</td><td><b>Retro Gen</b></td><td>Works in already-explored chunks</td></tr>
<tr><td>📦</td><td><b>Mod Support</b></td><td>Auto-discovers ores from any installed mod</td></tr>
<tr><td>🏷️</td><td><b>Creative Tab</b></td><td>Dedicated tab with all compact ores</td></tr>
<tr><td>🌐</td><td><b>Localization</b></td><td>English + Russian</td></tr>
</table>

<details>
<summary><b>📦 Supported Mod Ores</b></summary>

<br>

Works out-of-the-box with ores from:

- **Thermal Foundation** — copper, tin, lead, silver, nickel  
- **Mekanism** — osmium, tin, lead, uranium, fluorite  
- **Create** — zinc  
- **Immersive Engineering** — aluminum, uranium, silver  
- **Resource Nether Ores** — nether variants (with correct texture resolution)  
- **BYG / Biomes O' Plenty** — ores in custom biomes  
- Any mod using ore tags or standard blockstate models

</details>

---

## 📂 Supported Versions

<div align="center">

| Minecraft | Forge | Fabric | Java |
| :-------: | :---: | :----: | :---: |
| **1.19.2** | ✅ | ✅ | 17+ |
| **1.20.1** | ✅ | ✅ | 17+ |
| **1.21.1** | ✅ | ✅ | 21+ |
| **1.21.4** | ✅ | ✅ | 21+ |
| **1.21.8** | ✅ | ✅ | 21+ |
| **1.21.10** | ✅ | ✅ | 21+ |
| **1.21.11** | ✅ | ✅ | 21+ |

</div>

> **14 builds** — one Forge + one Fabric JAR per Minecraft version.

---

## 📥 Installation

<table>
<tr>
<td width="50%">

### ⚒️ Forge / NeoForge

1. Download and install [**Forge**](https://files.minecraftforge.net/) (MC 1.19-1.20) or [**NeoForge**](https://neoforged.net/) (MC 1.21+)
2. Download the `-forge.jar` from **[CurseForge](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)**
3. Drop the JAR into `.minecraft/mods/`
4. Play!

</td>
<td width="50%">

### 🧵 Fabric

1. Download and install [**Fabric Loader**](https://fabricmc.net/use/installer/) (0.15+)
2. Install [**Fabric API**](https://modrinth.com/mod/fabric-api) *(required)*
3. Install [**Mod Menu**](https://modrinth.com/mod/modmenu) *(optional, for config GUI)*
4. Download the `-fabric.jar` from **[CurseForge](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)**
5. Drop the JAR into `.minecraft/mods/`

</td>
</tr>
</table>

---

## 🖼️ Gallery

> Click to expand each screenshot

<details>
<summary><b>🌍 1/4 — Compact Ores in the World</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1562/842/1-png.png" alt="Compact Ores in World" width="90%">
</p>
<p align="center">
  <img src="https://github.com/user-attachments/assets/89b081f1-364e-466f-aae3-3dbf6cf8d850" alt="Compact Ores Close-up" width="90%">
</p>
<p align="center"><em>Compact ore variants generate naturally alongside regular ores</em></p>
</details>

<details>
<summary><b>⚙️ 2/4 — Mod Menu — Config Access</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1568/187/nvidia_overlay_zkbio5wc91-png.png" alt="Mod Menu" width="90%">
</p>
<p align="center"><em>Full configuration GUI accessible through Mod Menu — global settings and per-ore list</em></p>
</details>

<details>
<summary><b>🔍 3/4 — Ore Browser</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1568/188/nvidia_overlay_btafev0id2-png.png" alt="Ore Browser" width="90%">
</p>
<p align="center"><em>Browse all registered ores — add any block from any mod as a compact ore with one click</em></p>
</details>

<details>
<summary><b>🛠️ 4/4 — Ore Configuration</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1568/189/nvidia_overlay_yetlzij4pj-png.png" alt="Ore Configuration" width="90%">
</p>
<p align="center"><em>Per-ore settings — toggle on/off, set custom multiplier and spawn rate</em></p>
</details>

---

## 🔧 Configuration

Open **Mods → Compact Ores Port → Config** in-game:

| Setting | Default | Range |
| :--- | :---: | :---: |
| Min Rolls | 3 | 1–100 |
| Max Rolls | 5 | 1–100 |
| Spawn Probability | 10% | 0–100% |
| Generate Textures | ✅ | — |
| Retro Generation | ✅ | — |
| Color Difference Mode | ✅ | — |
| Late Generation | ❌ | — |
| Use GetDrops | ❌ | — |

<details>
<summary><b>⚙️ Per-Ore Config & File Locations</b></summary>

<br>

Each ore is individually configurable via **Ore Config** screen:
- Toggle **on/off**, set custom **multiplier** and **spawn rate**

Config files (`TOML` format, editable by hand):
```
.minecraft/config/compactores/
├── compactores-common.toml    # Global settings  
└── ores/                      # One file per ore (auto-generated)
```
Apply changes live: `/compactores reload`

</details>

---

## 💡 Tips

| Tip | Details |
| :--- | :--- |
| 🔄 **Hot Reload** | `/compactores reload` — apply changes without restart |
| 🔍 **Ore Browser** | One-click to register any block as compact ore |
| 💎 **Silk Touch** | Returns the compact ore block itself |
| 🍀 **Fortune** | Affects each drop roll independently |
| 🌍 **Retro Gen** | Fills already-explored chunks on next load |
| ⏰ **Late Gen** | Enable if modded ores aren't being replaced |

---

<details>
<summary><h2>❓ FAQ</h2></summary>

<br>

**Q: Works with modded ores?**  
A: Yes — auto-discovers from all installed mods + manual add via Ore Browser.

**Q: Can I change the multiplier?**  
A: Yes — globally (Min/Max Rolls) and per-ore in the config screen.

**Q: Works in the Nether / End?**  
A: Yes — every ore in any dimension gets compact variants.

**Q: Client-side or server-side?**  
A: **Both** — required on client and server.

**Q: Compatible with ore-doubling mods?**  
A: Yes — Mekanism, Thermal, etc. Multipliers stack.

**Q: Wrong textures?**  
A: Toggle "Color Difference Mode" in config. Report if persists.

</details>

---

<details>
<summary><h2>🏗️ Building from Source</h2></summary>

<br>

See the full guide:

[![Building Guide](https://img.shields.io/badge/Building_Guide-EN-27AE60?style=for-the-badge&logo=gradle&logoColor=white)](docs/BUILDING.md)

```bash
git clone https://github.com/Xanixsl/Compact-Ores-Port.git
cd Compact-Ores-Port

# Fabric
cd Fabric/1.21.10 && ./gradlew build

# Forge
cd ../../Forge/1.21.10 && ./gradlew build
```

Output: `build/libs/`

| Minecraft | Java |
| :--- | :--- |
| 1.19.2 – 1.20.1 | [JDK 17+](https://adoptium.net/) |
| 1.21.1+ | [JDK 21+](https://adoptium.net/) |

</details>

---

<details>
<summary><h2>📁 Project Structure</h2></summary>

<br>

```
Compact-Ores-Port/
├── README.md
├── .gitignore
│
├── docs/
│   ├── README_RU.md         # Russian documentation
│   ├── CHANGELOG.md          # English changelog
│   ├── CHANGELOG_RU.md       # Russian changelog
│   ├── BUILDING.md           # English build guide
│   ├── BUILDING_RU.md        # Russian build guide
│   ├── CONTRIBUTING.md       # English contributing guide
│   ├── CONTRIBUTING_RU.md    # Russian contributing guide
│   └── LICENSE
│
├── Forge/                   # ⚒️ All Forge/NeoForge versions
│   ├── 1.19.2/ … 1.21.11/
│
├── Fabric/                  # 🧵 All Fabric versions
│   ├── 1.19.2/ … 1.21.11/
│
└── releases/                # 📦 Pre-built JARs (14 total)
```

</details>

---

<div align="center">

### 🔗 Links

[![CurseForge](https://img.shields.io/badge/CurseForge-Download-F16436?style=for-the-badge&logo=curseforge&logoColor=white)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port)
[![GitHub](https://img.shields.io/badge/GitHub-Source-181717?style=for-the-badge&logo=github&logoColor=white)](https://github.com/Xanixsl/Compact-Ores-Port)

</div>

---

<div align="center">

### 📚 Documentation

[![README RU](https://img.shields.io/badge/README-Русский-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA5IDYiPjxyZWN0IHdpZHRoPSI5IiBoZWlnaHQ9IjIiIGZpbGw9IiNmZmYiLz48cmVjdCB5PSIyIiB3aWR0aD0iOSIgaGVpZ2h0PSIyIiBmaWxsPSIjMDA1MkI0Ii8+PHJlY3QgeT0iNCIgd2lkdGg9IjkiIGhlaWdodD0iMiIgZmlsbD0iI0QwMjAyOCIvPjwvc3ZnPg==)](docs/README_RU.md)
[![Changelog](https://img.shields.io/badge/Changelog-EN-2E86C1?style=flat-square&logo=git&logoColor=white)](docs/CHANGELOG.md)
[![Changelog RU](https://img.shields.io/badge/Changelog-RU-2E86C1?style=flat-square&logo=git&logoColor=white)](docs/CHANGELOG_RU.md)
[![Building](https://img.shields.io/badge/Building-EN-27AE60?style=flat-square&logo=gradle&logoColor=white)](docs/BUILDING.md)
[![Building RU](https://img.shields.io/badge/Building-RU-27AE60?style=flat-square&logo=gradle&logoColor=white)](docs/BUILDING_RU.md)
[![Contributing](https://img.shields.io/badge/Contributing-EN-8E44AD?style=flat-square&logo=github&logoColor=white)](docs/CONTRIBUTING.md)
[![Contributing RU](https://img.shields.io/badge/Contributing-RU-8E44AD?style=flat-square&logo=github&logoColor=white)](docs/CONTRIBUTING_RU.md)
[![License](https://img.shields.io/badge/License-MIT-3DA639?style=flat-square&logo=opensourceinitiative&logoColor=white)](docs/LICENSE)

</div>

---

## 💖 Support the Project

<div align="center">

If you like this mod and want to support its development:

[![DonationAlerts](https://img.shields.io/badge/Donate-DonationAlerts-red?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iMjQiIGhlaWdodD0iMjQiIHZpZXdCb3g9IjAgMCAyNCAyNCIgZmlsbD0ibm9uZSIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj4KPHBhdGggZD0iTTExLjY0NjIgNi42NDYyNUMxMS44NzUgNi40MTc1IDEyLjEyNSA2LjQxNzUgMTIuMzUzOCA2LjY0NjI1TDE3LjM1MzggMTEuNjQ2M0MxNy41NDYyIDExLjgzODcgMTcuNTQ2MiAxMi4xNjI1IDE3LjM1MzggMTIuMzU1TDEyLjM1MzggMTcuMzU1QzEyLjEyNSAxNy41ODM3IDExLjg3NSAxNy41ODM3IDExLjY0NjIgMTcuMzU1TDYuNjQ2MjUgMTIuMzU1QzYuNDUzNzUgMTIuMTYyNSA2LjQ1Mzc1IDExLjgzODcgNi42NDYyNSAxMS42NDYzTDExLjY0NjIgNi42NDYyNVoiIGZpbGw9IndoaXRlIi8+Cjwvc3ZnPg==)](https://www.donationalerts.com/r/saylont)
[![Boosty](https://img.shields.io/badge/Donate-Boosty-8A2BE2?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iMjQiIGhlaWdodD0iMjQiIHZpZXdCb3g9IjAgMCAyNCAyNCIgZmlsbD0ibm9uZSIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj4KPHBhdGggZD0iTTEyIDIyQzE3LjUyMjggMjIgMjIgMTcuNTIyOCAyMiAxMkMyMiA2LjQ3NzE1IDE3LjUyMjggMiAxMiAyQzYuNDc3MTUgMiAyIDYuNDc3MTUgMiAxMkMyIDE3LjUyMjggNi40NzcxNSAyMiAxMiAyMloiIGZpbGw9IndoaXRlIi8+CjxwYXRoIGQ9Ik0xMiAxN0MxNC43NjE0IDE3IDE3IDE0Ljc2MTQgMTcgMTJDMTcgOS4yMzg1OCAxNC43NjE0IDcgMTIgN0M5LjIzODU4IDcgNyA5LjIzODU4IDcgMTJDNyAxNC43NjE0IDkuMjM4NTggMTcgMTIgMTdaIiBmaWxsPSI4QTJCRTIiLz4KPC9zdmc+)](https://boosty.to/saylontoff/donate)

</div>

---

<div align="center">

**Port by [Xanixsl (saylont)](https://github.com/Xanixsl)** · Based on [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) by DoubleNegation · Licensed under [MIT](docs/LICENSE)

</div>
