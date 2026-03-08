# Changelog / История изменений

---

## 🇬🇧 English

All notable changes to this project are documented below.

---

### [1.0.0] - 2026-03-08

**Initial Public Release** - A complete port of [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) by DoubleNegation to modern Minecraft versions (1.19.2 - 1.21.11) for both Forge and Fabric.

#### Supported Platforms

| Minecraft | Forge | Fabric | Java |
| :-------: | :---: | :----: | :--: |
| 1.19.2 | v1.0.2 | v1.0.0 | 17+ |
| 1.20.1 | v1.0.5 | v1.0.0 | 17+ |
| 1.21.1 | v1.0.2 | v1.0.0 | 21+ |
| 1.21.4 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.8 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.10 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.11 | v1.0.1 | v1.0.0 | 21+ |

#### Features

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

#### Bug Fixes (vs. original Compact Ores)

##### Textures

- **Textures not generating** - original mod had no fallback system; if texture path guessing failed, ores had missing/pink textures. Implemented 6-layer fallback texture resolution:
  1. Forge ModList union filesystem (`IModFile.findResource()`)
  2. Alternative texture suffixes (`_side`, `_top`, `_front`)
  3. Full blockstate JSON parsing with model chain traversal
  4. `ClassLoader.getResource()` with `URL.openStream()`
  5. `ClassLoader.getResourceAsStream()` fallback
  6. Thread context ClassLoader
- **Multi-layer model textures broken** - mods like Resource Nether Ores had incorrect textures because only direct paths were checked. Fixed by traversing the full blockstate -> model -> parent chain and prioritizing ore-namespace textures over base rock textures
- **Fallback textures** - added shimmer overlay generation when ore layer detection fails, placeholder generation when rock texture is missing, and colored coordinate-based placeholder when both are unavailable

##### Configuration

- **Settings not applying** - `loadGlobalSettings()` was never called, so all config changes (spawn rates, chances, multipliers) were silently ignored after saving
- **Auto-discovered ores ignoring config** - `toCompactOre()` didn't pass global settings for auto-discovered ores, always using hardcoded defaults (minRolls=3, maxRolls=5, spawnProbability=0.1)
- **Three-tier settings pipeline** - implemented proper settings cascade: Global config -> Per-mod config -> Per-ore overrides

##### Creative Tab / UI

- **Ores not disappearing from Creative Menu** - after disabling ores in config, they remained in the Creative Tab because `CreativeModeTab.buildContents()` was only called once at startup and never refreshed
- **Ores not appearing in Creative Menu** - after enabling previously disabled ores, they didn't show up until game restart
- **Creative Tab rebuild system** - implemented `rebuildCreativeTab()` that rebuilds tab contents on every config change, ore toggle, hot-reload, and keybind action
- **Dropdown overlay** - config screen dropdowns didn't dim the background, causing visual clutter
- **Auto-discovery merge logic** - Ore Config screen had issues merging auto-discovered ores with manually configured ores

##### API Migration (per Minecraft version)

- **1.21.10**: Fixed `ServerPlayer.getServer()` removal - changed to `sp.level().getServer()`
- **1.21.10**: Fixed `Screen.hasShiftDown()` removal - updated input handling for shift-click modifiers in config screens
- **1.21.11**: Fixed `ResourceLocation` -> `Identifier` rename across 10+ files
- **1.21.11**: Fixed `Registry.location()` -> `Registry.identifier()` for all registry key lookups

##### Performance

- **Slow startup on every launch** - textures were regenerated from scratch on every game start. Added SHA1 fingerprint-based caching (`_resourcepack_hash.txt`) that skips texture generation when ore list hasn't changed

---
---

## 🇷🇺 Русская версия

Все заметные изменения проекта описаны ниже.

---

### [1.0.0] - 2026-03-08

**Первый публичный релиз** - полный порт мода [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) от DoubleNegation на современные версии Minecraft (1.19.2 - 1.21.11) для Forge и Fabric.

#### Поддерживаемые платформы

| Minecraft | Forge | Fabric | Java |
| :-------: | :---: | :----: | :--: |
| 1.19.2 | v1.0.2 | v1.0.0 | 17+ |
| 1.20.1 | v1.0.5 | v1.0.0 | 17+ |
| 1.21.1 | v1.0.2 | v1.0.0 | 21+ |
| 1.21.4 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.8 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.10 | v1.0.1 | v1.0.0 | 21+ |
| 1.21.11 | v1.0.1 | v1.0.0 | 21+ |

#### Новые возможности

- Компактные руды с дропом в 3-5 раз больше обычного
- GUI настроек в игре с параметрами для каждой руды и подсказками
- Обозреватель руд - добавление любого блока из любого мода одним кликом
- Горячая перезагрузка через `/compactores reload` - без перезапуска игры
- Автоматическая генерация текстур с учётом затенения
- Ретрогенерация - компактные руды появляются в уже исследованных чанках
- Авто-обнаружение модовых руд из установленных модов
- Выделенная вкладка в креативном режиме со всеми компактными рудами
- Полная русская и английская локализация
- Многослойное разрешение текстур моделей (поддержка модов с нестандартными путями)
- Обход цепочки родительских моделей для точного поиска текстур руд
- Умная приоритизация текстуры камня (понижение приоритета известных базовых блоков)
- SHA1-кэширование текстур для быстрого запуска

#### Исправления багов (относительно оригинального Compact Ores)

##### Текстуры

- **Текстуры не генерировались** - в оригинальном моде не было системы запасных вариантов; если угадывание пути текстуры не срабатывало, руды отображались розовыми/отсутствующими. Реализована 6-уровневая система поиска текстур:
  1. Union-файловая система Forge ModList (`IModFile.findResource()`)
  2. Альтернативные суффиксы текстур (`_side`, `_top`, `_front`)
  3. Полный парсинг blockstate JSON с обходом цепочки моделей
  4. `ClassLoader.getResource()` с `URL.openStream()`
  5. `ClassLoader.getResourceAsStream()` как запасной вариант
  6. Thread context ClassLoader
- **Сломанные многослойные текстуры** - моды типа Resource Nether Ores показывали неправильные текстуры, т.к. проверялись только прямые пути. Исправлено обходом полной цепочки blockstate -> model -> parent с приоритетом текстур из пространства имён руды
- **Запасные текстуры** - добавлена генерация shimmer-наложения при ошибке определения слоя руды, генерация заглушки при отсутствии текстуры камня, и цветная заглушка с координатами при полном отсутствии текстур

##### Конфигурация

- **Настройки не применялись** - функция `loadGlobalSettings()` никогда не вызывалась, поэтому все изменения настроек (частота спавна, шансы, множители) молча игнорировались после сохранения
- **Авто-обнаруженные руды игнорировали настройки** - `toCompactOre()` не передавала глобальные настройки для авто-обнаруженных руд, всегда используя значения по умолчанию (minRolls=3, maxRolls=5, spawnProbability=0.1)
- **Трёхуровневая система настроек** - реализован правильный каскад: Глобальные настройки -> Настройки по моду -> Настройки по руде

##### Креативное меню / Интерфейс

- **Руды не исчезали из креативного меню** - после отключения руд в настройках они оставались во вкладке, т.к. `CreativeModeTab.buildContents()` вызывалась только при запуске и не обновлялась
- **Руды не появлялись в креативном меню** - после включения ранее отключённых руд они не появлялись до перезапуска игры
- **Система перестроения вкладки** - реализована `rebuildCreativeTab()`, которая обновляет содержимое вкладки при каждом изменении настроек, переключении руды, горячей перезагрузке и нажатии клавиш
- **Наложение выпадающих списков** - выпадающие списки в экране настроек не затемняли фон, вызывая визуальный хаос
- **Логика слияния авто-обнаружения** - экран настроек руд некорректно объединял авто-обнаруженные руды с вручную настроенными

##### Миграция API (по версиям Minecraft)

- **1.21.10**: Исправлено удаление `ServerPlayer.getServer()` - заменено на `sp.level().getServer()`
- **1.21.10**: Исправлено удаление `Screen.hasShiftDown()` - обновлена обработка ввода для Shift-клика в экранах настроек
- **1.21.11**: Исправлено переименование `ResourceLocation` -> `Identifier` в 10+ файлах
- **1.21.11**: Исправлено `Registry.location()` -> `Registry.identifier()` для всех обращений к реестру

##### Производительность

- **Медленный запуск при каждом старте** - текстуры генерировались заново при каждом запуске игры. Добавлено SHA1-кэширование (`_resourcepack_hash.txt`), пропускающее генерацию если список руд не изменился
