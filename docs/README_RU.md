<div align="center">

<img src="https://github.com/user-attachments/assets/97fb6b18-e961-49e5-90b3-ffaf9f0aea2a" alt="Compact Ores Port" width="200">

# Compact Ores Port

**Редкие руды с дропом ×3–5 — для Forge и Fabric, MC 1.19.2 – 1.21.11**

Порт мода [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) от DoubleNegation

<br>

[![CurseForge](https://img.shields.io/curseforge/dt/1475176?style=for-the-badge&logo=curseforge&logoColor=white&label=CurseForge&color=F16436)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port)
[![GitHub Stars](https://img.shields.io/github/stars/Xanixsl/Compact-Ores-Port?style=for-the-badge&logo=github&color=181717)](https://github.com/Xanixsl/Compact-Ores-Port)

[![Minecraft](https://img.shields.io/badge/Minecraft-1.19.2--1.21.11-62B47A?style=for-the-badge)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)
[![Forge](https://img.shields.io/badge/Forge-Поддерживается-E04E14?style=for-the-badge)](https://files.minecraftforge.net/)
[![Fabric](https://img.shields.io/badge/Fabric-Поддерживается-DBD0B4?style=for-the-badge)](https://fabricmc.net/use/installer/)
[![Лицензия](https://img.shields.io/badge/Лицензия-MIT-3DA639?style=for-the-badge)](LICENSE)

[![English version](https://img.shields.io/badge/-English_version-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA2MCAzMCI+PHJlY3Qgd2lkdGg9IjYwIiBoZWlnaHQ9IjMwIiBmaWxsPSIjMDEyMTY5Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI2ZmZiIgc3Ryb2tlLXdpZHRoPSI2Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI0M4MTAyRSIgc3Ryb2tlLXdpZHRoPSIyIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjZmZmIiBzdHJva2Utd2lkdGg9IjEwIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjQzgxMDJFIiBzdHJva2Utd2lkdGg9IjYiLz48L3N2Zz4=)](../README.md)
[![Скачать](https://img.shields.io/badge/📥_Скачать-F16436?style=flat-square)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)
[![Баг--репорт](https://img.shields.io/badge/🐛_Баг--репорт-D32F2F?style=flat-square)](https://github.com/Xanixsl/Compact-Ores-Port/issues)

</div>

---

## 📑 Содержание

- [📖 Описание](#-описание)
- [✨ Особенности](#-особенности)
- [📂 Поддерживаемые версии](#-поддерживаемые-версии)
- [📥 Установка](#-установка)
- [🖼️ Галерея](#%EF%B8%8F-галерея)
- [🔧 Настройки](#-настройки)
- [💡 Советы](#-советы)
- [❓ FAQ](#-faq)
- [🏗️ Сборка из исходников](#%EF%B8%8F-сборка-из-исходников)
- [📁 Структура проекта](#-структура-проекта)
- [📚 Документация](#-документация)
- [💖 Поддержать проект](#-поддержать-проект)

---

## 📖 Описание

**Compact Ores Port** добавляет редкие **компактные руды**, которые дают **в 3–5 раз больше ресурсов** при добыче. Они генерируются рядом с обычными рудами и имеют уникальные автоматически созданные текстуры.

Работает с **ванильными и модовыми рудами** — мод обнаруживает их автоматически. Доступен для **Forge** и **Fabric** на **7 версиях Minecraft** (14 сборок).

> 🔜 **Скоро**: планируется поддержка NeoForge — автор порта может приступить к разработке в ближайшее время.

<details>
<summary><b>🔬 Как это работает</b></summary>

<br>

1. При загрузке мира мод сканирует **все зарегистрированные руды** (ванильные + модовые)  
2. Для каждой руды создаётся **компактный вариант** с автоматической текстурой  
3. При генерации чанков **~10% руд** заменяются компактными вариантами  
4. При добыче лут-таблица базовой руды запускается **несколько раз** (3–5×)  
5. **Шёлковое касание** возвращает блок; **Удача** влияет на каждый бросок отдельно  

</details>

---

## ✨ Особенности

<table>
<tr><td>🪨</td><td><b>Компактные руды</b></td><td>Редкие варианты с дропом ×3–5</td></tr>
<tr><td>⚙️</td><td><b>Настройки в игре</b></td><td>Полный GUI с подсказками</td></tr>
<tr><td>🔍</td><td><b>Обозреватель руд</b></td><td>Добавь любой блок из любого мода</td></tr>
<tr><td>🔄</td><td><b>Горячая перезагрузка</b></td><td><code>/compactores reload</code> — мгновенно</td></tr>
<tr><td>🎨</td><td><b>Автотекстуры</b></td><td>Умный композитинг с учётом затенения</td></tr>
<tr><td>🌍</td><td><b>Ретрогенерация</b></td><td>Работает в уже исследованных чанках</td></tr>
<tr><td>📦</td><td><b>Поддержка модов</b></td><td>Авто-обнаружение руд из любых модов</td></tr>
<tr><td>🏷️</td><td><b>Вкладка в креативе</b></td><td>Все компактные руды в одном месте</td></tr>
<tr><td>🌐</td><td><b>Локализация</b></td><td>Русский + Английский</td></tr>
</table>

<details>
<summary><b>📦 Совместимые моды</b></summary>

<br>

- **Thermal Foundation** — медь, олово, свинец, серебро, никель  
- **Mekanism** — осмий, олово, свинец, уран, флюорит  
- **Create** — цинк  
- **Immersive Engineering** — алюминий, уран, серебро  
- **Resource Nether Ores** — незеритовые варианты (с корректными текстурами)  
- **BYG / Biomes O' Plenty** — руды в кастомных биомах  
- Любой мод с тегами руд или стандартными blockstate-моделями

</details>

---

## 📂 Поддерживаемые версии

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

> **14 сборок** — по одному Forge + Fabric JAR на каждую версию.

---

## 📥 Установка

<table>
<tr>
<td width="50%">

### ⚒️ Forge / NeoForge

1. Скачайте и установите [**Forge**](https://files.minecraftforge.net/) (MC 1.19-1.20) или [**NeoForge**](https://neoforged.net/) (MC 1.21+)
2. Скачайте `-forge.jar` с **[CurseForge](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)**
3. Положите JAR в `.minecraft/mods/`
4. Играйте!

</td>
<td width="50%">

### 🧵 Fabric

1. Скачайте и установите [**Fabric Loader**](https://fabricmc.net/use/installer/) (0.15+)
2. Установите [**Fabric API**](https://modrinth.com/mod/fabric-api) *(обязательно)*
3. Установите [**Mod Menu**](https://modrinth.com/mod/modmenu) *(опционально, для GUI настроек)*
4. Скачайте `-fabric.jar` с **[CurseForge](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)**
5. Положите JAR в `.minecraft/mods/`

</td>
</tr>
</table>

---

## 🖼️ Галерея

> Нажмите чтобы раскрыть каждый скриншот

<details>
<summary><b>🌍 1/4 — Компактные руды в мире</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1562/842/1-png.png" alt="Компактные руды в мире" width="90%">
</p>
<p align="center">
  <img src="https://github.com/user-attachments/assets/89b081f1-364e-466f-aae3-3dbf6cf8d850" alt="Компактные руды крупным планом" width="90%">
</p>
<p align="center"><em>Компактные руды генерируются естественным образом рядом с обычными</em></p>
</details>

<details>
<summary><b>⚙️ 2/4 — Мод меню — доступ к настройкам</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1568/187/nvidia_overlay_zkbio5wc91-png.png" alt="Мод меню" width="90%">
</p>
<p align="center"><em>Полный GUI настроек через Mod Menu — глобальные параметры и список руд</em></p>
</details>

<details>
<summary><b>🔍 3/4 — Браузер руд</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1568/188/nvidia_overlay_btafev0id2-png.png" alt="Браузер руд" width="90%">
</p>
<p align="center"><em>Просмотр всех зарегистрированных руд — добавьте любой блок из любого мода одним кликом</em></p>
</details>

<details>
<summary><b>🛠️ 4/4 — Конфигурация руд</b></summary>
<br>
<p align="center">
  <img src="https://media.forgecdn.net/attachments/1568/189/nvidia_overlay_yetlzij4pj-png.png" alt="Конфигурация руд" width="90%">
</p>
<p align="center"><em>Настройка каждой руды — вкл/выкл, множитель и вероятность спавна</em></p>
</details>

---

## 🔧 Настройки

Откройте **Моды → Compact Ores Port → Настройки** в игре:

| Параметр | По умолч. | Диапазон |
| :--- | :---: | :---: |
| Мин. множитель | 3 | 1–100 |
| Макс. множитель | 5 | 1–100 |
| Вероятность спавна | 10% | 0–100% |
| Генерация текстур | ✅ | — |
| Ретрогенерация | ✅ | — |
| Режим цветовой разницы | ✅ | — |
| Поздняя генерация | ❌ | — |
| Режим GetDrops | ❌ | — |

<details>
<summary><b>⚙️ Настройка отдельных руд и файлы конфигурации</b></summary>

<br>

Каждая руда настраивается индивидуально через **Ore Config**:
- Вкл/Выкл, свой **множитель** и **частота спавна**

Файлы конфигурации (`TOML`, можно редактировать вручную):
```
.minecraft/config/compactores/
├── compactores-common.toml    # Глобальные настройки  
└── ores/                      # Один файл на руду (авто)
```
Применить изменения: `/compactores reload`

</details>

---

## 💡 Советы

| Совет | Подробности |
| :--- | :--- |
| 🔄 **Перезагрузка** | `/compactores reload` — без перезапуска |
| 🔍 **Обозреватель** | Один клик для регистрации любого блока |
| 💎 **Шёлковое касание** | Возвращает блок компактной руды |
| 🍀 **Удача** | Обрабатывает каждый бросок отдельно |
| 🌍 **Ретрогенерация** | Заполняет загруженные чанки при следующем входе |
| ⏰ **Поздняя генерация** | Включите, если модовые руды не заменяются |

---

<details>
<summary><h2>❓ Часто задаваемые вопросы</h2></summary>

<br>

**В: Работает с модовыми рудами?**  
О: Да — авто-обнаружение + ручное добавление через Обозреватель руд.

**В: Можно изменить множитель?**  
О: Да — глобально и для каждой руды отдельно.

**В: Работает в Незере / Энде?**  
О: Да — любая руда в любом измерении получит компактный вариант.

**В: Клиент или сервер?**  
О: **Оба** — нужен и на клиенте, и на сервере.

**В: Совместим с удвоением руд?**  
О: Да — Mekanism, Thermal и т.д. Множители складываются.

**В: Неправильные текстуры?**  
О: Переключите "Режим цветовой разницы". Если не помогло — сообщите.

</details>

---

<details>
<summary><h2>🏗️ Сборка из исходников</h2></summary>

<br>

Полная инструкция:

[![Руководство по сборке](https://img.shields.io/badge/Руководство_по_сборке-RU-27AE60?style=for-the-badge&logo=gradle&logoColor=white)](BUILDING_RU.md)

```bash
git clone https://github.com/Xanixsl/Compact-Ores-Port.git
cd Compact-Ores-Port

# Fabric
cd Fabric/1.21.10 && ./gradlew build

# Forge
cd ../../Forge/1.21.10 && ./gradlew build
```

Результат: `build/libs/`

| Minecraft | Java |
| :--- | :--- |
| 1.19.2 – 1.20.1 | [JDK 17+](https://adoptium.net/) |
| 1.21.1+ | [JDK 21+](https://adoptium.net/) |

</details>

---

<details>
<summary><h2>📁 Структура проекта</h2></summary>

<br>

```
Compact-Ores-Port/
├── README.md
├── .gitignore
│
├── docs/
│   ├── README_RU.md         # Этот файл
│   ├── CHANGELOG.md          # Changelog (EN)
│   ├── CHANGELOG_RU.md       # Changelog (RU)
│   ├── BUILDING.md           # Build guide (EN)
│   ├── BUILDING_RU.md        # Build guide (RU)
│   ├── CONTRIBUTING.md       # Contributing (EN)
│   ├── CONTRIBUTING_RU.md    # Contributing (RU)
│   └── LICENSE
│
├── Forge/                   # ⚒️ Все Forge/NeoForge версии
│   ├── 1.19.2/ … 1.21.11/
│
├── Fabric/                  # 🧵 Все Fabric версии
│   ├── 1.19.2/ … 1.21.11/
│
└── releases/                # 📦 Готовые JAR (14 шт.)
```

</details>

---

<div align="center">

### 🔗 Ссылки

[![CurseForge](https://img.shields.io/badge/CurseForge-Скачать-F16436?style=for-the-badge&logo=curseforge&logoColor=white)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port)
[![GitHub](https://img.shields.io/badge/GitHub-Исходники-181717?style=for-the-badge&logo=github&logoColor=white)](https://github.com/Xanixsl/Compact-Ores-Port)

</div>

---

<div align="center">

### 📚 Документация

[![README EN](https://img.shields.io/badge/README-English-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA2MCAzMCI+PHJlY3Qgd2lkdGg9IjYwIiBoZWlnaHQ9IjMwIiBmaWxsPSIjMDEyMTY5Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI2ZmZiIgc3Ryb2tlLXdpZHRoPSI2Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI0M4MTAyRSIgc3Ryb2tlLXdpZHRoPSIyIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjZmZmIiBzdHJva2Utd2lkdGg9IjEwIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjQzgxMDJFIiBzdHJva2Utd2lkdGg9IjYiLz48L3N2Zz4=)](../README.md)
[![История изменений](https://img.shields.io/badge/Changelog-RU-2E86C1?style=flat-square&logo=git&logoColor=white)](CHANGELOG_RU.md)
[![Changelog](https://img.shields.io/badge/Changelog-EN-2E86C1?style=flat-square&logo=git&logoColor=white)](CHANGELOG.md)
[![Сборка](https://img.shields.io/badge/Building-RU-27AE60?style=flat-square&logo=gradle&logoColor=white)](BUILDING_RU.md)
[![Building](https://img.shields.io/badge/Building-EN-27AE60?style=flat-square&logo=gradle&logoColor=white)](BUILDING.md)
[![Участие](https://img.shields.io/badge/Contributing-RU-8E44AD?style=flat-square&logo=github&logoColor=white)](CONTRIBUTING_RU.md)
[![Contributing](https://img.shields.io/badge/Contributing-EN-8E44AD?style=flat-square&logo=github&logoColor=white)](CONTRIBUTING.md)
[![Лицензия](https://img.shields.io/badge/License-MIT-3DA639?style=flat-square&logo=opensourceinitiative&logoColor=white)](LICENSE)

</div>

---

## 💖 Поддержать проект

<div align="center">

Если вам нравится этот мод и вы хотите поддержать его развитие:

[![DonationAlerts](https://img.shields.io/badge/Donate-DonationAlerts-red?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iMjQiIGhlaWdodD0iMjQiIHZpZXdCb3g9IjAgMCAyNCAyNCIgZmlsbD0ibm9uZSIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj4KPHBhdGggZD0iTTExLjY0NjIgNi42NDYyNUMxMS44NzUgNi40MTc1IDEyLjEyNSA2LjQxNzUgMTIuMzUzOCA2LjY0NjI1TDE3LjM1MzggMTEuNjQ2M0MxNy41NDYyIDExLjgzODcgMTcuNTQ2MiAxMi4xNjI1IDE3LjM1MzggMTIuMzU1TDEyLjM1MzggMTcuMzU1QzEyLjEyNSAxNy41ODM3IDExLjg3NSAxNy41ODM3IDExLjY0NjIgMTcuMzU1TDYuNjQ2MjUgMTIuMzU1QzYuNDUzNzUgMTIuMTYyNSA2LjQ1Mzc1IDExLjgzODcgNi42NDYyNSAxMS42NDYzTDExLjY0NjIgNi42NDYyNVoiIGZpbGw9IndoaXRlIi8+Cjwvc3ZnPg==)](https://www.donationalerts.com/r/saylont)
[![Boosty](https://img.shields.io/badge/Donate-Boosty-8A2BE2?style=for-the-badge&logo=data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iMjQiIGhlaWdodD0iMjQiIHZpZXdCb3g9IjAgMCAyNCAyNCIgZmlsbD0ibm9uZSIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj4KPHBhdGggZD0iTTEyIDIyQzE3LjUyMjggMjIgMjIgMTcuNTIyOCAyMiAxMkMyMiA2LjQ3NzE1IDE3LjUyMjggMiAxMiAyQzYuNDc3MTUgMiAyIDYuNDc3MTUgMiAxMkMyIDE3LjUyMjggNi40NzcxNSAyMiAxMiAyMloiIGZpbGw9IndoaXRlIi8+CjxwYXRoIGQ9Ik0xMiAxN0MxNC43NjE0IDE3IDE3IDE0Ljc2MTQgMTcgMTJDMTcgOS4yMzg1OCAxNC43NjE0IDcgMTIgN0M5LjIzODU4IDcgNyA5LjIzODU4IDcgMTJDNyAxNC43NjE0IDkuMjM4NTggMTcgMTIgMTdaIiBmaWxsPSI4QTJCRTIiLz4KPC9zdmc+)](https://boosty.to/saylontoff/donate)

</div>

---

<div align="center">

**Порт от [Xanixsl (saylont)](https://github.com/Xanixsl)** · На основе [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) от DoubleNegation · Лицензия [MIT](LICENSE)

</div>
